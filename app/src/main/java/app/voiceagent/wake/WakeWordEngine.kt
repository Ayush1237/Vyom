package app.voiceagent.wake

import android.content.Context
import app.voiceagent.core.WakeMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * Always-on, fully offline listening for the wake word ("Hey Vyom") and SOS phrases, even with
 * the screen off and the phone across the room. Uses a small on-device Hindi model; nothing is
 * recorded or sent anywhere. It pauses itself while Vyom is listening to a command, so the
 * microphone is never used twice at once.
 */
class WakeWordEngine(
    context: Context,
    private val scope: CoroutineScope,
    private val onWake: (phrase: String) -> Unit,
    private val onSos: (phrase: String) -> Unit,
) {
    private val store = WakeModelStore(context)
    private var model: Model? = null
    private var service: SpeechService? = null
    private var recognizer: Recognizer? = null

    /** False after [stop], so a model that finishes loading late does not grab the microphone. */
    private var wanted = false

    @Volatile
    private var wakeTargets = WakeMatcher.compile(WakeMatcher.DEFAULT_WAKE)

    @Volatile
    private var sosTargets = WakeMatcher.compile(WakeMatcher.DEFAULT_SOS)

    /** The text heard last time, so a repeated partial result is not checked twice. */
    private var lastHeard = ""

    fun setPhrases(wake: List<String>, sos: List<String>) {
        wakeTargets = WakeMatcher.compile(wake)
        sosTargets = WakeMatcher.compile(sos)
    }

    val isRunning: Boolean get() = service != null

    /** Starts listening if the model is downloaded. Safe to call repeatedly. Main thread. */
    fun start() {
        wanted = true
        if (service != null || !store.isReady()) return
        scope.launch {
            val loaded = model ?: withContext(Dispatchers.IO) {
                try {
                    LibVosk.setLogLevel(LogLevel.WARNINGS)
                    Model(store.modelDir.absolutePath)
                } catch (e: Exception) {
                    null
                }
            }?.also { model = it } ?: return@launch
            if (service != null || !wanted) return@launch
            try {
                val rec = Recognizer(loaded, SAMPLE_RATE).also { recognizer = it }
                service = SpeechService(rec, SAMPLE_RATE).also { it.startListening(listener) }
            } catch (e: Exception) {
                service = null
                recognizer?.close()
                recognizer = null
            }
        }
    }

    /** Releases the microphone (e.g. while Vyom listens to a command). Main thread. */
    fun stop() {
        wanted = false
        service?.let {
            try {
                it.stop()
                it.shutdown()
            } catch (e: Exception) {
                // Already stopped.
            }
        }
        service = null
        recognizer?.close()
        recognizer = null
    }

    fun release() {
        stop()
        model?.close()
        model = null
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = check(hypothesis, "partial")

        override fun onResult(hypothesis: String?) = check(hypothesis, "text")

        override fun onFinalResult(hypothesis: String?) = check(hypothesis, "text")

        override fun onError(exception: Exception?) {
            val again = wanted
            stop()
            if (again) {
                wanted = true
                restartAfterError()
            }
        }

        override fun onTimeout() {
            stop()
            start()
        }
    }

    private fun restartAfterError() {
        // e.g. the microphone was busy (a call); try again shortly if still wanted.
        scope.launch {
            kotlinx.coroutines.delay(RETRY_MS)
            if (wanted && service == null) start()
        }
    }

    private fun check(json: String?, field: String) {
        val heard = try {
            JSONObject(json ?: return).optString(field)
        } catch (e: Exception) {
            return
        }
        if (heard.isBlank() || heard == lastHeard) return
        lastHeard = if (field == "partial") heard else ""
        WakeMatcher.match(heard, sosTargets)?.let { phrase ->
            stop()
            onSos(phrase)
            return
        }
        WakeMatcher.match(heard, wakeTargets)?.let { phrase ->
            stop()
            onWake(phrase)
        }
    }

    private companion object {
        const val SAMPLE_RATE = 16000f
        const val RETRY_MS = 5000L
    }
}
