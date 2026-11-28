package app.voiceagent.action

import android.Manifest
import android.app.KeyguardManager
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
import android.provider.Settings
import androidx.core.content.ContextCompat
import app.voiceagent.brain.Brain
import app.voiceagent.brain.Planner
import app.voiceagent.camera.CameraActivity
import app.voiceagent.core.Care
import app.voiceagent.core.Command
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.Lang
import app.voiceagent.core.Phonetic
import app.voiceagent.core.Replies
import app.voiceagent.core.SystemTarget
import app.voiceagent.core.TaskSplitter
import app.voiceagent.core.VolumeChange
import app.voiceagent.core.WakeMatcher
import app.voiceagent.memory.MemoryStore
import app.voiceagent.output.Feedback
import app.voiceagent.safety.PaymentGuard
import app.voiceagent.safety.SosManager
import app.voiceagent.service.NotificationReader
import app.voiceagent.service.PhoneControlService
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.skills.Contact
import app.voiceagent.skills.Contacts
import app.voiceagent.skills.FileFinder
import app.voiceagent.skills.WhatsAppSkill
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalTime

/**
 * Understands what the user said and does it: single commands, multi-step tasks (narrated step
 * by step, with the floating orb) and open questions for the offline brain.
 * Replies come in the user's language; "bina bole kaam karo" makes her work silently.
 */
class CommandExecutor(
    context: Context,
    private val feedback: Feedback,
    private val settings: SettingsRepository,
) {
    private val context = context.applicationContext
    private val router = CommandRouter()
    private val splitter = TaskSplitter(router)
    private val brain = Brain.get(this.context)
    private val planner = Planner(brain)
    private val contacts = Contacts(this.context)
    private val files = FileFinder(this.context)
    private val whatsApp = WhatsAppSkill(this.context)
    private val memory = MemoryStore.get(this.context)
    private val sosManager = SosManager.get(this.context)

    private class Outcome(val ok: Boolean, val reply: String?)

    /** How she talks for this request: normally, or silently (text on screen + vibration). */
    private inner class Voice(val quiet: Boolean, val autoSilent: Boolean) {
        private val silent: Boolean get() = quiet || (autoSilent && feedback.isSilent())

        fun say(text: String, afterNarration: Boolean = false) =
            feedback.say(text, autoSilent, forceSilent = quiet, queue = afterNarration)

        fun progress(text: String) {
            VoiceStatus.step.value = text
            if (!silent) feedback.narrate(text) else VoiceStatus.reply.value = text
        }
    }

    /** Main entry: one sentence typed or spoken by the user. */
    suspend fun handle(text: String) {
        val flags = settings.flags.first()
        val lang = Lang.detect(text)
        val voice = Voice(quiet = flags[FeatureFlag.NARRATE_STEPS] == false, autoSilent = flags[FeatureFlag.AUTO_SILENT] != false)
        val tasksOn = flags[FeatureFlag.MULTI_STEP_TASKS] != false
        val command = router.route(text)
        try {
            // Someone in distress always gets a caring answer and a helpline, brain or not.
            if (Care.isCrisis(text)) {
                voice.say(Replies.crisisSupport(lang))
                return
            }
            // The owner's own SOS code words work in a normal conversation too, discreetly.
            if (flags[FeatureFlag.SOS] != false) {
                val code = WakeMatcher.match(text, settings.sosPhrases.first())
                if (code != null && code !in WakeMatcher.DEFAULT_SOS) {
                    run(Command.Sos(true), lang, Voice(quiet = true, autoSilent = true), flags)
                    return
                }
            }
            if (command !is Command.AskBrain) {
                run(command, lang, voice, flags)
                return
            }
            if (tasksOn) {
                splitter.split(text)?.let {
                    runTask(it.steps, lang, voice, flags)
                    return
                }
            }
            val brainOn = flags[FeatureFlag.OFFLINE_LLM] != false
            if (tasksOn && brainOn && brain.isInstalled() && looksLikeTask(text)) {
                VoiceStatus.state.value = VoiceState.THINKING
                voice.progress(Replies.planning(lang))
                val steps = planner.plan(text)
                if (!steps.isNullOrEmpty()) {
                    runTask(steps, lang, voice, flags)
                    return
                }
            }
            brainReply(text, lang, voice, brainOn)
        } catch (e: CancellationException) {
            PhoneControlService.instance?.hideTask()
            throw e
        } catch (e: SecurityException) {
            voice.say(Replies.needPermission(lang))
        } catch (e: Exception) {
            voice.say(Replies.somethingWentWrong(lang))
        } finally {
            VoiceStatus.step.value = ""
        }
    }

    /**
     * Starts SOS straight from an SOS phrase heard by the wake word listener. The owner's own code
     * words are [discreet]: she vibrates instead of speaking, so nobody nearby knows.
     */
    suspend fun startSos(lang: Lang, discreet: Boolean) {
        val flags = settings.flags.first()
        val voice = Voice(
            quiet = discreet || flags[FeatureFlag.NARRATE_STEPS] == false,
            autoSilent = flags[FeatureFlag.AUTO_SILENT] != false,
        )
        run(Command.Sos(true), lang, voice, flags)
    }

    /** Loads the brain early when the user seems to be asking a question. */
    fun warmUpBrain() = brain.warmUp()

    private suspend fun run(command: Command, lang: Lang, voice: Voice, flags: Map<FeatureFlag, Boolean>) {
        when {
            command is Command.Task -> runTask(command.steps, lang, voice, flags)
            // WhatsApp and file sending take a few seconds: show the orb and narrate.
            command is Command.SendFile || command is Command.OpenChat ||
                (command is Command.SendMessage && command.viaWhatsApp) -> runTask(listOf(command), lang, voice, flags)
            command is Command.Sos && command.start && flags[FeatureFlag.SOS] != false -> {
                voice.say(Replies.sosSending(lang))
                perform(command, lang, flags).reply?.let { voice.say(it, afterNarration = true) }
            }
            command is Command.ToggleFeature && command.flag == FeatureFlag.NARRATE_STEPS -> {
                settings.set(FeatureFlag.NARRATE_STEPS, command.on)
                feedback.say(Replies.quietMode(lang, !command.on), autoSilent = true, forceSilent = !command.on)
            }
            else -> perform(command, lang, flags).reply?.let { voice.say(it) }
        }
    }

    private suspend fun runTask(steps: List<Command>, lang: Lang, voice: Voice, flags: Map<FeatureFlag, Boolean>) {
        val control = PhoneControlService.instance
        val animated = flags[FeatureFlag.ANIMATION] != false
        VoiceStatus.state.value = VoiceState.WORKING
        var lastReply: String? = null
        try {
            for (step in steps) {
                val doing = describe(step, lang)
                if (doing != null) {
                    voice.progress(doing)
                    control?.showTask(doing, animated)
                }
                val outcome = perform(step, lang, flags)
                if (!outcome.ok) {
                    val reason = outcome.reply ?: Replies.couldNotDoThat(lang)
                    control?.showTask(reason, animated = false)
                    voice.say(if (steps.size > 1) "$reason ${Replies.taskStopped(lang)}" else reason, afterNarration = true)
                    delay(OVERLAY_LINGER_MS)
                    return
                }
                lastReply = outcome.reply
            }
            val done = if (steps.size > 1) "${lastReply.orEmpty()} ${Replies.taskDone(lang)}".trim() else lastReply ?: Replies.taskDone(lang)
            control?.showTask(done, animated = false)
            voice.say(done, afterNarration = true)
            delay(OVERLAY_LINGER_MS)
        } finally {
            control?.hideTask()
        }
    }

    /** What she says before a step ("Sending xyz.pdf to Ayush"), or null for instant steps. */
    private fun describe(step: Command, lang: Lang): String? = when (step) {
        is Command.OpenApp -> Replies.opening(lang, step.appName.replaceFirstChar { it.uppercase() })
        is Command.OpenChat -> step.contact?.let { Replies.openingChat(lang, displayName(it)) }
        is Command.SendFile -> step.contact?.let { Replies.sendingFile(lang, step.fileName, displayName(it)) }
        is Command.SendMessage -> step.contact?.let { Replies.sendingMessage(lang, displayName(it)) }
        is Command.Call -> Replies.calling(lang, displayName(step.contact))
        else -> null
    }

    private fun displayName(name: String) = name.split(' ').joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }

    // ---------------------------------------------------------------- actions

    /** Commands that need to see or touch the screen, so they can't run on the lock screen. */
    private fun needsScreen(command: Command): Boolean = when (command) {
        is Command.TypeText, is Command.TapText, is Command.TapNumber, is Command.Scroll,
        Command.ReadScreen, is Command.OpenChat, is Command.SendFile,
        -> true
        is Command.ShowNumbers -> command.show
        is Command.SendMessage -> command.viaWhatsApp
        else -> false
    }

    private fun isLocked(): Boolean = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

    /** Why phone control can't be used right now. */
    private fun noControl(lang: Lang): String =
        if (PaymentGuard.paused.value != null) Replies.controlPaused(lang) else Replies.needPhoneControl(lang)

    private suspend fun perform(command: Command, lang: Lang, flags: Map<FeatureFlag, Boolean>): Outcome {
        // Say so plainly instead of failing quietly behind the lock screen.
        if (needsScreen(command) && isLocked()) return Outcome(false, Replies.unlockFirst(lang))
        return performNow(command, lang, flags)
    }

    private suspend fun performNow(command: Command, lang: Lang, flags: Map<FeatureFlag, Boolean>): Outcome = when (command) {
        is Command.OpenApp -> openApp(command.appName, lang)
        is Command.Global -> withControl(lang) { it.global(command.action) }
        is Command.Call -> call(command.contact, lang)
        is Command.SendMessage -> sendMessage(command, lang)
        is Command.OpenChat -> openChat(command.contact, lang)
        is Command.SendFile -> sendFile(command, lang)
        is Command.TypeText -> {
            val control = PhoneControlService.instance
            when {
                control == null -> Outcome(false, noControl(lang))
                control.typeText(command.text) -> Outcome(true, Replies.typed(lang))
                else -> Outcome(false, Replies.cannotType(lang))
            }
        }
        is Command.SetAlarm -> setAlarm(command.hour, command.minute, lang)
        is Command.SetTimer -> setTimer(command.seconds, lang)
        is Command.Torch -> torch(command.on, lang)
        is Command.Volume -> volume(command.change, lang)
        is Command.SystemToggle -> systemToggle(command.target, command.on, lang)
        is Command.TapText -> {
            val control = PhoneControlService.instance
            when {
                control == null -> Outcome(false, noControl(lang))
                control.tapText(command.text) -> Outcome(true, null)
                else -> Outcome(false, Replies.notOnScreen(lang, command.text))
            }
        }
        is Command.TapNumber -> {
            val control = PhoneControlService.instance
            when {
                control == null -> Outcome(false, noControl(lang))
                !control.hasNumbers() -> Outcome(false, Replies.showNumbersFirst(lang))
                control.tapNumber(command.number) -> Outcome(true, Replies.tapped(lang, command.number))
                else -> Outcome(false, Replies.couldNotDoThat(lang))
            }
        }
        is Command.ShowNumbers -> showNumbers(command.show, lang, flags)
        is Command.Scroll -> withControl(lang) { it.scroll(command.direction) }
        Command.ReadScreen -> readScreen(lang)
        Command.ReadNotifications -> readNotifications(lang, flags)
        Command.BatteryStatus -> battery(lang)
        Command.TimeNow -> LocalTime.now().let { Outcome(true, Replies.timeNow(lang, it.hour, it.minute)) }
        is Command.ToggleFeature -> if (command.flag.comingSoon) {
            Outcome(false, Replies.comingSoon(lang, command.flag.title))
        } else {
            settings.set(command.flag, command.on)
            Outcome(true, Replies.featureSwitched(lang, command.flag.title, command.on))
        }
        is Command.Sos -> sos(command.start, lang, flags)
        is Command.Remember -> when {
            flags[FeatureFlag.COMPANION_MEMORY] == false -> Outcome(false, Replies.featureOff(lang, FeatureFlag.COMPANION_MEMORY.title))
            else -> {
                memory.add(command.fact)
                Outcome(true, Replies.remembered(lang))
            }
        }
        Command.Recall -> {
            val facts = memory.facts.value
            if (facts.isEmpty()) Outcome(true, Replies.nothingRemembered(lang))
            else Outcome(true, "${Replies.recallIntro(lang)} ${facts.joinToString(". ")}.")
        }
        is Command.Forget -> {
            val hint = command.fact
            when {
                hint == null -> {
                    memory.clear()
                    Outcome(true, Replies.forgotAll(lang))
                }
                memory.forget(hint) -> Outcome(true, Replies.forgotten(lang))
                else -> Outcome(false, Replies.notInMemory(lang))
            }
        }
        is Command.ScreenCurtain -> {
            val control = PhoneControlService.instance
            when {
                flags[FeatureFlag.SCREEN_CURTAIN] == false -> Outcome(false, Replies.featureOff(lang, FeatureFlag.SCREEN_CURTAIN.title))
                control == null -> Outcome(false, noControl(lang))
                control.curtain(command.on) -> Outcome(true, Replies.curtain(lang, command.on))
                else -> Outcome(false, Replies.couldNotDoThat(lang))
            }
        }
        Command.CameraRead -> when {
            flags[FeatureFlag.CAMERA_READING] == false -> Outcome(false, Replies.featureOff(lang, FeatureFlag.CAMERA_READING.title))
            startSafely(CameraActivity.intent(context, CameraActivity.MODE_READ, lang)) -> Outcome(true, null)
            else -> Outcome(false, Replies.couldNotDoThat(lang))
        }
        Command.DescribeScene -> when {
            flags[FeatureFlag.SCENE_DESCRIPTION] == false -> Outcome(false, Replies.featureOff(lang, FeatureFlag.SCENE_DESCRIPTION.title))
            !brain.isInstalled() -> Outcome(false, Replies.needBrainForScene(lang))
            startSafely(CameraActivity.intent(context, CameraActivity.MODE_SCENE, lang)) -> Outcome(true, null)
            else -> Outcome(false, Replies.couldNotDoThat(lang))
        }
        Command.ResumeControl -> resumeControl(lang)
        is Command.Task -> Outcome(false, Replies.couldNotDoThat(lang))
        is Command.AskBrain -> Outcome(false, Replies.couldNotDoThat(lang))
    }

    private suspend fun resumeControl(lang: Lang): Outcome {
        if (PhoneControlService.instance != null) return Outcome(true, Replies.controlAlreadyOn(lang))
        val onScreen = PaymentGuard.foregroundApp(context)
        if (onScreen != null && onScreen in PaymentGuard.sensitiveApps(context)) return Outcome(false, Replies.stillInPaymentApp(lang))
        return when {
            PaymentGuard.resume(context) -> Outcome(true, Replies.controlResumed(lang))
            PaymentGuard.openControlSettings(context) -> Outcome(true, Replies.controlOpenSettings(lang))
            else -> Outcome(false, Replies.couldNotDoThat(lang))
        }
    }

    private suspend fun sos(start: Boolean, lang: Lang, flags: Map<FeatureFlag, Boolean>): Outcome {
        if (!start) {
            return if (sosManager.stop()) Outcome(true, Replies.sosStopped(lang)) else Outcome(true, Replies.sosNotRunning(lang))
        }
        if (flags[FeatureFlag.SOS] == false) return Outcome(false, Replies.featureOff(lang, FeatureFlag.SOS.title))
        return when (val result = sosManager.start()) {
            is SosManager.Result.Sent -> Outcome(true, Replies.sosSent(lang, result.contacts))
            SosManager.Result.NoContacts -> Outcome(false, Replies.sosNoContacts(lang))
            SosManager.Result.NeedPermission -> Outcome(false, Replies.sosNeedPermission(lang))
        }
    }

    private fun withControl(lang: Lang, block: (PhoneControlService) -> Boolean): Outcome {
        val service = PhoneControlService.instance ?: return Outcome(false, noControl(lang))
        return if (block(service)) Outcome(true, null) else Outcome(false, Replies.couldNotDoThat(lang))
    }

    private fun readScreen(lang: Lang): Outcome {
        val service = PhoneControlService.instance ?: return Outcome(false, noControl(lang))
        val text = service.readScreen()
        return if (text.isBlank()) Outcome(false, Replies.nothingToRead(lang)) else Outcome(true, text)
    }

    private fun showNumbers(show: Boolean, lang: Lang, flags: Map<FeatureFlag, Boolean>): Outcome {
        if (flags[FeatureFlag.NUMBER_OVERLAY] == false) return Outcome(false, Replies.featureOff(lang, FeatureFlag.NUMBER_OVERLAY.title))
        val control = PhoneControlService.instance ?: return Outcome(false, noControl(lang))
        if (!show) {
            control.hideNumbers()
            return Outcome(true, Replies.numbersHidden(lang))
        }
        val count = control.showNumbers()
        return if (count > 0) Outcome(true, Replies.numbersShown(lang, count)) else Outcome(false, Replies.noNumbers(lang))
    }

    private fun readNotifications(lang: Lang, flags: Map<FeatureFlag, Boolean>): Outcome {
        if (flags[FeatureFlag.READ_NOTIFICATIONS] == false) {
            return Outcome(false, Replies.featureOff(lang, FeatureFlag.READ_NOTIFICATIONS.title))
        }
        val reader = NotificationReader.instance
        if (!NotificationReader.isEnabled(context) || reader == null) {
            startSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            return Outcome(false, Replies.needNotificationAccess(lang))
        }
        val items = reader.recent()
        if (items.isEmpty()) return Outcome(true, Replies.noNotifications(lang))
        val lines = items.joinToString(" ") { Replies.notificationLine(lang, it.app, it.title, it.text) }
        return Outcome(true, "${Replies.notificationsIntro(lang, items.size)} $lines")
    }

    private data class AppEntry(val label: String, val packageName: String)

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
        return apps.map { AppEntry(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
    }

    private suspend fun openApp(name: String, lang: Lang): Outcome {
        val apps = appCache ?: withContext(Dispatchers.IO) { loadApps() }.also { appCache = it }
        val best = Phonetic.best(name, apps) { it.label } ?: return Outcome(false, Replies.appNotFound(lang, name))
        val launch = context.packageManager.getLaunchIntentForPackage(best.packageName)
            ?: return Outcome(false, Replies.cannotOpen(lang, best.label))
        context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return Outcome(true, Replies.opening(lang, best.label))
    }

    private suspend fun findContact(name: String?, lang: Lang): Pair<Contact?, Outcome?> {
        if (name.isNullOrBlank()) return null to Outcome(false, Replies.whoToSend(lang))
        if (!contacts.hasPermission()) return null to Outcome(false, Replies.needContacts(lang, name))
        val contact = withContext(Dispatchers.IO) { contacts.find(name) }
            ?: return null to Outcome(false, Replies.contactNotFound(lang, name))
        return contact to null
    }

    private suspend fun call(name: String, lang: Lang): Outcome {
        val (contact, problem) = findContact(name, lang)
        if (contact == null) return problem!!
        val action = if (hasPermission(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL
        context.startActivity(Intent(action, Uri.parse("tel:${contact.number}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return Outcome(true, Replies.calling(lang, contact.name))
    }

    private suspend fun openChat(name: String?, lang: Lang): Outcome {
        val (contact, problem) = findContact(name, lang)
        if (contact == null) return problem!!
        if (whatsApp.packageName() == null) return Outcome(false, Replies.whatsAppMissing(lang))
        return if (whatsApp.openChat(contact)) Outcome(true, Replies.chatOpened(lang, contact.name)) else Outcome(false, Replies.whatsAppMissing(lang))
    }

    private suspend fun sendMessage(command: Command.SendMessage, lang: Lang): Outcome {
        val (contact, problem) = findContact(command.contact, lang)
        if (contact == null) return problem!!
        if (command.viaWhatsApp) {
            if (whatsApp.packageName() == null) return Outcome(false, Replies.whatsAppMissing(lang))
            if (PhoneControlService.instance == null) return Outcome(false, noControl(lang))
            return if (whatsApp.sendText(contact, command.text)) {
                Outcome(true, Replies.messageSent(lang, contact.name))
            } else {
                Outcome(false, Replies.sendFailed(lang))
            }
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${contact.number}"))
            .putExtra("sms_body", command.text)
        if (!startSafely(intent)) return Outcome(false, Replies.cannotOpenMessages(lang))
        val control = PhoneControlService.instance ?: return Outcome(true, Replies.messageReady(lang, contact.name))
        val sent = control.waitAndTap(SMS_SEND_LABELS, emptyList(), packagePrefix = null, timeoutMs = 5000)
        return Outcome(true, if (sent) Replies.messageSent(lang, contact.name) else Replies.messageReady(lang, contact.name))
    }

    private suspend fun sendFile(command: Command.SendFile, lang: Lang): Outcome {
        val (contact, problem) = findContact(command.contact, lang)
        if (contact == null) return problem!!
        if (whatsApp.packageName() == null) return Outcome(false, Replies.whatsAppMissing(lang))
        if (PhoneControlService.instance == null) return Outcome(false, noControl(lang))
        if (!files.hasAccess()) {
            startSafely(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}")))
            return Outcome(false, Replies.needFileAccess(lang))
        }
        val file = withContext(Dispatchers.IO) { files.find(command.fileName) }
            ?: return Outcome(false, Replies.fileNotFound(lang, command.fileName))
        return if (whatsApp.sendFile(contact, file)) {
            Outcome(true, Replies.fileSent(lang, file.name, contact.name))
        } else {
            Outcome(false, Replies.sendFailed(lang))
        }
    }

    private fun setAlarm(hour: Int, minute: Int, lang: Lang): Outcome {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (startSafely(intent)) Outcome(true, Replies.alarmSet(lang, hour, minute)) else Outcome(false, Replies.clockAppMissing(lang))
    }

    private fun setTimer(seconds: Int, lang: Lang): Outcome {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        return if (startSafely(intent)) Outcome(true, Replies.timerSet(lang, seconds)) else Outcome(false, Replies.clockAppMissing(lang))
    }

    private fun torch(on: Boolean, lang: Lang): Outcome {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return Outcome(false, Replies.noTorch(lang))
        cameras.setTorchMode(id, on)
        return Outcome(true, Replies.torch(lang, on))
    }

    private fun volume(change: VolumeChange, lang: Lang): Outcome {
        val audio = context.getSystemService(AudioManager::class.java)
        val direction = when (change) {
            VolumeChange.UP -> AudioManager.ADJUST_RAISE
            VolumeChange.DOWN -> AudioManager.ADJUST_LOWER
            VolumeChange.MUTE -> AudioManager.ADJUST_MUTE
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return Outcome(true, if (change == VolumeChange.MUTE) Replies.muted(lang) else null)
    }

    private fun systemToggle(target: SystemTarget, on: Boolean, lang: Lang): Outcome = when (target) {
        SystemTarget.DO_NOT_DISTURB, SystemTarget.SILENT -> quietMode(target, on, lang)
        SystemTarget.WIFI -> openPanel(Settings.Panel.ACTION_WIFI, "Wi-Fi", lang)
        SystemTarget.MOBILE_DATA, SystemTarget.AIRPLANE_MODE -> openPanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY, "Internet", lang)
        SystemTarget.BLUETOOTH -> openPanel(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth", lang)
        SystemTarget.HOTSPOT -> Outcome(false, Replies.hotspotLater(lang))
    }

    private fun openPanel(action: String, name: String, lang: Lang): Outcome =
        if (startSafely(Intent(action))) Outcome(true, Replies.panelOpened(lang, name)) else Outcome(false, Replies.cannotOpenSettings(lang, name))

    private fun quietMode(target: SystemTarget, on: Boolean, lang: Lang): Outcome {
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted) {
            startSafely(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return Outcome(false, Replies.needDndAccess(lang))
        }
        if (target == SystemTarget.SILENT) {
            val audio = context.getSystemService(AudioManager::class.java)
            audio.ringerMode = if (on) AudioManager.RINGER_MODE_SILENT else AudioManager.RINGER_MODE_NORMAL
            return Outcome(true, Replies.silent(lang, on))
        }
        notifications.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
        )
        return Outcome(true, Replies.dnd(lang, on))
    }

    private fun battery(lang: Lang): Outcome {
        val manager = context.getSystemService(BatteryManager::class.java)
        val percent = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return Outcome(true, Replies.battery(lang, percent, manager.isCharging))
    }

    // ---------------------------------------------------------------- brain

    private suspend fun brainReply(question: String, lang: Lang, voice: Voice, brainOn: Boolean) {
        if (!brainOn) {
            voice.say(Replies.brainOff(lang))
            return
        }
        if (!brain.isInstalled()) {
            voice.say(Replies.brainMissing(lang))
            return
        }
        VoiceStatus.state.value = VoiceState.THINKING
        if (!brain.isLoaded()) voice.progress(Replies.brainLoading(lang))
        val stream = feedback.stream(autoSilent = voice.autoSilent, forceSilent = voice.quiet, afterNarration = !brain.isLoaded())
        try {
            brain.answer(question).collect { piece ->
                VoiceStatus.state.value = VoiceState.SPEAKING
                stream.add(piece)
            }
            stream.finish()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            voice.say(Replies.brainError(lang))
        }
    }

    private fun looksLikeTask(text: String): Boolean {
        val words = CommandRouter.normalize(text).split(' ')
        return words.count { it in ACTION_WORDS } >= 2
    }

    private fun startSafely(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val OVERLAY_LINGER_MS = 1500L
        val SMS_SEND_LABELS = listOf("Send", "Send SMS", "Send message", "भेजें")
        val ACTION_WORDS = setOf(
            "open", "kholo", "send", "bhejo", "bhej", "call", "write", "likho", "type", "tap", "click",
            "set", "lagao", "scroll", "message", "whatsapp", "file", "chat", "alarm", "timer",
        )
    }
}
