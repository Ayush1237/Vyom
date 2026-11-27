package app.voiceagent.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import app.voiceagent.MainActivity
import app.voiceagent.action.CommandExecutor
import app.voiceagent.output.Feedback
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import app.voiceagent.voice.VoiceLoop
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps the assistant alive while the master switch is on and runs the voice loop.
 * Triggers: the notification's Talk button, the Quick Settings tile, the in-app Talk button,
 * and a long press on volume-down. The wake word joins in M1b once her name is chosen.
 */
class AssistantService : LifecycleService() {
    private lateinit var loop: VoiceLoop

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsRepository(this)
        val feedback = Feedback.get(this)
        loop = VoiceLoop(this, settings, feedback, CommandExecutor(this, feedback, settings), lifecycleScope)
        lifecycleScope.launch {
            settings.voiceName.combine(settings.hindiVoiceName) { en, hi -> en to hi }
                .collect { (en, hi) -> feedback.useVoices(en, hi) }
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

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Assistant status", NotificationManager.IMPORTANCE_LOW),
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
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Assistant is on")
            .setContentText("Hold volume-down or tap Talk. Bolkar kaam karwaiye.")
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_btn_speak_now, "Talk", talk)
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
        loop.shutdown()
        VoiceStatus.state.value = VoiceState.OFF
        super.onDestroy()
    }

    companion object {
        const val ACTION_LISTEN = "app.voiceagent.action.LISTEN"
        private const val CHANNEL_ID = "assistant_status"
        private const val NOTIFICATION_ID = 1

        /** The running service, or null when the master switch is off. */
        @Volatile
        var instance: AssistantService? = null
            private set
    }
}
