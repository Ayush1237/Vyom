package app.voiceagent.output

import android.media.AudioManager
import android.media.ToneGenerator

/**
 * Signature sounds, so a blind user always knows her state without words.
 * Placeholder system tones for now; the voice designer replaces them with our own sounds.
 */
class Earcons {
    private val tones: ToneGenerator? = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 70)
    } catch (e: RuntimeException) {
        null
    }

    fun listening() = play(ToneGenerator.TONE_PROP_BEEP, 120)

    fun done() = play(ToneGenerator.TONE_PROP_ACK, 150)

    fun error() = play(ToneGenerator.TONE_PROP_NACK, 200)

    private fun play(tone: Int, millis: Int) {
        tones?.startTone(tone, millis)
    }

    fun release() {
        tones?.release()
    }
}
