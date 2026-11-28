package app.voiceagent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.voiceagent.CrashLog
import app.voiceagent.MainActivity
import app.voiceagent.R
import app.voiceagent.action.CommandExecutor
import app.voiceagent.brain.Brain
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.Lang
import app.voiceagent.core.SituationPolicy
import app.voiceagent.core.WakeMatcher
import app.voiceagent.core.WakePause
import app.voiceagent.memory.MemoryStore
import app.voiceagent.output.Feedback
import app.voiceagent.output.FocusKeeper
import app.voiceagent.safety.PaymentGuard
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.situation.SituationMonitor
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import app.voiceagent.voice.VoiceLoop
import app.voiceagent.wake.WakeWordEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Keeps Vyom alive while the master switch is on and runs the voice loop.
 * Triggers: "Hey Vyom" (or the owner's own wake phrases), the notification's Talk button,
 * the Quick Settings tile, the in-app orb and a long press on volume-down.
 *
 * She also steps aside by herself so nothing needs switching on and off: the wake word rests
 * during calls, while other apps record and on low battery; music pauses while she talks;
 * a ringing call cuts her off; and phone control comes back after a payment app is left.
 */
class AssistantService : LifecycleService() {
    private lateinit var loop: VoiceLoop
    private lateinit var wake: WakeWordEngine
    private lateinit var executor: CommandExecutor
    private lateinit var monitor: SituationMonitor
    private lateinit var focus: FocusKeeper
    private lateinit var feedback: Feedback
    private var wakeLock: PowerManager.WakeLock? = null

    /** Bumped when the wake model finishes downloading, so listening starts without a restart. */
    private val wakeRefresh = MutableStateFlow(0)
    private var smartPause = true

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsRepository(this)
        feedback = Feedback.get(this)
        executor = CommandExecutor(this, feedback, settings)
        monitor = SituationMonitor(this).also { it.start() }
        wake = WakeWordEngine(
            this,
            lifecycleScope,
            onWake = { listenNow() },
            onSos = { phrase ->
                lifecycleScope.launch { executor.startSos(Lang.detect(phrase), discreet = phrase !in WakeMatcher.DEFAULT_SOS) }
            },
        )
        loop = VoiceLoop(this, settings, feedback, executor, lifecycleScope, beforeListen = { stopWake() })
        loop.followUpAllowed = { !monitor.state.value.inCall }
        focus = FocusKeeper(this) { loop.pauseForInterruption() }

        lifecycleScope.launch {
            settings.voiceName.combine(settings.hindiVoiceName) { en, hi -> en to hi }
                .collect { (en, hi) -> feedback.useVoices(en, hi) }
        }
        // Her personality and what she remembers go into the offline brain.
        lifecycleScope.launch {
            settings.flags.combine(MemoryStore.get(this@AssistantService).facts) { flags, facts -> flags to facts }
                .collect { (flags, facts) ->
                    smartPause = flags[FeatureFlag.SMART_PAUSE] != false
                    Brain.get(this@AssistantService).setPersona(
                        personality = flags[FeatureFlag.PERSONALITY] != false,
                        support = flags[FeatureFlag.EMOTIONAL_SUPPORT] != false,
                        memories = if (flags[FeatureFlag.COMPANION_MEMORY] != false) facts else emptyList(),
                    )
                }
        }
        // Never talk over a call.
        lifecycleScope.launch {
            combine(monitor.state, settings.flags) { s, flags -> !SituationPolicy.speakAloud(s, flags[FeatureFlag.SMART_PAUSE] != false) }
                .distinctUntilChanged()
                .collect { hold ->
                    feedback.holdSpeech = hold
                    if (hold) feedback.stop()
                }
        }
        // Music and videos pause while she listens and talks, like Siri.
        lifecycleScope.launch {
            VoiceStatus.state.map { it != VoiceState.IDLE && it != VoiceState.OFF }.distinctUntilChanged().collect { busy ->
                if (busy && smartPause && !monitor.state.value.inCall) focus.hold() else focus.release()
            }
        }
        // Wake word: listen only while she is idle and nothing else needs the microphone.
        lifecycleScope.launch {
            combine(
                VoiceStatus.state,
                settings.flags,
                settings.wakePhrases.combine(settings.sosPhrases) { w, s -> w to s },
                monitor.state,
                wakeRefresh,
            ) { state, flags, (phrases, sos), situation, _ ->
                val pause = SituationPolicy.wakePause(
                    situation,
                    smartPause = flags[FeatureFlag.SMART_PAUSE] != false,
                    saveBattery = flags[FeatureFlag.SAVE_BATTERY] != false,
                )
                WakeConfig(
                    listen = state == VoiceState.IDLE && flags[FeatureFlag.WAKE_WORD] != false && pause == WakePause.NONE,
                    phrases = phrases,
                    sos = if (flags[FeatureFlag.SOS] != false) sos else emptyList(),
                )
            }.distinctUntilChanged().collectLatest { config ->
                wake.setPhrases(config.phrases, config.sos)
                if (config.listen) {
                    delay(WAKE_RESUME_DELAY_MS)
                    startWake()
                } else {
                    stopWake()
                }
            }
        }
        // After stepping aside for a payment app, come back once the user has left it.
        lifecycleScope.launch {
            PaymentGuard.paused.collectLatest { pkg ->
                if (pkg == null) return@collectLatest
                while (isActive) {
                    delay(PAYMENT_CHECK_MS)
                    if (PhoneControlService.instance != null) {
                        PaymentGuard.clearPaused(this@AssistantService)
                        break
                    }
                    if (!PaymentGuard.canAutoResume(this@AssistantService)) continue
                    val onScreen = PaymentGuard.foregroundApp(this@AssistantService) ?: continue
                    if (onScreen !in PaymentGuard.sensitiveApps(this@AssistantService) && onScreen !in PASSING) {
                        PaymentGuard.resume(this@AssistantService)
                        break
                    }
                }
            }
        }
        instance = this
        VoiceStatus.state.value = VoiceState.IDLE
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!startInForeground()) {
            // Android allows the microphone only after the user taps something (e.g. after a
            // restart). Ask with a notification instead of failing quietly.
            CrashLog.note(this, "Microphone service not allowed to start in the background")
            postTapToStart(this)
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java).cancel(TAP_TO_START_ID)
        if (intent?.action == ACTION_LISTEN) listenNow()
        return START_STICKY
    }

    /** Any trigger: bring phone control back first if she stepped aside and the payment app is closed. */
    fun listenNow() {
        if (PaymentGuard.paused.value != null && PhoneControlService.instance == null && PaymentGuard.canAutoResume(this)) {
            lifecycleScope.launch {
                val onScreen = PaymentGuard.foregroundApp(this@AssistantService)
                if (onScreen == null || onScreen !in PaymentGuard.sensitiveApps(this@AssistantService)) {
                    PaymentGuard.resume(this@AssistantService)
                }
            }
        }
        loop.listenNow()
    }

    /** Call after the wake word model has been downloaded. */
    fun refreshWake() {
        wakeRefresh.value++
    }

    private fun startWake() {
        wake.start()
        monitor.ownRecording = true
        // Keeps the processor awake enough to hear "Hey Vyom" with the screen off.
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "vyom:wake")
                .apply { setReferenceCounted(false) }
        }
        wakeLock?.takeIf { !it.isHeld }?.acquire(WAKE_LOCK_MS)
    }

    private fun stopWake() {
        wake.stop()
        monitor.ownRecording = false
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    /** False if Android refused the microphone service (the app was not in use). */
    private fun startInForeground(): Boolean {
        val notification = statusNotification()
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            true
        } catch (e: Exception) {
            // Keep Android's promise (startForeground must be called) with a type allowed in the background.
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (ignored: Exception) {
                // Nothing more we can do.
            }
            false
        }
    }

    private fun statusNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Vyom status", NotificationManager.IMPORTANCE_LOW))
        val talk = PendingIntent.getForegroundService(
            this,
            1,
            Intent(this, AssistantService::class.java).setAction(ACTION_LISTEN),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val open = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vyom_small)
            .setColor(0xFF8B5CF6.toInt())
            .setContentTitle("Vyom is on")
            .setContentText("Say \"Hey Vyom\", hold volume-down or tap Talk.")
            .setContentIntent(open)
            .addAction(R.drawable.ic_vyom_small, "Talk", talk)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        instance = null
        stopWake()
        wake.release()
        focus.release()
        monitor.stop()
        feedback.holdSpeech = false
        loop.shutdown()
        VoiceStatus.state.value = VoiceState.OFF
        super.onDestroy()
    }

    private data class WakeConfig(val listen: Boolean, val phrases: List<String>, val sos: List<String>)

    companion object {
        const val ACTION_LISTEN = "app.voiceagent.action.LISTEN"
        private const val CHANNEL_ID = "assistant_status"
        private const val RESTART_CHANNEL_ID = "vyom_restart"
        private const val NOTIFICATION_ID = 1
        private const val TAP_TO_START_ID = 8
        private const val WAKE_RESUME_DELAY_MS = 400L
        private const val PAYMENT_CHECK_MS = 1500L

        /** Screens shown for a moment during a payment that are not "leaving the app". */
        private val PASSING = setOf("com.android.systemui", "android")

        /** Renewed every time she goes back to listening for the wake word. */
        private const val WAKE_LOCK_MS = 6 * 60 * 60 * 1000L

        /** The running service, or null when the master switch is off. */
        @Volatile
        var instance: AssistantService? = null
            private set

        /**
         * "Tap to start Vyom": after a phone restart Android lets an app use the microphone only
         * once the user taps something, so this one tap brings her back.
         */
        fun postTapToStart(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(RESTART_CHANNEL_ID, "Start Vyom after a restart", NotificationManager.IMPORTANCE_DEFAULT),
            )
            val start = PendingIntent.getForegroundService(
                context,
                4,
                Intent(context, AssistantService::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val notice = NotificationCompat.Builder(context, RESTART_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_vyom_small)
                .setColor(0xFF8B5CF6.toInt())
                .setContentTitle("Tap to start Vyom")
                .setContentText("After a restart, Android needs one tap before Vyom can listen.")
                .setContentIntent(start)
                .setAutoCancel(true)
                .build()
            try {
                manager.notify(TAP_TO_START_ID, notice)
            } catch (e: SecurityException) {
                // Notifications are off; opening the app starts Vyom too.
            }
        }
    }
}
