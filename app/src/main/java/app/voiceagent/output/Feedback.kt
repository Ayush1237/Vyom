package app.voiceagent.output

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import app.voiceagent.core.Transliterator
import app.voiceagent.status.VoiceStatus
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Her voice. One shared instance for the whole app.
 *
 * Hindi text (Devanagari) is spoken with a Hindi voice and English with an English voice;
 * the user picks both in the app. In silent mode (volume at zero, phone on silent/vibrate, or a
 * call going on) she stays quiet: the reply is shown on screen and confirmed with a short vibration.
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
    private var englishVoiceName: String? = null
    private var hindiVoiceName: String? = null
    private var utterance = 0

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        tts.setLanguage(Locale.forLanguageTag("en-IN"))
        ready = true
    }

    /** Offline English and Hindi voices, Indian ones first. */
    fun offlineVoices(): List<Voice> {
        if (!ready) return emptyList()
        return tts.voices.orEmpty()
            .filter { (it.locale.language == "en" || it.locale.language == "hi") && !it.isNetworkConnectionRequired }
            .sortedWith(
                compareBy<Voice>(
                    { it.locale.language != "hi" },
                    { it.locale.country != "IN" },
                    { it.locale.toLanguageTag() },
                    { it.name },
                ),
            )
    }

    fun useVoices(english: String?, hindi: String?) {
        englishVoiceName = english
        hindiVoiceName = hindi
    }

    fun preview(name: String) {
        val voice = tts.voices.orEmpty().firstOrNull { it.name == name } ?: return
        tts.setVoice(voice)
        val line = if (voice.locale.language == "hi") "नमस्ते! मेरी आवाज़ ऐसी सुनाई देगी। कैसी लगी?" else "Hi! This is how I would sound."
        tts.speak(line, TextToSpeech.QUEUE_FLUSH, null, "preview")
    }

    /** Set while a call is ringing or going on: she never talks over a call. */
    @Volatile
    var holdSpeech = false

    fun isSilent(): Boolean =
        holdSpeech ||
            audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 ||
            audio.ringerMode != AudioManager.RINGER_MODE_NORMAL

    /**
     * Speaks [text] (and shows it). Silent when [forceSilent] ("work quietly") or when [autoSilent]
     * and the phone is muted: then it only shows the text and vibrates.
     * [queue] = wait for what she is already saying instead of cutting it off.
     */
    fun say(text: String, autoSilent: Boolean = true, forceSilent: Boolean = false, queue: Boolean = false) {
        VoiceStatus.reply.value = text
        if (forceSilent || (autoSilent && isSilent())) {
            buzz()
            return
        }
        speak(text, if (queue) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH)
    }

    /** A short progress line ("Opening WhatsApp"), queued after anything she is already saying. */
    fun narrate(text: String) {
        VoiceStatus.reply.value = text
        speak(text, TextToSpeech.QUEUE_ADD)
    }

    /** Speaks a long answer sentence by sentence while it is still being written. */
    fun stream(autoSilent: Boolean = true, forceSilent: Boolean = false, afterNarration: Boolean = false): SpeechStream =
        SpeechStream(forceSilent || (autoSilent && isSilent()), afterNarration)

    inner class SpeechStream internal constructor(private val silent: Boolean, afterNarration: Boolean) {
        private val shown = StringBuilder()
        private val pending = StringBuilder()
        private var first = !afterNarration

        fun add(piece: String) {
            val clean = cleanForSpeech(piece)
            shown.append(clean)
            pending.append(clean)
            VoiceStatus.reply.value = shown.toString().trim()
            val end = lastSentenceEnd(pending)
            if (end >= 0) {
                val sentence = pending.substring(0, end + 1)
                pending.delete(0, end + 1)
                speakPart(sentence)
            }
        }

        fun finish() {
            speakPart(pending.toString())
            pending.clear()
            if (silent) buzz()
        }

        private fun speakPart(text: String) {
            if (silent || text.isBlank()) return
            speak(text.trim(), if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD)
            first = false
        }
    }

    private fun speak(text: String, mode: Int) {
        if (!ready) return
        chooseVoiceFor(text)
        tts.speak(text, mode, null, "reply-${utterance++}")
    }

    private fun chooseVoiceFor(text: String) {
        val hindi = Transliterator.hasDevanagari(text)
        val all = tts.voices.orEmpty()
        val offline = all.filter { !it.isNetworkConnectionRequired }
        val wanted = if (hindi) hindiVoiceName else englishVoiceName
        val voice = all.firstOrNull { it.name == wanted }
            ?: if (hindi) {
                // Prefer an offline Hindi voice; an online one is better than reading Hindi with an English voice.
                offline.firstOrNull { it.locale.language == "hi" } ?: all.firstOrNull { it.locale.language == "hi" }
            } else {
                offline.firstOrNull { it.locale.toLanguageTag() == "en-IN" } ?: offline.firstOrNull { it.locale.language == "en" }
            }
        if (voice != null && tts.voice?.name != voice.name) tts.setVoice(voice)
    }

    /** True if any Hindi voice is installed. */
    fun hasHindiVoice(): Boolean = ready && tts.voices.orEmpty().any { it.locale.language == "hi" && !it.isNetworkConnectionRequired }

    /** Stop talking at once, e.g. when the user interrupts her. */
    fun stop() {
        if (ready) tts.stop()
    }

    /** Suspends until she has finished speaking. */
    suspend fun awaitSilence(maxMillis: Long = 60_000) {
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

        private val MARKUP = Regex("[*_#`>|~]+")

        /** Removes markdown symbols a model might add, so they are not read aloud. */
        fun cleanForSpeech(text: String): String = text.replace(MARKUP, "")

        /** Index of the last sentence end (., ?, !, ।, newline) followed by a space or end, or -1. */
        fun lastSentenceEnd(text: CharSequence): Int {
            for (i in text.length - 1 downTo 0) {
                val c = text[i]
                if (c == '\n' || c == '।' || ((c == '.' || c == '?' || c == '!') && (i == text.length - 1 || text[i + 1] == ' '))) {
                    return i
                }
            }
            return -1
        }
    }
}
