package app.voiceagent.core

/**
 * Splits a long instruction into steps without the LLM, e.g.
 * "open WhatsApp, open Ayush chat, send him xyz.pdf, then write message that work is done and send it to Ayush"
 * -> [send xyz.pdf to Ayush, send "work is done" to Ayush on WhatsApp].
 *
 * It fills in "him"/"usko" from earlier steps and drops steps that a later step already does
 * (opening WhatsApp before sending on WhatsApp), so the task runs as fast as possible.
 */
class TaskSplitter(private val router: CommandRouter = CommandRouter()) {

    /** A multi-step [Command.Task], or null if the sentence is not a list of known steps. */
    fun split(raw: String): Command.Task? {
        val clauses = clauses(raw)
        if (clauses.size < 2) return null
        val steps = mutableListOf<Command>()
        for (clause in clauses) {
            val command = router.route(clause)
            if (command is Command.AskBrain) {
                if (!mergeSendIt(clause, steps)) return null
            } else {
                steps += command
            }
        }
        val finished = finalize(steps)
        return if (finished.size >= 2 || (finished.size == 1 && steps.size >= 2)) Command.Task(finished) else null
    }

    /** Strong separators always split; "and"/"aur" split only where both sides are real commands. */
    internal fun clauses(raw: String): List<String> {
        val strong = raw.split(STRONG).map { it.trim().replace(LEADING, "").trim() }.filter { it.isNotEmpty() }
        return strong.flatMap { splitWeak(it) }
    }

    private fun splitWeak(clause: String): List<String> {
        val whole = router.route(clause)
        // Free text ("message that I'm coming and leaving") is never split.
        if (whole is Command.SendMessage || whole is Command.TypeText) return listOf(clause)
        val match = WEAK.findAll(clause).firstOrNull { m ->
            val left = clause.substring(0, m.range.first).trim()
            val right = clause.substring(m.range.last + 1).trim()
            left.isNotEmpty() && right.isNotEmpty() &&
                router.route(left) !is Command.AskBrain && router.route(right) !is Command.AskBrain
        } ?: return listOf(clause)
        val left = clause.substring(0, match.range.first).trim()
        val right = clause.substring(match.range.last + 1).trim()
        return listOf(left) + splitWeak(right)
    }

    /** "send it to Ayush" / "aur Ayush ko bhej do" completes the message from the step before. */
    private fun mergeSendIt(clause: String, steps: MutableList<Command>): Boolean {
        val t = CommandRouter.normalize(clause)
        val m = SEND_IT_EN.matchEntire(t) ?: SEND_IT_HI.matchEntire(t) ?: return false
        val who = m.groupValues[1].trim().takeIf { it.isNotEmpty() && it !in CommandRouter.PRONOUNS }
        val last = steps.lastOrNull() ?: return false
        steps[steps.lastIndex] = when (last) {
            is Command.SendMessage -> if (who != null) last.copy(contact = who) else last
            is Command.TypeText -> Command.SendMessage(who, last.text, viaWhatsApp = true)
            is Command.SendFile -> if (who != null) last.copy(contact = who) else last
            else -> return false
        }
        return true
    }

    companion object {
        /** Fills in missing people and WhatsApp context, then drops steps a later step already covers. */
        fun finalize(steps: List<Command>): List<Command> {
            var contact: String? = null
            var whatsApp = false
            val resolved = steps.map { step ->
                when (step) {
                    is Command.OpenApp -> {
                        if (Phonetic.key(step.appName) == Phonetic.key("whatsapp")) whatsApp = true
                        step
                    }
                    is Command.OpenChat -> {
                        whatsApp = true
                        val who = step.contact ?: contact
                        contact = who
                        step.copy(contact = who)
                    }
                    is Command.SendFile -> {
                        val who = step.contact ?: contact
                        contact = who
                        step.copy(contact = who)
                    }
                    is Command.SendMessage -> {
                        val who = step.contact ?: contact
                        contact = who
                        step.copy(contact = who, viaWhatsApp = step.viaWhatsApp || whatsApp)
                    }
                    is Command.Call -> {
                        contact = step.contact
                        step
                    }
                    is Command.TypeText -> step
                    else -> step
                }
            }
            return resolved.filterIndexed { i, step ->
                val later = resolved.drop(i + 1)
                when (step) {
                    is Command.OpenApp ->
                        !(Phonetic.key(step.appName) == Phonetic.key("whatsapp") &&
                            later.firstOrNull().let { it is Command.OpenChat || it is Command.SendFile || (it is Command.SendMessage && it.viaWhatsApp) })
                    is Command.OpenChat -> {
                        val next = later.firstOrNull()
                        !((next is Command.SendFile && next.contact == step.contact) ||
                            (next is Command.SendMessage && next.viaWhatsApp && next.contact == step.contact))
                    }
                    else -> true
                }
            }
        }

        private val STRONG = Regex(
            "\\s*(?:[,;।]|\\s(?:and then|after that|then|aur phir|aur fir|uske baad|phir|fir|और फिर|उसके बाद|फिर)\\s)\\s*",
            RegexOption.IGNORE_CASE,
        )
        private val LEADING = Regex(
            "^(?:and then|then|after that|and|aur phir|aur fir|uske baad|phir|fir|aur|और फिर|उसके बाद|फिर|और)\\s+",
            RegexOption.IGNORE_CASE,
        )
        private val WEAK = Regex("\\s(?:and|aur|और)\\s", RegexOption.IGNORE_CASE)

        private val SEND_IT_EN = Regex("(?:and )?send(?: it| this| that| the message)?(?: to (.+?))?(?: on whatsapp)?")
        private val SEND_IT_HI = Regex("(?:aur )?(?:(.+?) ko )?(?:bhej do|bhejo|send karo|send kar do)")
    }
}
