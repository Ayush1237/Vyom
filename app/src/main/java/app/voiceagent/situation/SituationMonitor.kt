package app.voiceagent.situation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.content.ContextCompat
import app.voiceagent.core.Situation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Watches what else is going on (calls, other apps using the microphone, battery) so Vyom can
 * step aside by herself. Cheap: it only listens to system callbacks, it never polls on new phones.
 */
class SituationMonitor(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val power = app.getSystemService(PowerManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(Situation())
    val state: StateFlow<Situation> = _state.asStateFlow()

    /** Vyom's own wake listener holds the microphone; it is not "another app". */
    @Volatile
    var ownRecording = false
        set(value) {
            field = value
            updateRecording()
        }

    private var activeRecordings = 0
    private var started = false

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>?) {
            activeRecordings = configs?.size ?: 0
            updateRecording()
        }
    }

    // Created only on Android 12+, where this listener type exists.
    private val modeListener by lazy { AudioManager.OnModeChangedListener { updateCall() } }

    private val pollMode = object : Runnable {
        override fun run() {
            updateCall()
            main.postDelayed(this, MODE_POLL_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> updateBattery(intent)
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> _state.update { it.copy(batterySaver = power.isPowerSaveMode) }
            }
        }
    }

    fun start() {
        if (started) return
        started = true
        audio.registerAudioRecordingCallback(recordingCallback, main)
        activeRecordings = audio.activeRecordingConfigurations.size
        updateRecording()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audio.addOnModeChangedListener(ContextCompat.getMainExecutor(app), modeListener)
        } else {
            main.post(pollMode)
        }
        updateCall()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)?.let { updateBattery(it) }
        _state.update { it.copy(batterySaver = power.isPowerSaveMode) }
    }

    fun stop() {
        if (!started) return
        started = false
        audio.unregisterAudioRecordingCallback(recordingCallback)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) audio.removeOnModeChangedListener(modeListener) else main.removeCallbacks(pollMode)
        try {
            app.unregisterReceiver(receiver)
        } catch (e: Exception) {
            // Not registered.
        }
    }

    private fun updateRecording() {
        val others = activeRecordings - if (ownRecording) 1 else 0
        _state.update { it.copy(otherAppRecording = others > 0) }
    }

    private fun updateCall() {
        val inCall = isCallMode(audio.mode)
        _state.update { it.copy(inCall = inCall) }
    }

    private fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val percent = if (level >= 0 && scale > 0) level * 100 / scale else 100
        _state.update { it.copy(batteryPercent = percent, charging = plugged) }
    }

    companion object {
        private const val MODE_POLL_MS = 3000L

        /** Ringing, a phone call, or a WhatsApp/video call. */
        fun isCallMode(mode: Int): Boolean = mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == MODE_CALL_SCREENING

        private const val MODE_CALL_SCREENING = 4
    }
}
