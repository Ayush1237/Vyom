package app.voiceagent.output

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import app.voiceagent.status.VoiceStatus
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Her voice. One shared instance for the whole app.
 *
 * In silent mode (volume at zero or phone on silent/vibrate) she stays quiet: the reply is
 * shown on screen and confirmed with a short vibration instead.
 *
 * Uses the phone's offline text-to-speech voices; the user picks the female voice they like.
 * A custom offline voice of our own can replace this later without changing callers.
 */
class Feedback private constructor(private val appContext: Context) : TextToSpeech.OnInitListener {
    private val audio = appContext.getSystemService(AudioManager::class.java)
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    private val tts = TextToSpeech(appContext, this)

    @Volatile
    private var ready = false
    private var wantedVoice: String? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts.setLanguage(Locale.forLanguageTag("en-IN"))
        ready = true
        applyVoice()
    }

    /** Offline English and Hindi voices, Indian English first. */
    fun offlineVoices(): List<Voice> {
        if (!ready) return emptyList()
        return tts.voices.orEmpty()
            .filter { (it.locale.language == "en" || it.locale.language == "hi") && !it.isNetworkConnectionRequired }
            .sortedWith(compareBy<Voice>({ it.locale.toLanguageTag() != "en-IN" }, { it.locale.toLanguageTag() }, { it.name }))
    }

    fun useVoice(name: String?) {
        wantedVoice = name
        if (ready) applyVoice()
    }

    fun preview(name: String) {
        val voice = tts.voices.orEmpty().firstOrNull { it.name == name } ?: return
        tts.setVoice(voice)
        tts.speak("Hi! This is how I would sound. Kaisa laga?", TextToSpeech.QUEUE_FLUSH, null, "preview")
    }

    private fun applyVoice() {
        val voices = tts.voices.orEmpty()
        val chosen = voices.firstOrNull { it.name == wantedVoice }
            ?: voices.firstOrNull {
                it.locale.toLanguageTag() == "en-IN" && !it.isNetworkConnectionRequired &&
                    it.name.contains("female", ignoreCase = true)
            }
        chosen?.let { tts.setVoice(it) }
    }

    fun isSilent(): Boolean =
        audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 ||
            audio.ringerMode != AudioManager.RINGER_MODE_NORMAL

    fun say(text: String, autoSilent: Boolean = true) {
        VoiceStatus.reply.value = text
        if (autoSilent && isSilent()) {
            buzz()
            return
        }
        if (!ready) return
        if (wantedVoice != null && tts.voice?.name != wantedVoice) applyVoice()
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    /** Stop talking at once, e.g. when the user interrupts her. */
    fun stop() {
        if (ready) tts.stop()
    }

    /** Suspends until she has finished speaking. */
    suspend fun awaitSilence(maxMillis: Long = 20_000) {
        var waited = 200L
        delay(waited)
        while (ready && tts.isSpeaking && waited < maxMillis) {
            delay(100)
            waited += 100
        }
    }

    /** Short vibration pulses: 1 = done or listening, 2 = needs attention. */
    fun buzz(pulses: Int = 1) {
        val timings = LongArray(pulses * 2) { i ->
            when {
                i == 0 -> 0L
                i % 2 == 1 -> 80L
                else -> 120L
            }
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(timings, -1))
    }

    companion object {
        @Volatile
        private var instance: Feedback? = null

        fun get(context: Context): Feedback =
            instance ?: synchronized(this) {
                instance ?: Feedback(context.applicationContext).also { instance = it }
            }
    }
}
