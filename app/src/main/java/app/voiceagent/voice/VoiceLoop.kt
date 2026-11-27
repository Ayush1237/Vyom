package app.voiceagent.voice

import android.content.Context
import app.voiceagent.action.CommandExecutor
import app.voiceagent.audio.Listener
import app.voiceagent.core.CommandRouter
import app.voiceagent.core.FeatureFlag
import app.voiceagent.core.GuessKind
import app.voiceagent.core.IntentGuess
import app.voiceagent.core.IntentPredictor
import app.voiceagent.output.Earcons
import app.voiceagent.output.Feedback
import app.voiceagent.settings.SettingsRepository
import app.voiceagent.status.VoiceState
import app.voiceagent.status.VoiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The conversation loop: listen → guess while you speak → act → reply → keep listening briefly.
 *
 * Human-like listening: each chunk of speech updates a guess of what you want, so she gets ready
 * early (e.g. loads the app list for "open ..."). When the sentence is clearly complete she
 * answers after a very short pause instead of waiting for a long silence. After replying she
 * listens again for a few seconds, so you can follow up without the trigger. Speaking over her
 * (trigger again) stops her at once.
 */
class VoiceLoop(
    context: Context,
    private val settings: SettingsRepository,
    private val feedback: Feedback,
    private val executor: CommandExecutor,
    private val scope: CoroutineScope,
) : Listener.Callbacks {
    private val router = CommandRouter()
    private val predictor = IntentPredictor(router)
    private val earcons = Earcons()
    private val listener = Listener(context.applicationContext, this)

    private var followUp = false
    private var humanListening = true
    private var lastPrepared: GuessKind? = null

    fun listenNow() = startListening(followUp = false)

    private fun startListening(followUp: Boolean) {
        this.followUp = followUp
        feedback.stop()
        scope.launch {
            val flags = settings.flags.first()
            humanListening = flags[FeatureFlag.HUMAN_LISTENING] == true
            val hindiOnly = flags[FeatureFlag.LANG_HINDI] == true &&
                flags[FeatureFlag.LANG_ENGLISH] != true && flags[FeatureFlag.LANG_HINGLISH] != true
            val language = if (hindiOnly) "hi-IN" else "en-IN"

            if (!followUp) {
                if (feedback.isSilent()) feedback.buzz() else earcons.listening()
                delay(EARCON_GAP_MS)
            }
            VoiceStatus.heard.value = ""
            VoiceStatus.state.value = VoiceState.LISTENING
            lastPrepared = null
            listener.start(language)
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
        scope.launch {
            executor.execute(router.route(text))
            VoiceStatus.state.value = VoiceState.SPEAKING
            feedback.awaitSilence()
            if (humanListening) startListening(followUp = true) else VoiceStatus.state.value = VoiceState.IDLE
        }
    }

    override fun onNothingHeard() {
        VoiceStatus.state.value = VoiceState.IDLE
        if (!followUp) feedback.say("I didn't catch that.")
    }

    override fun onFailed(message: String) {
        VoiceStatus.state.value = VoiceState.IDLE
        if (!feedback.isSilent()) earcons.error()
        feedback.say(message)
    }

    /** Get ready for what the user is probably asking, before they finish speaking. */
    private fun prepare(guess: IntentGuess) {
        when (guess.kind) {
            GuessKind.OPEN_APP -> scope.launch { executor.warmUp() }
            else -> Unit // M3: warm up the LLM for QUESTION
        }
    }

    fun shutdown() {
        listener.cancel()
        earcons.release()
    }

    private companion object {
        const val EARCON_GAP_MS = 180L
        const val QUICK_FINISH_MS = 350L
    }
}
