package app.voiceagent.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Hears the user in small chunks: partial text arrives many times a second while they speak.
 *
 * Privacy: uses the phone's on-device recognizer only, so the user's voice never leaves the phone.
 * [finishSoon] lets the caller end listening early when the sentence is clearly complete,
 * which is what makes replies feel instant instead of waiting for a long silence.
 *
 * Must be used from the main thread.
 */
class Listener(private val context: Context, private val callbacks: Callbacks) {

    interface Callbacks {
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onNothingHeard()
        fun onFailed(message: String)
    }

    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var lastIntent: Intent? = null
    private val finish = Runnable { recognizer?.stopListening() }

    fun start(languageTag: String) {
        cancel()
        val r = createOnDevice() ?: run {
            callbacks.onFailed(
                "Offline speech recognition isn't ready on this phone. " +
                    "Please install the offline speech pack for your language in Google's speech settings.",
            )
            return
        }
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit

            override fun onPartialResults(partialResults: Bundle?) {
                firstText(partialResults)?.takeIf { it.isNotBlank() }?.let { callbacks.onPartial(it) }
            }

            override fun onResults(results: Bundle?) {
                main.removeCallbacks(finish)
                val text = firstText(results)
                if (text.isNullOrBlank()) callbacks.onNothingHeard() else callbacks.onFinal(text)
            }

            override fun onError(error: Int) {
                main.removeCallbacks(finish)
                handleError(error)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        lastIntent = intent
        r.startListening(intent)
    }

    /** The sentence looks complete: stop after [delayMillis] unless more words arrive. */
    fun finishSoon(delayMillis: Long) {
        main.removeCallbacks(finish)
        main.postDelayed(finish, delayMillis)
    }

    /** More words are coming: cancel a pending early finish. */
    fun keepListening() {
        main.removeCallbacks(finish)
    }

    fun cancel() {
        main.removeCallbacks(finish)
        recognizer?.destroy()
        recognizer = null
    }

    private fun createOnDevice(): SpeechRecognizer? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            null
        }

    private fun handleError(error: Int) {
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> callbacks.onNothingHeard()
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> callbacks.onFailed("I need the microphone permission.")
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    lastIntent?.let { recognizer?.triggerModelDownload(it) }
                }
                callbacks.onFailed("The offline speech pack for this language is downloading. Please try again in a minute.")
            }
            else -> callbacks.onFailed("I couldn't hear that properly. Please try again.")
        }
    }

    private fun firstText(bundle: Bundle?): String? =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
}
