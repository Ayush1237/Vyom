package app.voiceagent.action

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import app.voiceagent.core.Command
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.SystemTarget
import app.voiceagent.core.VolumeChange
import app.voiceagent.output.Feedback
import app.voiceagent.service.PhoneControlService
import app.voiceagent.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Carries out a [Command] and tells the user what happened (spoken, or buzz + text when silent). */
class CommandExecutor(
    context: Context,
    private val feedback: Feedback,
    private val settings: SettingsRepository,
) {
    private val context = context.applicationContext
    private val clock = DateTimeFormatter.ofPattern("h:mm a")

    suspend fun execute(command: Command) {
        val autoSilent = settings.isOn(FeatureFlag.AUTO_SILENT)
        val reply: String? = try {
            perform(command)
        } catch (e: SecurityException) {
            "I need a permission for that. Please allow it in Settings."
        } catch (e: Exception) {
            "Something went wrong: ${e.message ?: "unknown error"}."
        }
        reply?.let { feedback.say(it, autoSilent) }
    }

    /** Runs the command and returns what to say back (null = the action speaks for itself). */
    private suspend fun perform(command: Command): String? = when (command) {
        is Command.OpenApp -> openApp(command.appName)
        is Command.Global -> withControl("do that") { it.global(command.action) }
        is Command.Call -> call(command.contact)
        is Command.SendMessage -> sendMessage(command)
        is Command.SetAlarm -> setAlarm(command.hour, command.minute)
        is Command.SetTimer -> setTimer(command.seconds)
        is Command.Torch -> torch(command.on)
        is Command.Volume -> volume(command.change)
        is Command.SystemToggle -> systemToggle(command.target, command.on)
        is Command.TapText -> withControl("find \"${command.text}\" on the screen") { it.tapText(command.text) }
        is Command.TapNumber -> "The number overlay arrives in milestone 2."
        is Command.Scroll -> withControl("scroll here") { it.scroll(command.direction) }
        Command.ReadScreen -> readScreen()
        Command.BatteryStatus -> battery()
        Command.TimeNow -> "It's ${LocalTime.now().format(clock)}."
        is Command.ToggleFeature -> {
            settings.set(command.flag, command.on)
            "${command.flag.title} ${if (command.on) "on" else "off"}."
        }
        is Command.AskBrain -> "I can't answer that yet. My brain arrives in milestone 3."
    }

    private fun withControl(what: String, block: (PhoneControlService) -> Boolean): String? {
        val service = PhoneControlService.instance
            ?: return "Please turn on phone control in Accessibility settings first."
        return if (block(service)) null else "Sorry, I couldn't $what."
    }

    private fun readScreen(): String {
        val service = PhoneControlService.instance
            ?: return "Please turn on phone control in Accessibility settings first."
        return service.readScreen().ifBlank { "I can't find anything readable on this screen." }
    }

    private data class AppEntry(val label: String, val lowercase: String, val packageName: String)

    @Volatile
    private var appCache: List<AppEntry>? = null

    /** Loads the installed-app list in the background, e.g. while the user is still saying "open ...". */
    suspend fun warmUp() {
        appCache = withContext(Dispatchers.IO) { loadApps() }
    }

    private fun loadApps(): List<AppEntry> {
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val apps = pm.queryIntentActivities(launcherIntent, 0)
        return apps.map {
            val label = it.loadLabel(pm).toString()
            AppEntry(label, label.lowercase(), it.activityInfo.packageName)
        }
    }

    private suspend fun openApp(name: String): String {
        val apps = appCache ?: withContext(Dispatchers.IO) { loadApps() }.also { appCache = it }
        val wanted = name.lowercase()
        val best = apps
            .map { it to matchScore(it.lowercase, wanted) }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
            ?.first
            ?: return "I couldn't find an app called $name."
        val launch = context.packageManager.getLaunchIntentForPackage(best.packageName)
            ?: return "I couldn't open ${best.label}."
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Opening ${best.label}."
    }

    private fun matchScore(label: String, wanted: String): Int = when {
        label == wanted -> 3
        label.startsWith(wanted) -> 2
        label.contains(wanted) || wanted.contains(label) -> 1
        else -> 0
    }

    private fun call(name: String): String {
        val number = findNumber(name)
            ?: return if (hasPermission(Manifest.permission.READ_CONTACTS)) {
                "I couldn't find $name in your contacts."
            } else {
                "I need contacts permission to find $name."
            }
        val action = if (hasPermission(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        context.startActivity(Intent(action, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Calling $name."
    }

    private fun sendMessage(command: Command.SendMessage): String {
        if (command.viaWhatsApp) return "WhatsApp messages arrive in milestone 2."
        val number = findNumber(command.contact)
            ?: return "I couldn't find ${command.contact} in your contacts."
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number"))
            .putExtra("sms_body", command.text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (startSafely(intent)) {
            "Message to ${command.contact} is ready. Say \"tap send\" to send it."
        } else {
            "I couldn't open messages."
        }
    }

    private fun findNumber(name: String): String? {
        if (!hasPermission(Manifest.permission.READ_CONTACTS)) return null
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$name%"),
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) return cursor.getString(0)
        }
        return null
    }

    private fun setAlarm(hour: Int, minute: Int): String {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val time = LocalTime.of(hour, minute).format(clock)
        return if (startSafely(intent)) "Alarm set for $time." else "I couldn't reach the clock app."
    }

    private fun setTimer(seconds: Int): String {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (startSafely(intent)) "Timer set for ${describe(seconds)}." else "I couldn't reach the clock app."
    }

    private fun describe(seconds: Int): String {
        fun part(n: Int, unit: String) = if (n > 0) "$n $unit${if (n > 1) "s" else ""}" else null
        return listOfNotNull(
            part(seconds / 3600, "hour"),
            part(seconds % 3600 / 60, "minute"),
            part(seconds % 60, "second"),
        ).joinToString(" ")
    }

    private fun torch(on: Boolean): String {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "I can't find a torch on this phone."
        cameras.setTorchMode(id, on)
        return if (on) "Torch on." else "Torch off."
    }

    private fun volume(change: VolumeChange): String? {
        val audio = context.getSystemService(AudioManager::class.java)
        val direction = when (change) {
            VolumeChange.UP -> AudioManager.ADJUST_RAISE
            VolumeChange.DOWN -> AudioManager.ADJUST_LOWER
            VolumeChange.MUTE -> AudioManager.ADJUST_MUTE
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (change == VolumeChange.MUTE) "Muted. I'll stay quiet and buzz instead." else null
    }

    private fun systemToggle(target: SystemTarget, on: Boolean): String = when (target) {
        SystemTarget.DO_NOT_DISTURB, SystemTarget.SILENT -> quietMode(target, on)
        SystemTarget.WIFI -> openPanel(Settings.Panel.ACTION_WIFI, "Wi-Fi")
        SystemTarget.MOBILE_DATA, SystemTarget.AIRPLANE_MODE ->
            openPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "internet")
        SystemTarget.BLUETOOTH -> openPanel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth")
        SystemTarget.HOTSPOT -> "Hotspot switching arrives with Power mode in milestone 2."
    }

    private fun openPanel(action: String, name: String): String =
        if (startSafely(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) {
            "Opened the $name panel. One-command switching comes with Power mode in milestone 2."
        } else {
            "I couldn't open $name settings."
        }

    private fun quietMode(target: SystemTarget, on: Boolean): String {
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted) {
            startSafely(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Please allow Do Not Disturb access for me, then ask again."
        }
        if (target == SystemTarget.SILENT) {
            val audio = context.getSystemService(AudioManager::class.java)
            audio.ringerMode = if (on) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            return if (on) "Phone is on silent." else "Ringer is back on."
        }
        notifications.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
        )
        return if (on) "Do Not Disturb on." else "Do Not Disturb off."
    }

    private fun battery(): String {
        val manager = context.getSystemService(BatteryManager::class.java)
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        val charging = if (manager.isCharging) ", charging" else ""
        return "Battery is at $percent percent$charging."
    }

    private fun startSafely(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
