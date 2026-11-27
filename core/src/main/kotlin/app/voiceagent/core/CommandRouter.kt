package app.voiceagent.core

/**
 * The fast path. Turns a sentence in English, Hinglish or simple Hindi into a [Command]
 * in well under a millisecond, so common commands never wait for the LLM.
 * Anything it does not recognise becomes [Command.AskBrain].
 */
class CommandRouter {

    fun route(raw: String): Command {
        val t = normalize(raw)
        if (t.isEmpty()) return Command.AskBrain(raw.trim())
        for (rule in rules) {
            val command = rule(t)
            if (command != null) return command
        }
        return Command.AskBrain(raw.trim())
    }

    // Order matters: more specific rules first, open-app last.
    private val rules: List<(String) -> Command?> = listOf(
        { t -> featureToggle(t) },
        { t -> torch(t) },
        { t -> systemToggle(t) },
        { t -> alarm(t) },
        { t -> timer(t) },
        { t -> global(t) },
        { t -> message(t) },
        { t -> call(t) },
        { t -> volume(t) },
        { t -> scroll(t) },
        { t -> readScreen(t) },
        { t -> battery(t) },
        { t -> timeNow(t) },
        { t -> tapNumber(t) },
        { t -> tapText(t) },
        { t -> openApp(t) },
    )

    private fun featureToggle(t: String): Command? {
        val state = switchState(t) ?: return null
        val rest = t.split(' ').filterNot { it in ON_WORDS || it in OFF_WORDS || it in FILLER }.joinToString(" ")
        val flag = FeatureFlag.fromSpoken(rest) ?: return null
        return Command.ToggleFeature(flag, state)
    }

    private fun torch(t: String): Command? {
        if (!has(t, "torch", "flashlight", "flash light", "टॉर्च")) return null
        val state = switchState(t) ?: return null
        return Command.Torch(state)
    }

    private fun systemToggle(t: String): Command? {
        val target = when {
            has(t, "wifi", "wi fi", "वाईफाई") -> SystemTarget.WIFI
            has(t, "bluetooth", "ब्लूटूथ") -> SystemTarget.BLUETOOTH
            has(t, "mobile data", "data", "internet", "डेटा") -> SystemTarget.MOBILE_DATA
            has(t, "airplane mode", "aeroplane mode", "flight mode", "airplane") -> SystemTarget.AIRPLANE_MODE
            has(t, "hotspot") -> SystemTarget.HOTSPOT
            has(t, "dnd", "do not disturb") -> SystemTarget.DO_NOT_DISTURB
            has(t, "silent", "silent mode", "साइलेंट") -> SystemTarget.SILENT
            else -> return null
        }
        val state = switchState(t) ?: return null
        return Command.SystemToggle(target, state)
    }

    private fun alarm(t: String): Command? {
        if (!has(t, "alarm", "अलार्म")) return null
        val (hour, minute) = parseClockTime(t) ?: return null
        return Command.SetAlarm(hour, minute)
    }

    /** "7:30 am", "raat 10 baje", "subah 6" -> 24-hour (hour, minute). */
    internal fun parseClockTime(t: String): Pair<Int, Int>? {
        val match = CLOCK.find(t) ?: return null
        var hour = match.groupValues[1].toInt()
        val minute = match.groupValues[2].ifEmpty { "0" }.toInt()
        val suffix = match.groupValues[3]
        if (hour > 23 || minute > 59) return null
        val pm = suffix == "pm" || has(t, "sham", "shaam", "evening", "raat", "night", "dopahar", "afternoon", "शाम", "रात")
        val am = suffix == "am" || has(t, "subah", "morning", "सुबह")
        if (pm && hour in 1..11) hour += 12
        if (am && hour == 12) hour = 0
        return hour to minute
    }

    private fun timer(t: String): Command? {
        if (!has(t, "timer", "टाइमर")) return null
        var seconds = 0
        for (m in DURATION.findAll(t)) {
            val n = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            seconds += when {
                unit.startsWith("h") || unit.startsWith("ghant") || unit.startsWith("घंट") -> n * 3600
                unit.startsWith("m") || unit.startsWith("मिनट") -> n * 60
                else -> n
            }
        }
        return if (seconds > 0) Command.SetTimer(seconds) else null
    }

    private fun global(t: String): Command? {
        val action = when {
            GO_BACK.matches(t) -> GlobalAction.BACK
            GO_HOME.matches(t) -> GlobalAction.HOME
            RECENTS.matches(t) -> GlobalAction.RECENTS
            has(t, "notifications", "notification") && !has(t, "read", "padho", "sunao") -> GlobalAction.NOTIFICATIONS
            has(t, "quick settings") -> GlobalAction.QUICK_SETTINGS
            LOCK.matches(t) -> GlobalAction.LOCK_SCREEN
            has(t, "screenshot", "screen shot", "स्क्रीनशॉट") -> GlobalAction.SCREENSHOT
            else -> return null
        }
        return Command.Global(action)
    }

    private fun message(t: String): Command? {
        val whatsapp = has(t, "whatsapp", "व्हाट्सएप")
        MSG_EN.matchEntire(t)?.let { return Command.SendMessage(it.groupValues[2].trim(), it.groupValues[3].trim(), whatsapp) }
        MSG_HI.matchEntire(t)?.let { return Command.SendMessage(it.groupValues[1].trim(), it.groupValues[3].trim(), whatsapp) }
        return null
    }

    private fun call(t: String): Command? {
        CALL_EN.matchEntire(t)?.let { return Command.Call(it.groupValues[2].removePrefix("to ").trim()) }
        CALL_HI.matchEntire(t)?.let { return Command.Call(it.groupValues[1].trim()) }
        return null
    }

    private fun volume(t: String): Command? {
        if (has(t, "mute", "awaaz band", "awaz band", "volume off", "आवाज़ बंद")) return Command.Volume(VolumeChange.MUTE)
        if (!has(t, "volume", "awaaz", "awaz", "sound", "आवाज़", "वॉल्यूम")) return null
        return when {
            has(t, "up", "badhao", "badha do", "increase", "tez", "zyada", "louder", "बढ़ाओ") -> Command.Volume(VolumeChange.UP)
            has(t, "down", "kam", "ghatao", "decrease", "dheere", "low", "lower", "कम") -> Command.Volume(VolumeChange.DOWN)
            else -> null
        }
    }

    private fun scroll(t: String): Command? {
        val up = has(t, "up", "upar", "ऊपर")
        val down = has(t, "down", "niche", "neeche", "नीचे")
        val isScroll = has(t, "scroll", "स्क्रॉल") || ((up || down) && has(t, "jao", "karo", "chalo", "जाओ"))
        if (!isScroll) return null
        return Command.Scroll(if (up && !down) ScrollDirection.UP else ScrollDirection.DOWN)
    }

    private fun readScreen(t: String): Command? =
        if (has(
                t, "read screen", "read the screen", "screen padho", "screen par kya hai", "screen pe kya hai",
                "whats on the screen", "what is on the screen", "whats on screen", "kya likha hai", "स्क्रीन पढ़ो",
            )
        ) Command.ReadScreen else null

    private fun battery(t: String): Command? =
        if (has(t, "battery", "बैटरी") && !has(t, "saver")) Command.BatteryStatus else null

    private fun timeNow(t: String): Command? =
        if (t == "time" || has(
                t, "whats the time", "what is the time", "what time is it", "time kya hai", "kya time hai",
                "kya time hua", "time kya hua", "kitne baje hai", "kitne baje hain", "time batao", "कितने बजे हैं", "समय क्या है",
            )
        ) Command.TimeNow else null

    private fun tapNumber(t: String): Command? {
        val m = TAP_NUMBER_EN.matchEntire(t) ?: TAP_NUMBER_HI.matchEntire(t) ?: return null
        return Command.TapNumber(m.groupValues[1].toInt())
    }

    private fun tapText(t: String): Command? {
        for (pattern in TAP_TEXT) {
            pattern.matchEntire(t)?.let { return Command.TapText(it.groupValues[1].trim()) }
        }
        return null
    }

    private fun openApp(t: String): Command? {
        OPEN_EN.matchEntire(t)?.let { return Command.OpenApp(it.groupValues[1].trim()) }
        OPEN_HI.matchEntire(t)?.let { return Command.OpenApp(it.groupValues[1].trim()) }
        return null
    }

    private fun switchState(t: String): Boolean? {
        val words = t.split(' ')
        val on = words.any { it in ON_WORDS }
        val off = words.any { it in OFF_WORDS }
        return when {
            on && !off -> true
            off && !on -> false
            else -> null
        }
    }

    /** True if [t] contains any of [options] as whole words or phrases. */
    private fun has(t: String, vararg options: String): Boolean {
        val padded = " $t "
        return options.any { padded.contains(" $it ") }
    }

    companion object {
        /** Lowercase, drop punctuation and polite filler, keep Devanagari letters and vowel signs. */
        fun normalize(raw: String): String = raw.lowercase()
            .replace("a.m.", "am").replace("p.m.", "pm").replace("a.m", "am").replace("p.m", "pm")
            .replace("'", "").replace("’", "")
            .replace(NON_WORD, " ")
            .split(' ')
            .filter { it.isNotBlank() && it !in POLITE }
            .joinToString(" ")

        private val NON_WORD = Regex("[^\\p{L}\\p{M}\\p{N}: ]")
        private val POLITE = setOf("please", "plz", "pls", "zara", "jara", "kripya", "कृपया")

        private val ON_WORDS = setOf("on", "chalu", "chaalu", "enable", "start", "jalao", "jala", "चालू", "ऑन")
        private val OFF_WORDS = setOf("off", "band", "bandh", "disable", "bujhao", "bujha", "बंद", "ऑफ")
        private val FILLER = setOf("turn", "switch", "karo", "kar", "do", "kardo", "the", "ko", "करो", "कर", "दो")

        private val CLOCK = Regex("(\\d{1,2})(?:[: ](\\d{2}))?\\s*(am|pm|baje|बजे)?")
        private val DURATION = Regex(
            "(\\d+)\\s*(hours?|hrs?|ghante|ghanta|घंटे|घंटा|minutes?|mins?|मिनट|seconds?|secs?|सेकंड)",
        )

        private val GO_BACK = Regex("(go )?back|(piche|peeche|wapas|वापस|पीछे)( jao| chalo| जाओ)?")
        private val GO_HOME = Regex("(go )?(to )?home( screen)?|home (par |pe )?(jao|chalo)")
        private val RECENTS = Regex("(show )?(recent apps|recents|recent)")
        private val LOCK = Regex(
            "lock( the)?( phone| screen)?|(phone|screen) lock( karo| kar do)?|lock (karo|kar do)|(फोन )?लॉक( करो)?",
        )

        private val MSG_EN = Regex(
            "(?:send )?(?:a )?(?:whatsapp )?(message|msg|text|sms) (?:on whatsapp )?(?:to )?(.+?) (?:saying|that) (.+)",
        )
        private val MSG_HI = Regex(
            "(.+?) ko (?:whatsapp (?:pe |par )?)?(message|msg|sms|text|whatsapp) (?:bhejo|bhej do|karo|kar do)(?: ki)? (.+)",
        )

        private val CALL_EN = Regex("(call|phone|dial|ring) (.+?)(?: now| abhi)?")
        private val CALL_HI = Regex("(.+?) ko (?:call|phone|फोन|कॉल) (?:karo|kar do|lagao|laga do|करो|लगाओ)(?: abhi)?")

        private val TAP_NUMBER_EN = Regex("(?:tap|click|press|select)(?: on)?(?: number)? (\\d{1,3})")
        private val TAP_NUMBER_HI = Regex("(?:number )?(\\d{1,3}) (?:dabao|pe tap karo|par tap karo|tap karo|click karo|दबाओ)")

        private val TAP_TEXT = listOf(
            Regex("(?:tap|click|press|select)(?: on)? (.+)"),
            Regex("(.+?) (?:pe|par) (?:tap|click) (?:karo|kar do)"),
            Regex("(.+?) (?:dabao|दबाओ)"),
        )

        private val OPEN_EN = Regex("(?:open|launch|start)(?: the)?(?: app)? (.+?)(?: app)?")
        private val OPEN_HI = Regex("(.+?)(?: app)? (?:kholo|khol do|open karo|open kar do|chalao|chala do|start karo|खोलो)")
    }
}
