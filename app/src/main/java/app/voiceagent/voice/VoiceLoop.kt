package app.voiceagent.voice

import android.content.Context
import app.voiceagent.action.CommandExecutor
import app.voiceagent.audio.Listener
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.GuessKind
import app.voiceagent.core.IntentGuess
import app.voiceagent.core.IntentPredictor
import app.voiceagent.core.Lang
import app.voiceagent.core.Replies
import app.voiceagent.output.Earcons
import app.voiceagent.output.Feedback
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The conversation loop: listen → guess while you speak → act → reply → keep listening briefly.
 *
 * Human-like listening: each chunk of speech updates a guess of what you want, so she gets ready
 * early (loads the app list, warms up the brain). When the sentence is clearly complete she
 * answers after a very short pause instead of waiting for a long silence. After replying she
 * listens again for a few seconds, so you can follow up without the trigger. Triggering again
 * while she talks or works stops her at once.
 *
 * Hindi: listens with the Hindi recognizer (which also understands Hinglish and English words)
 * when Hindi or Hinglish is on; falls back to Indian English if the Hindi pack is missing.
 */
class VoiceLoop(
    context: Context,
    private val settings: SettingsRepository,
    private val feedback: Feedback,
    private val executor: CommandExecutor,
    private val scope: CoroutineScope,
    /** Called right before the microphone is needed, so the wake word listener can let go of it. */
    private val beforeListen: () -> Unit = {},
) : Listener.Callbacks {
    private val router = CommandRouter()
    private val predictor = IntentPredictor(router)
    private val earcons = Earcons()
    private val listener = Listener(context.applicationContext, this)

    private var followUp = false

    /** Set when a call or an alarm cut her off, so she doesn't start listening again by herself. */
    @Volatile
    private var interrupted = false

    /** False while she should not start a follow-up turn by herself (e.g. during a call). */
    var followUpAllowed: () -> Boolean = { true }
    private var humanListening = true
    private var lastPrepared: GuessKind? = null
    private var hindiUnavailable = false
    private var lastLang = Lang.EN
    private var work: Job? = null

    fun listenNow() {
        interrupted = false
        startListening(followUp = false)
    }

    /** A call rang or an alarm went off: stop talking and listening at once. Work in progress carries on. */
    fun pauseForInterruption() {
        interrupted = true
        feedback.stop()
        if (VoiceStatus.state.value == VoiceState.LISTENING) {
            listener.cancel()
            VoiceStatus.state.value = VoiceState.IDLE
        }
    }

    private fun startListening(followUp: Boolean) {
        this.followUp = followUp
        beforeListen()
        feedback.stop()
        if (!followUp) work?.cancel()
        scope.launch {
            val flags = settings.flags.first()
            humanListening = flags[FeatureFlag.HUMAN_LISTENING] == true
            val hindi = flags[FeatureFlag.LANG_HINDI] == true || flags[FeatureFlag.LANG_HINGLISH] == true
            val english = flags[FeatureFlag.LANG_ENGLISH] == true
            val (language, others) = when {
                hindi && !hindiUnavailable -> "hi-IN" to (if (english) listOf("en-IN") else emptyList())
                else -> "en-IN" to emptyList()
            }
            if (!followUp) {
                if (feedback.isSilent()) feedback.buzz() else earcons.listening()
                delay(EARCON_GAP_MS)
            }
            VoiceStatus.heard.value = ""
            VoiceStatus.state.value = VoiceState.LISTENING
            lastPrepared = null
            listener.start(language, others)
        }
    }

    override fun onPartial(text: String) {
        VoiceStatus.heard.value = text
        val guess = predictor.predict(text)
        if (guess.kind != lastPrepared && guess.confidence >= 0.7) {
            lastPrepared = guess.kind
            prepare(guess)
        }
        if (humanListening && predictor.isLikelyComplete(text)) {
            listener.finishSoon(QUICK_FINISH_MS)
        } else {
            listener.keepListening()
        }
    }

    override fun onFinal(text: String) {
        VoiceStatus.heard.value = text
        VoiceStatus.state.value = VoiceState.THINKING
        lastLang = Lang.detect(text)
        work = scope.launch {
            executor.handle(text)
            VoiceStatus.state.value = VoiceState.SPEAKING
            feedback.awaitSilence()
            if (humanListening && !interrupted && followUpAllowed()) {
                startListening(followUp = true)
            } else {
                VoiceStatus.state.value = VoiceState.IDLE
            }
        }
    }

    override fun onNothingHeard() {
        VoiceStatus.state.value = VoiceState.IDLE
        if (!followUp) feedback.say(Replies.didNotCatch(lastLang))
    }

    override fun onFailed(message: String) {
        VoiceStatus.state.value = VoiceState.IDLE
        if (!feedback.isSilent()) earcons.error()
        feedback.say(message)
    }

    override fun onLanguageUnavailable(languageTag: String) {
        if (languageTag == "hi-IN" && !hindiUnavailable) {
            // Hindi pack is downloading: listen in English for now, try Hindi again next time the app starts.
            hindiUnavailable = true
            startListening(followUp = followUp)
            return
        }
        onFailed("The offline speech pack is downloading. Please try again in a minute.")
    }

    /** Get ready for what the user is probably asking, before they finish speaking. */
    private fun prepare(guess: IntentGuess) {
        when (guess.kind) {
            GuessKind.OPEN_APP -> scope.launch { executor.warmUp() }
            GuessKind.QUESTION -> executor.warmUpBrain()
            else -> Unit
        }
    }

    fun shutdown() {
        work?.cancel()
        listener.cancel()
        earcons.release()
    }

    private companion object {
        const val EARCON_GAP_MS = 180L
        const val QUICK_FINISH_MS = 350L
    }
}
