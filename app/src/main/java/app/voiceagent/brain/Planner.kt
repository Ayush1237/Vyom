package app.voiceagent.brain

import app.voiceagent.core.Command
import app.voiceagent.core.ScrollDirection
import app.voiceagent.core.TaskSplitter
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns an instruction the fast rules can't split into a list of steps, using the offline brain.
 * The model answers with a small JSON list; anything it gets wrong is simply skipped.
 */
class Planner(private val brain: Brain) {

    /** The steps, or null if the brain thinks this is a question rather than a task. */
    suspend fun plan(instruction: String): List<Command>? {
        val reply = brain.complete(PROMPT, instruction) ?: return null
        val steps = parse(reply)
        return TaskSplitter.finalize(steps).ifEmpty { null }
    }

    companion object {
        fun parse(reply: String): List<Command> {
            val start = reply.indexOf('[')
            val end = reply.lastIndexOf(']')
            if (start < 0 || end <= start) return emptyList()
            val array = try {
                JSONArray(reply.substring(start, end + 1))
            } catch (e: Exception) {
                return emptyList()
            }
            return (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(::toCommand) }
        }

        private fun toCommand(o: JSONObject): Command? {
            fun s(key: String) = o.optString(key).trim().takeIf { it.isNotEmpty() && it != "null" }
            return when (o.optString("do")) {
                "open_app" -> s("app")?.let { Command.OpenApp(it.lowercase()) }
                "open_chat" -> Command.OpenChat(s("contact")?.lowercase())
                "send_file" -> s("file")?.let { Command.SendFile(s("contact")?.lowercase(), it) }
                "send_message" -> s("text")?.let {
                    Command.SendMessage(s("contact")?.lowercase(), it, viaWhatsApp = s("app") != "sms")
                }
                "call" -> s("contact")?.let { Command.Call(it.lowercase()) }
                "set_alarm" -> if (o.has("hour")) Command.SetAlarm(o.optInt("hour").coerceIn(0, 23), o.optInt("minute").coerceIn(0, 59)) else null
                "set_timer" -> o.optInt("seconds").takeIf { it > 0 }?.let { Command.SetTimer(it) }
                "torch" -> Command.Torch(o.optBoolean("on", true))
                "tap" -> s("text")?.let { Command.TapText(it) }
                "type" -> s("text")?.let { Command.TypeText(it) }
                "scroll" -> Command.Scroll(if (s("direction") == "up") ScrollDirection.UP else ScrollDirection.DOWN)
                "back" -> Command.Global(app.voiceagent.core.GlobalAction.BACK)
                "home" -> Command.Global(app.voiceagent.core.GlobalAction.HOME)
                "read_screen" -> Command.ReadScreen
                else -> null
            }
        }

        private val PROMPT = """
            You turn a spoken phone instruction into a JSON list of steps. Reply with JSON only, nothing else.
            Allowed steps:
            {"do":"open_app","app":"NAME"}
            {"do":"open_chat","contact":"NAME"}   (WhatsApp chat)
            {"do":"send_file","contact":"NAME","file":"FILE NAME WITH EXTENSION"}   (on WhatsApp)
            {"do":"send_message","contact":"NAME","text":"EXACT MESSAGE","app":"whatsapp" or "sms"}
            {"do":"call","contact":"NAME"}
            {"do":"set_alarm","hour":0-23,"minute":0-59}
            {"do":"set_timer","seconds":NUMBER}
            {"do":"torch","on":true or false}
            {"do":"tap","text":"BUTTON TEXT"}
            {"do":"type","text":"TEXT"}
            {"do":"scroll","direction":"up" or "down"}
            {"do":"back"}  {"do":"home"}  {"do":"read_screen"}
            Rules: keep the message text exactly as the user said it, in the user's language and script.
            Use names exactly as said. If it is a question or chat, not a phone action, reply [].
            Example: "WhatsApp kholo, Ayush ko report.pdf bhejo aur likho ki kaam ho gaya"
            [{"do":"send_file","contact":"Ayush","file":"report.pdf"},{"do":"send_message","contact":"Ayush","text":"kaam ho gaya","app":"whatsapp"}]
        """.trimIndent()
    }
}
