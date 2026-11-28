package app.voiceagent.output

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

/**
 * Like Siri: music and videos pause while Vyom listens and talks, and carry on afterwards.
 * If a call rings or an alarm goes off while she is busy, [onInterrupted] stops her.
 */
class FocusKeeper(context: Context, private val onInterrupted: () -> Unit) {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private var request: AudioFocusRequest? = null

    fun hold() {
        if (request != null) return
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                // A ringing call or an alarm wants the speaker: stop at once. Music the user asked
                // for (a permanent loss) is left alone.
                if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) onInterrupted()
            }, Handler(Looper.getMainLooper()))
            .build()
        if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) request = focus
    }

    fun release() {
        request?.let { audio.abandonAudioFocusRequest(it) }
        request = null
    }
}
