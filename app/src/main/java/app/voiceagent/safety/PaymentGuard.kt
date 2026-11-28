package app.voiceagent.safety

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import app.voiceagent.MainActivity
import app.voiceagent.R
import app.voiceagent.core.SensitiveApps
import app.voiceagent.service.PhoneControlService
import app.voiceagent.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

/**
 * Payment, UPI and bank apps refuse to work while any screen-control (accessibility) app is on.
 * Vyom therefore switches her phone control off by herself while one of them is open, and
 * switches it back on when the user leaves it.
 *
 * Switching back on automatically needs two one-time grants: Usage access (to know which app is
 * open) and WRITE_SECURE_SETTINGS (given once from a computer with adb). Without them the user
 * brings her back with the accessibility shortcut (hold both volume keys) or "control chalu karo".
 */
object PaymentGuard {
    private const val PREFS = "payment_guard"
    private const val KEY_PACKAGE = "paused_package"
    private const val CHANNEL = "vyom_paused"
    private const val NOTICE_ID = 7
    /** Opens one service's page in Accessibility settings; Android lets an app open its own. */
    private const val ACCESSIBILITY_DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
    const val ADB_COMMAND = "adb shell pm grant app.voiceagent android.permission.WRITE_SECURE_SETTINGS"

    private val _paused = MutableStateFlow<String?>(null)

    /** The payment app Vyom stepped aside for, or null when phone control is on as usual. */
    val paused: StateFlow<String?> = _paused.asStateFlow()

    /** Call once at start-up to restore the state after the app was restarted. */
    fun restore(context: Context) {
        _paused.value = prefs(context).getString(KEY_PACKAGE, null)
    }

    fun component(context: Context) = ComponentName(context, PhoneControlService::class.java)

    fun canAutoResume(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    fun hasUsageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Every app on the phone that can pay by UPI. */
    fun upiApps(context: Context): Set<String> = try {
        @Suppress("DEPRECATION")
        context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay?pa=vyom@upi&pn=Vyom")),
            PackageManager.MATCH_ALL,
        ).map { it.activityInfo.packageName }.toSet()
    } catch (e: Exception) {
        emptySet()
    }

    /** The apps to step aside for. */
    suspend fun sensitiveApps(context: Context): Set<String> {
        val settings = SettingsRepository(context)
        return SensitiveApps.build(upiApps(context), settings.paymentAdded.first(), settings.paymentRemoved.first())
    }

    /** Of [apps], the ones installed on this phone, with their names, sorted by name. */
    fun installed(context: Context, apps: Set<String>): List<Pair<String, String>> =
        apps.mapNotNull { pkg -> labelOrNull(context, pkg)?.let { pkg to it } }.sortedBy { it.second.lowercase() }

    fun label(context: Context, pkg: String): String = labelOrNull(context, pkg) ?: "This app"

    private fun labelOrNull(context: Context, pkg: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        null
    }

    fun markPaused(context: Context, pkg: String) {
        prefs(context).edit { putString(KEY_PACKAGE, pkg) }
        _paused.value = pkg
    }

    /** Phone control is back (by itself or because the user switched it on). */
    fun clearPaused(context: Context) {
        prefs(context).edit { remove(KEY_PACKAGE) }
        _paused.value = null
        context.getSystemService(NotificationManager::class.java)?.cancel(NOTICE_ID)
    }

    /** Switches phone control back on. False if Vyom isn't allowed to do that by herself. */
    fun resume(context: Context): Boolean {
        if (!canAutoResume(context)) return false
        return try {
            val resolver = context.contentResolver
            val mine = component(context)
            val enabled = Settings.Secure.getString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').filter { it.isNotBlank() }
            val updated = if (enabled.any { ComponentName.unflattenFromString(it) == mine }) enabled else enabled + mine.flattenToString()
            Settings.Secure.putString(resolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated.joinToString(":"))
            Settings.Secure.putInt(resolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            clearPaused(context)
            true
        } catch (e: Exception) {
            false
        }
    }

    /** The app on screen right now (needs Usage access), or null if unknown. */
    fun foregroundApp(context: Context): String? {
        if (!hasUsageAccess(context)) return null
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val events = usage.queryEvents(now - 10 * 60_000L, now)
        val event = UsageEvents.Event()
        var last: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) last = event.packageName
        }
        return last
    }

    /** Opens Vyom's own page in Accessibility settings (to switch her on, or set the volume-key shortcut). */
    fun openControlSettings(context: Context): Boolean {
        val details = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(ACCESSIBILITY_DETAILS)
                .putExtra(Intent.EXTRA_COMPONENT_NAME, component(context).flattenToString())
        } else {
            null
        }
        for (intent in listOfNotNull(details, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (e: Exception) {
                // Try the next one.
            }
        }
        return false
    }

    /** A quiet notification while she is paused, with a tap to bring her back. */
    fun notifyPaused(context: Context, appLabel: String, autoResume: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Vyom paused for payment apps", NotificationManager.IMPORTANCE_LOW))
        val tap = if (autoResume) {
            Intent(context, MainActivity::class.java)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Intent(ACCESSIBILITY_DETAILS).putExtra(Intent.EXTRA_COMPONENT_NAME, component(context).flattenToString())
        } else {
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
        val pending = PendingIntent.getActivity(context, 3, tap, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = if (autoResume) "She will come back when you leave $appLabel." else "When you're done, tap here and switch Vyom on, or hold both volume keys."
        val notice = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_vyom_small)
            .setColor(0xFF8B5CF6.toInt())
            .setContentTitle("Vyom paused for $appLabel")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        try {
            manager.notify(NOTICE_ID, notice)
        } catch (e: SecurityException) {
            // Notifications not allowed; the spoken message still tells the user.
        }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
