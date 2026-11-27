package app.voiceagent.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.voiceagent.MainActivity
import app.voiceagent.R
import app.voiceagent.action.CommandExecutor
import app.voiceagent.brain.Brain
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.Lang
import app.voiceagent.core.WakeMatcher
import app.voiceagent.memory.MemoryStore
import app.voiceagent.output.Feedback
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import app.voiceagent.voice.VoiceLoop
import app.voiceagent.wake.WakeWordEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps Vyom alive while the master switch is on and runs the voice loop.
 * Triggers: "Hey Vyom" (or the owner's own wake phrases), the notification's Talk button,
 * the Quick Settings tile, the in-app orb and a long press on volume-down.
 */
class AssistantService : LifecycleService() {
    private lateinit var loop: VoiceLoop
    private lateinit var wake: WakeWordEngine
    private lateinit var executor: CommandExecutor
    private var wakeLock: PowerManager.WakeLock? = null

    /** Bumped when the wake model finishes downloading, so listening starts without a restart. */
    private val wakeRefresh = MutableStateFlow(0)

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsRepository(this)
        val feedback = Feedback.get(this)
        executor = CommandExecutor(this, feedback, settings)
        wake = WakeWordEngine(
            this,
            lifecycleScope,
            onWake = { loop.listenNow() },
            onSos = { phrase ->
                lifecycleScope.launch { executor.startSos(Lang.detect(phrase), discreet = phrase !in WakeMatcher.DEFAULT_SOS) }
            },
        )
        loop = VoiceLoop(this, settings, feedback, executor, lifecycleScope, beforeListen = { stopWake() })
        lifecycleScope.launch {
            settings.voiceName.combine(settings.hindiVoiceName) { en, hi -> en to hi }
                .collect { (en, hi) -> feedback.useVoices(en, hi) }
        }
        // Her personality and what she remembers go into the offline brain.
        lifecycleScope.launch {
            settings.flags.combine(MemoryStore.get(this@AssistantService).facts) { flags, facts -> flags to facts }
                .collect { (flags, facts) ->
                    Brain.get(this@AssistantService).setPersona(
                        personality = flags[FeatureFlag.PERSONALITY] != false,
                        support = flags[FeatureFlag.EMOTIONAL_SUPPORT] != false,
                        memories = if (flags[FeatureFlag.COMPANION_MEMORY] != false) facts else emptyList(),
                    )
                }
        }
        // Wake word: listen only while she is idle, so the microphone is never used twice.
        lifecycleScope.launch {
            combine(
                VoiceStatus.state,
                settings.flags,
                settings.wakePhrases,
                settings.sosPhrases,
                wakeRefresh,
            ) { state, flags, phrases, sos, _ ->
                WakeConfig(
                    listen = state == VoiceState.IDLE && flags[FeatureFlag.WAKE_WORD] != false,
                    phrases = phrases,
                    sos = if (flags[FeatureFlag.SOS] != false) sos else emptyList(),
                )
            }.collectLatest { config ->
                wake.wakePhrases = config.phrases
                wake.sosPhrases = config.sos
                if (config.listen) {
                    delay(WAKE_RESUME_DELAY_MS)
                    startWake()
                } else {
                    stopWake()
                }
            }
        }
        instance = this
        VoiceStatus.state.value = VoiceState.IDLE
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        try {
            startInForeground()
        } catch (e: Exception) {
            // Android refused to (re)start the microphone service in the background.
            // It starts again when the user opens the app and turns the switch on.
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_LISTEN) loop.listenNow()
        return START_STICKY
    }

    fun listenNow() = loop.listenNow()

    /** Call after the wake word model has been downloaded. */
    fun refreshWake() {
        wakeRefresh.value++
    }

    private fun startWake() {
        wake.start()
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
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Vyom status", NotificationManager.IMPORTANCE_LOW),
        )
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
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_vyom_small)
            .setColor(0xFF8B5CF6.toInt())
            .setContentTitle("Vyom is on")
            .setContentText("Say \"Hey Vyom\", hold volume-down or tap Talk.")
            .setContentIntent(open)
            .addAction(R.drawable.ic_vyom_small, "Talk", talk)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
    }

    override fun onDestroy() {
        instance = null
        stopWake()
        wake.release()
        loop.shutdown()
        VoiceStatus.state.value = VoiceState.OFF
        super.onDestroy()
    }

    private data class WakeConfig(val listen: Boolean, val phrases: List<String>, val sos: List<String>)

    companion object {
        const val ACTION_LISTEN = "app.voiceagent.action.LISTEN"
        private const val CHANNEL_ID = "assistant_status"
        private const val NOTIFICATION_ID = 1
        private const val WAKE_RESUME_DELAY_MS = 400L

        /** Renewed every time she goes back to listening for the wake word. */
        private const val WAKE_LOCK_MS = 6 * 60 * 60 * 1000L

        /** The running service, or null when the master switch is off. */
        @Volatile
        var instance: AssistantService? = null
            private set
    }
}
