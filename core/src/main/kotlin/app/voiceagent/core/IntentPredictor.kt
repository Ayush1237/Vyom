package app.voiceagent.core

enum class GuessKind { CALL, MESSAGE, OPEN_APP, ALARM, TIMER, PHONE_ACTION, QUESTION, UNKNOWN }

data class IntentGuess(val kind: GuessKind, val confidence: Double, val subject: String? = null)

/**
 * Human-like listening. While the user is still speaking, speech arrives in small chunks;
 * this guesses the intent from each partial sentence so the app can get ready early
 * (look up the contact, warm up the LLM) and answer the moment the user stops.
 *
 * It never acts on a guess. Only the final [CommandRouter.route] result is executed.
 */
class IntentPredictor(private val router: CommandRouter = CommandRouter()) {

    fun predict(partial: String): IntentGuess {
        val t = CommandRouter.normalize(partial)
        if (t.isEmpty()) return IntentGuess(GuessKind.UNKNOWN, 0.0)
        val words = t.split(' ')
        val first = words.first()
        val afterFirst = words.drop(1).joinToString(" ").ifBlank { null }
        return when {
            first in CALL_VERBS -> IntentGuess(GuessKind.CALL, 0.9, afterFirst)
            t.contains(" ko call") || t.contains(" ko phone") -> IntentGuess(GuessKind.CALL, 0.85, t.substringBefore(" ko "))
            t.contains("message") || t.contains("whatsapp") || t.contains("msg") ->
                IntentGuess(GuessKind.MESSAGE, 0.75, if (t.contains(" ko ")) t.substringBefore(" ko ") else null)
            first in OPEN_VERBS -> IntentGuess(GuessKind.OPEN_APP, 0.9, afterFirst)
            t.contains("alarm") -> IntentGuess(GuessKind.ALARM, 0.9)
            t.contains("timer") -> IntentGuess(GuessKind.TIMER, 0.9)
            first in QUESTION_STARTERS -> IntentGuess(GuessKind.QUESTION, 0.7)
            router.route(t) !is Command.AskBrain -> IntentGuess(GuessKind.PHONE_ACTION, 0.6)
            else -> IntentGuess(GuessKind.UNKNOWN, 0.2)
        }
    }

    /**
     * True when the partial sentence already forms a complete command and does not end
     * mid-thought ("...bhejo ki", "...and"). Used with a short silence to reply instantly.
     */
    fun isLikelyComplete(partial: String): Boolean {
        val t = CommandRouter.normalize(partial)
        if (t.isEmpty()) return false
        if (t.split(' ').last() in DANGLING) return false
        return router.route(t) !is Command.AskBrain
    }

    private companion object {
        val CALL_VERBS = setOf("call", "phone", "dial")
        val OPEN_VERBS = setOf("open", "launch")
        val QUESTION_STARTERS = setOf(
            "what", "why", "how", "who", "when", "where", "which",
            "kya", "kyun", "kyu", "kaise", "kaun", "kab", "kahan", "kitna", "kitne",
            "क्या", "क्यों", "कैसे", "कौन",
        )
        val DANGLING = setOf("and", "to", "the", "a", "ki", "ko", "aur", "ka", "ke", "that", "saying", "for", "at", "par", "pe", "se")
    }
}
