package app.voiceagent.core

/**
 * The fast path. Turns a sentence in English, Hinglish or Hindi into a [Command] in well under
 * a millisecond, so common commands never wait for the LLM.
 * Anything it does not recognise becomes [Command.AskBrain].
 */
class CommandRouter {

    fun route(raw: String): Command {
        val n = analyze(raw)
        if (n.text.isEmpty()) return Command.AskBrain(raw.trim())
        for (rule in rules) {
            val command = rule(n)
            if (command != null) return command
        }
        return Command.AskBrain(raw.trim())
    }

    // Order matters: specific rules first, open-app last.
    private val rules: List<(Normalized) -> Command?> = listOf(
        ::sos,
        ::resumeControl,
        ::memory,
        ::curtain,
        ::camera,
        ::quietMode,
        ::readNotifications,
        ::showNumbers,
        { n -> featureToggle(n.text) },
        ::sendFile,
        ::openChat,
        ::message,
        ::typeText,
        { n -> torch(n.text) },
        { n -> systemToggle(n.text) },
        { n -> alarm(n.text) },
        { n -> timer(n.text) },
        { n -> global(n.text) },
        { n -> call(n.text) },
        { n -> volume(n.text) },
        { n -> scroll(n.text) },
        { n -> readScreen(n.text) },
        { n -> battery(n.text) },
        { n -> timeNow(n.text) },
        { n -> tapNumber(n.text) },
        { n -> tapText(n.text) },
        { n -> openApp(n.text) },
    )

    // SOS, camera and curtain phrases only count when they are (nearly) the whole sentence,
    // so "send Ayush a message I am safe" stays a message and "meri homework me madad karo" a question.
    private fun sos(n: Normalized): Command? {
        val t = n.text
        if (hasShort(t, *SOS_STOP)) return Command.Sos(false)
        if (t in SOS_EXACT || hasShort(t, *SOS_START)) return Command.Sos(true)
        return null
    }

    private fun memory(n: Normalized): Command? {
        val t = n.text
        REMEMBER.matchEntire(t)?.let { return Command.Remember(n.original(it.groups[1]!!.range)) }
        REMEMBER_HI.matchEntire(t)?.let { return Command.Remember(n.original(it.groups[1]!!.range)) }
        if (has(t, *RECALL)) return Command.Recall
        if (has(t, "forget everything", "sab bhool jao", "sab kuch bhool jao")) return Command.Forget(null)
        FORGET.matchEntire(t)?.let { return Command.Forget(n.original(it.groups[1]!!.range)) }
        FORGET_HI.matchEntire(t)?.let { return Command.Forget(n.original(it.groups[1]!!.range)) }
        return null
    }

    private fun resumeControl(n: Normalized): Command? =
        if (hasShort(n.text, *RESUME_CONTROL)) Command.ResumeControl else null

    private fun curtain(n: Normalized): Command? = when {
        hasShort(n.text, "parda hatao", "curtain off", "screen curtain off", "screen dikhao", "screen wapas lao") -> Command.ScreenCurtain(false)
        hasShort(n.text, "parda lagao", "curtain on", "screen curtain on", "screen chhupao", "screen kala karo", "screen black karo") ->
            Command.ScreenCurtain(true)
        else -> null
    }

    private fun camera(n: Normalized): Command? = when {
        hasShort(
            n.text, "camera se padho", "camera se padh", "read with camera", "read this", "ye padho", "yeh padho", "isko padho",
            "ise padho", "read the text", "kya likha hai isme", "is pe kya likha hai", "is par kya likha hai",
        ) -> Command.CameraRead
        hasShort(
            n.text, "describe surroundings", "whats around me", "what is around me", "whats in front of me", "what is in front of me",
            "aas paas kya hai", "aaspaas kya hai", "saamne kya hai", "samne kya hai", "mere saamne kya hai", "mere samne kya hai",
            "describe this", "ye kya hai", "yeh kya hai", "dekho kya hai",
        ) -> Command.DescribeScene
        else -> null
    }

    private fun quietMode(n: Normalized): Command? = when {
        has(n.text, *QUIET_ON) -> Command.ToggleFeature(FeatureFlag.NARRATE_STEPS, false)
        has(n.text, *QUIET_OFF) -> Command.ToggleFeature(FeatureFlag.NARRATE_STEPS, true)
        else -> null
    }

    private fun readNotifications(n: Normalized): Command? =
        if (has(
                n.text, "read notifications", "read my notifications", "read the notifications", "notifications padho",
                "notification padho", "notifications sunao", "notification sunao", "what did i miss", "kya naya aaya",
                "kya naya hai", "naye notifications",
            )
        ) Command.ReadNotifications else null

    private fun showNumbers(n: Normalized): Command? = when {
        has(n.text, "hide numbers", "numbers hatao", "number hatao", "numbers band karo", "remove numbers") ->
            Command.ShowNumbers(false)
        has(n.text, "show numbers", "show number", "numbers dikhao", "number dikhao", "numbering dikhao") ->
            Command.ShowNumbers(true)
        else -> null
    }

    private fun featureToggle(t: String): Command? {
        val state = switchState(t) ?: return null
        val rest = t.split(' ').filterNot { it in ON_WORDS || it in OFF_WORDS || it in FILLER }.joinToString(" ")
        val flag = FeatureFlag.fromSpoken(rest) ?: return null
        return Command.ToggleFeature(flag, state)
    }

    private fun sendFile(n: Normalized): Command? {
        val t = n.text
        if (!has(t, "send", "bhejo", "bhej")) return null
        fun file(m: MatchResult, group: Int) = n.original(m.groups[group]!!.range)
        fun contact(m: MatchResult, group: Int): String? = m.groups[group]?.value?.trim()?.takeUnless { it in PRONOUNS }
        FILE_TO.matchEntire(t)?.let { return Command.SendFile(contact(it, 2), file(it, 1)) }
        FILE_PRONOUN.matchEntire(t)?.let { return Command.SendFile(null, file(it, 1)) }
        FILE_NAMED.matchEntire(t)?.let { return Command.SendFile(contact(it, 1), file(it, 2)) }
        FILE_ONLY.matchEntire(t)?.let { return Command.SendFile(null, file(it, 1)) }
        FILE_HI.matchEntire(t)?.let { m ->
            val name = m.groupValues[2]
            if (looksLikeFile(name) || "file" in t.split(' ')) return Command.SendFile(contact(m, 1), file(m, 2))
        }
        FILE_HI_PRONOUN.matchEntire(t)?.let { m ->
            if (looksLikeFile(m.groupValues[1]) || "file" in t.split(' ')) return Command.SendFile(null, file(m, 1))
        }
        FILE_GENERIC_TO.matchEntire(t)?.let { m ->
            if (looksLikeFile(m.groupValues[1])) return Command.SendFile(contact(m, 2), file(m, 1))
        }
        return null
    }

    private fun looksLikeFile(words: String): Boolean = words.trim().split(' ').last() in FILE_EXTENSIONS

    private fun openChat(n: Normalized): Command? {
        val t = n.text
        if (!has(t, "chat", "chats")) return null
        for (pattern in CHAT_PATTERNS) {
            pattern.matchEntire(t)?.let { m ->
                val who = m.groupValues[1].trim()
                return Command.OpenChat(who.takeUnless { it in PRONOUNS })
            }
        }
        return null
    }

    private fun message(n: Normalized): Command? {
        val t = n.text
        val whatsapp = has(t, "whatsapp")
        fun text(m: MatchResult, group: Int) = n.original(m.groups[group]!!.range)
        fun contact(m: MatchResult, group: Int): String? = m.groups[group]?.value?.trim()?.takeUnless { it in PRONOUNS }
        MSG_EN.matchEntire(t)?.let { return Command.SendMessage(contact(it, 2), text(it, 3), whatsapp) }
        MSG_EN_TEXT_TO.matchEntire(t)?.let { return Command.SendMessage(contact(it, 2), text(it, 1), whatsapp) }
        MSG_EN_TEXT_ONLY.matchEntire(t)?.let { return Command.SendMessage(null, text(it, 1), whatsapp) }
        MSG_HI.matchEntire(t)?.let { return Command.SendMessage(contact(it, 1), text(it, 3), whatsapp) }
        MSG_HI_PRONOUN.matchEntire(t)?.let { return Command.SendMessage(null, text(it, 2), whatsapp) }
        MSG_HI_TEXT_AUR.matchEntire(t)?.let { return Command.SendMessage(contact(it, 2), text(it, 1), whatsapp) }
        MSG_HI_TEXT_ONLY.matchEntire(t)?.let { return Command.SendMessage(null, text(it, 1), whatsapp) }
        return null
    }

    private fun typeText(n: Normalized): Command? {
        TYPE_EN.matchEntire(n.text)?.let { return Command.TypeText(n.original(it.groups[1]!!.range)) }
        TYPE_HI.matchEntire(n.text)?.let { return Command.TypeText(n.original(it.groups[1]!!.range)) }
        TYPE_HI_END.matchEntire(n.text)?.let { return Command.TypeText(n.original(it.groups[1]!!.range)) }
        return null
    }

    private fun torch(t: String): Command? {
        if (!has(t, "torch", "flashlight", "flash light")) return null
        val state = switchState(t) ?: return null
        return Command.Torch(state)
    }

    private fun systemToggle(t: String): Command? {
        val target = when {
            has(t, "wifi", "wi fi") -> SystemTarget.WIFI
            has(t, "bluetooth") -> SystemTarget.BLUETOOTH
            has(t, "mobile data", "data", "internet") -> SystemTarget.MOBILE_DATA
            has(t, "airplane mode", "aeroplane mode", "flight mode", "airplane") -> SystemTarget.AIRPLANE_MODE
            has(t, "hotspot") -> SystemTarget.HOTSPOT
            has(t, "dnd", "do not disturb") -> SystemTarget.DO_NOT_DISTURB
            has(t, "silent", "silent mode") -> SystemTarget.SILENT
            else -> return null
        }
        val state = switchState(t) ?: return null
        return Command.SystemToggle(target, state)
    }

    private fun alarm(t: String): Command? {
        if (!has(t, "alarm")) return null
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
        val pm = suffix == "pm" || has(t, "sham", "shaam", "evening", "raat", "rat", "night", "dopahar", "afternoon")
        val am = suffix == "am" || has(t, "subah", "morning")
        if (pm && hour in 1..11) hour += 12
        if (am && hour == 12) hour = 0
        return hour to minute
    }

    private fun timer(t: String): Command? {
        if (!has(t, "timer")) return null
        var seconds = 0
        for (m in DURATION.findAll(t)) {
            val n = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            seconds += when {
                unit.startsWith("h") || unit.startsWith("ghant") -> n * 3600
                unit.startsWith("m") -> n * 60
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
            has(t, "screenshot", "screen shot") -> GlobalAction.SCREENSHOT
            else -> return null
        }
        return Command.Global(action)
    }

    private fun call(t: String): Command? {
        CALL_EN.matchEntire(t)?.let { return Command.Call(it.groupValues[2].removePrefix("to ").trim()) }
        CALL_HI.matchEntire(t)?.let { return Command.Call(it.groupValues[1].trim()) }
        return null
    }

    private fun volume(t: String): Command? {
        if (has(t, "mute", "awaaz band", "awaz band", "volume off")) return Command.Volume(VolumeChange.MUTE)
        if (!has(t, "volume", "awaaz", "awaz", "sound")) return null
        return when {
            has(t, "up", "badhao", "badha do", "increase", "tez", "zyada", "louder") -> Command.Volume(VolumeChange.UP)
            has(t, "down", "kam", "ghatao", "decrease", "dheere", "low", "lower") -> Command.Volume(VolumeChange.DOWN)
            else -> null
        }
    }

    private fun scroll(t: String): Command? {
        val up = has(t, "up", "upar")
        val down = has(t, "down", "niche", "neeche")
        val isScroll = has(t, "scroll") || ((up || down) && has(t, "jao", "karo", "chalo"))
        if (!isScroll) return null
        return Command.Scroll(if (up && !down) ScrollDirection.UP else ScrollDirection.DOWN)
    }

    private fun readScreen(t: String): Command? =
        if (has(
                t, "read screen", "read the screen", "screen padho", "screen par kya hai", "screen pe kya hai",
                "whats on the screen", "what is on the screen", "whats on screen", "kya likha hai",
            )
        ) Command.ReadScreen else null

    private fun battery(t: String): Command? =
        if (has(t, "battery") && !has(t, "saver")) Command.BatteryStatus else null

    private fun timeNow(t: String): Command? =
        if (t == "time" || has(
                t, "whats the time", "what is the time", "what time is it", "time kya hai", "kya time hai",
                "kya time hua", "time kya hua", "kitne baje hai", "kitne baje hain", "time batao",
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

    /** Like [has], but the sentence may have at most two words more than the phrase. */
    private fun hasShort(t: String, vararg options: String): Boolean {
        val words = t.count { it == ' ' } + 1
        val padded = " $t "
        return options.any { padded.contains(" $it ") && words <= it.count { c -> c == ' ' } + 3 }
    }

    /** True if [t] contains any of [options] as whole words or phrases. */
    private fun has(t: String, vararg options: String): Boolean {
        val padded = " $t "
        return options.any { padded.contains(" $it ") }
    }

    /**
     * A sentence in normalized form, remembering which original word each normalized word came
     * from, so message text and file names keep their real spelling ("xyz.pdf", "काम हो गया").
     */
    class Normalized(val text: String, private val source: List<Int>, private val rawTokens: List<String>) {
        /** The original words behind the character [range] of [text]. */
        fun original(range: IntRange): String {
            if (source.isEmpty()) return text.substring(range).trim()
            val startWord = text.substring(0, range.first).count { it == ' ' }
            val endWord = text.substring(0, range.last + 1).count { it == ' ' }
            val from = source.getOrElse(startWord) { 0 }
            val to = source.getOrElse(endWord) { rawTokens.lastIndex }
            return rawTokens.subList(from, to + 1).joinToString(" ").trim().trimEnd(',', ';')
        }
    }

    companion object {
        /** Lowercase Hinglish with no punctuation or polite filler (see [analyze]). */
        fun normalize(raw: String): String = analyze(raw).text

        /**
         * Hindi in Devanagari is first written in Latin letters ("टॉर्च चालू करो" -> "torch chalu karo"),
         * loanwords are fixed ("yutyub" -> "youtube") and number words before units become digits
         * ("sat baje" -> "7 baje").
         */
        fun analyze(raw: String): Normalized {
            val fromHindi = Transliterator.hasDevanagari(raw)
            val rawTokens = raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val words = mutableListOf<String>()
            val source = mutableListOf<Int>()
            rawTokens.forEachIndexed { index, token ->
                Transliterator.toLatin(token).lowercase()
                    .replace("a.m.", "am").replace("p.m.", "pm").replace("a.m", "am").replace("p.m", "pm")
                    .replace("'", "").replace("’", "")
                    .replace(NON_WORD, " ")
                    .split(' ')
                    .filter { it.isNotBlank() && it !in POLITE }
                    .forEach { w ->
                        words += (if (fromHindi) HINDI_LOANWORDS[w] else null) ?: w
                        source += index
                    }
            }
            val withNumbers = numbersToDigits(words)
            return Normalized(withNumbers.joinToString(" "), source, rawTokens)
        }

        private fun numbersToDigits(words: List<String>): List<String> = words.mapIndexed { i, w ->
            val n = NUMBER_WORDS[w]
            val next = words.getOrNull(i + 1)
            val prev = words.getOrNull(i - 1)
            if (n != null && (next in UNIT_WORDS || prev in NUMBER_PREFIXES || next in NUMBER_SUFFIXES)) n.toString() else w
        }

        /** Hindi spellings of English words, as written by the Hindi speech recognizer. */
        private val HINDI_LOANWORDS = mapOf(
            "kol" to "call", "fon" to "phone", "maisej" to "message", "mesej" to "message", "maisaj" to "message",
            "vhatsaep" to "whatsapp", "vhatsep" to "whatsapp", "vatsaep" to "whatsapp", "vatsep" to "whatsapp",
            "vatsap" to "whatsapp", "yutyub" to "youtube", "yutub" to "youtube", "taimar" to "timer",
            "minat" to "minute", "minit" to "minute", "sekand" to "second", "alaram" to "alarm",
            "flaishlait" to "flashlight", "flashlait" to "flashlight", "tarch" to "torch",
            "volyum" to "volume", "valyum" to "volume", "saund" to "sound", "avaz" to "awaz", "avaj" to "awaz",
            "baitri" to "battery", "baitari" to "battery", "skrin" to "screen", "skrinshot" to "screenshot",
            "skrol" to "scroll", "hom" to "home", "baik" to "back", "lok" to "lock", "vapas" to "wapas",
            "pichhe" to "piche", "of" to "off", "vaifai" to "wifi", "blututh" to "bluetooth", "deta" to "data",
            "intarnet" to "internet", "flait" to "flight", "mod" to "mode", "eyaraplen" to "airplane",
            "eraplen" to "airplane", "sailent" to "silent", "sailant" to "silent", "seting" to "settings",
            "setings" to "settings", "taip" to "tap", "klik" to "click", "nambar" to "number", "opan" to "open",
            "du" to "do", "distarb" to "disturb", "mobail" to "mobile", "notifikeshan" to "notifications",
            "notifikeshans" to "notifications", "taim" to "time", "samay" to "time", "mud" to "mood",
            "kaimara" to "camera", "rid" to "read", "eses" to "sos", "imarjensi" to "emergency",
            "helap" to "help", "sef" to "safe", "seif" to "safe", "karten" to "curtain", "skrinshat" to "screenshot", "chait" to "chat", "chaet" to "chat",
            "fail" to "file", "pidief" to "pdf", "pidiaef" to "pdf", "nambars" to "numbers",
        )

        private val NUMBER_WORDS = mapOf(
            "ek" to 1, "do" to 2, "teen" to 3, "tin" to 3, "char" to 4, "chaar" to 4, "panch" to 5, "paanch" to 5,
            "chhah" to 6, "chhe" to 6, "chah" to 6, "che" to 6, "sat" to 7, "saat" to 7, "ath" to 8, "aath" to 8,
            "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12, "terah" to 13, "chaudah" to 14,
            "pandrah" to 15, "solah" to 16, "bis" to 20, "bees" to 20, "pachis" to 25, "tis" to 30, "tees" to 30,
            "chalis" to 40, "paintalis" to 45, "pachas" to 50,
            "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7,
            "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "fifteen" to 15,
            "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60,
        )
        private val UNIT_WORDS = setOf(
            "minute", "minutes", "min", "mins", "ghante", "ghanta", "hour", "hours", "hr", "hrs",
            "second", "seconds", "sec", "secs", "baje", "am", "pm", "oclock",
        )
        private val NUMBER_PREFIXES = setOf("number", "tap", "click", "press", "select")
        private val NUMBER_SUFFIXES = setOf("dabao")

        private val NON_WORD = Regex("[^\\p{L}\\p{M}\\p{N}: ]")
        private val POLITE = setOf("please", "plz", "pls", "zara", "jara", "kripya")

        private val ON_WORDS = setOf("on", "chalu", "chaalu", "enable", "start", "jalao", "jala")
        private val OFF_WORDS = setOf("off", "band", "bandh", "disable", "bujhao", "bujha")
        private val FILLER = setOf("turn", "switch", "karo", "kar", "do", "kardo", "the", "ko")

        val PRONOUNS = setOf(
            "him", "her", "them", "it", "usko", "use", "unko", "unhe", "isko", "ise", "inko", "uske", "unke",
        )

        val FILE_EXTENSIONS = setOf(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "zip", "rar", "apk",
            "jpg", "jpeg", "png", "webp", "gif", "heic", "mp4", "mkv", "mov", "mp3", "m4a", "wav", "aac", "opus",
        )

        private val RESUME_CONTROL = arrayOf(
            "control chalu karo", "control on karo", "control wapas chalu karo", "control vapas chalu karo",
            "phone control on", "phone control chalu karo", "resume control", "turn phone control on",
            "turn on phone control", "control back on", "wapas chalu ho jao", "vapas chalu ho jao",
        )

        private val SOS_EXACT = setOf("sos", "bachao", "emergency")
        private val SOS_START = arrayOf(
            "help vyom", "vyom help", "help me vyom", "sos vyom", "bachao vyom", "vyom bachao", "bachao bachao",
            "madad karo", "meri madad karo", "emergency hai", "its an emergency", "call for help", "send sos",
        )
        private val SOS_STOP = arrayOf(
            "i am safe", "im safe", "i am safe now", "main safe hoon", "main safe hun", "mai safe hu", "main safe hu",
            "sos band karo", "sos cancel", "cancel sos", "stop sos", "sos off",
        )

        private val REMEMBER = Regex("(?:please )?remember (?:that )?(.+)")
        private val REMEMBER_HI = Regex("(?:yaad rakho|yaad rakhna|yad rakho|yad rakhna)(?: ki)? (.+)")
        private val RECALL = arrayOf(
            "what do you remember", "what you remember", "kya yaad hai", "kya kya yaad hai", "tumhe kya yaad hai",
            "tumko kya yaad hai", "mere bare me kya yaad hai", "mere baare mein kya yaad hai", "kya yad hai",
        )
        private val FORGET = Regex("forget (?:that |about )?(.+)")
        private val FORGET_HI = Regex("(.+?) (?:wali baat )?(?:bhool jao|bhul jao|bhool jana|bhul jana)")

        private val QUIET_ON = arrayOf(
            "bina bole", "bina bolke", "bina bole kam karo", "chup chap", "chupchap", "work silently", "work quietly",
            "dont speak", "do not speak", "stop talking", "mat bolo", "bolna band", "quiet mode", "silently",
        )
        private val QUIET_OFF = arrayOf(
            "bol ke batao", "bolke batao", "bol kar batao", "bolkar batao", "batate raho", "speak again",
            "talk to me", "bolna chalu", "speak while working", "narrate",
        )

        private val CLOCK = Regex("(\\d{1,2})(?:[: ](\\d{2}))?\\s*(am|pm|baje)?")
        private val DURATION = Regex(
            "(\\d+)\\s*(hours?|hrs?|ghante|ghanta|minutes?|mins?|seconds?|secs?)",
        )

        private val GO_BACK = Regex("(go )?back( jao| karo)?|(piche|peeche|wapas)( jao| chalo)?")
        private val GO_HOME = Regex("(go )?(to )?home( screen)?|home (par |pe )?(jao|chalo)")
        private val RECENTS = Regex("(show )?(recent apps|recents|recent)")
        private val LOCK = Regex("lock( the)?( phone| screen)?|(phone|screen) lock( karo| kar do)?|lock (karo|kar do)")

        // Files: "send xyz pdf to ayush", "send him a file named xyz pdf", "ayush ko xyz pdf bhejo"
        private val FILE_TO = Regex("send (?:a |the )?file (?:named |called )?(.+?) to (.+)")
        private val FILE_PRONOUN = Regex("send (?:him|her|them) (?:a |the )?file (?:named |called )?(.+)")
        private val FILE_NAMED = Regex("send (.+?) (?:a |the )?file (?:named|called) (.+)")
        private val FILE_ONLY = Regex("send (?:a |the )?file (?:named |called )?(.+)")
        private val FILE_HI = Regex("(.+?) ko (?:file )?(.+?) (?:file )?(?:bhejo|bhej do|send karo|send kar do)")
        private val FILE_HI_PRONOUN = Regex("(?:usko|use|unko|unhe|isko|ise) (?:file )?(.+?) (?:file )?(?:bhejo|bhej do|send karo|send kar do)")
        private val FILE_GENERIC_TO = Regex("send (.+?) to (.+)")

        // Chats: "open ayush chat", "open chat with ayush", "ayush ki chat kholo"
        private val CHAT_PATTERNS = listOf(
            Regex("open (?:the )?(?:whatsapp )?chat (?:with|of|for) (.+?)(?: on whatsapp)?"),
            Regex("(?:open|go to) (.+?) (?:whatsapp )?chats?(?: on whatsapp)?"),
            Regex("(.+?) (?:ki|ka|ke|se) (?:whatsapp )?chat (?:kholo|khol do|open karo|open kar do|kholiye|pe jao|par jao)"),
            Regex("(.+?) (?:ki|ka|ke) chat"),
        )

        // Messages
        private val MSG_EN = Regex(
            "(?:send )?(?:a )?(?:whatsapp )?(message|msg|text|sms) (?:on whatsapp )?(?:to )?(.+?) (?:saying|that) (.+)",
        )
        private val MSG_EN_TEXT_TO = Regex(
            "(?:write|send|type)(?: a| the)?(?: whatsapp)? (?:message|msg|text)(?: on whatsapp)? (?:saying |that )?(.+?) (?:and send(?: it)? )?to ((?:(?!\\bto\\b).)+?)(?: on whatsapp)?",
        )
        private val MSG_EN_TEXT_ONLY = Regex(
            "(?:write|send|type)(?: a| the)?(?: whatsapp)? (?:message|msg|text) (?:saying |that )?(.+?)(?: and send(?: it)?)?",
        )
        private val MSG_HI = Regex(
            "(.+?) ko (?:whatsapp (?:pe |par )?)?(message|msg|sms|text|whatsapp) (?:bhejo|bhej do|karo|kar do|likho)(?: ki)? (.+)",
        )
        private val MSG_HI_PRONOUN = Regex(
            "(?:usko|use|unko|unhe|isko|ise) (message|msg|sms|whatsapp) (?:bhejo|bhej do|karo|kar do|likho)(?: ki)? (.+)",
        )
        private val MSG_HI_TEXT_AUR = Regex(
            "(?:message|msg) (?:likho|bhejo|type karo)(?: ki)? (.+) aur (.+?) ko (?:bhej do|bhejo|send karo|send kar do)",
        )
        private val MSG_HI_TEXT_ONLY = Regex(
            "(?:message|msg) (?:likho|type karo)(?: ki)? (.+?)(?: aur (?:bhej do|bhejo|send karo|send kar do))?",
        )

        private val TYPE_EN = Regex("(?:type|write) (.+)")
        private val TYPE_HI = Regex("(?:likho|type karo) (.+)")
        private val TYPE_HI_END = Regex("(.+) (?:likho|type karo|type kar do|likh do)")

        private val CALL_EN = Regex("(call|phone|dial|ring) (.+?)(?: now| abhi)?")
        private val CALL_HI = Regex("(.+?) ko (?:call|phone) (?:karo|kar do|lagao|laga do)(?: abhi)?")

        private val TAP_NUMBER_EN = Regex("(?:tap|click|press|select)(?: on)?(?: number)? (\\d{1,3})")
        private val TAP_NUMBER_HI = Regex("(?:number )?(\\d{1,3}) (?:dabao|pe tap karo|par tap karo|tap karo|click karo)")

        private val TAP_TEXT = listOf(
            Regex("(?:tap|click|press|select)(?: on)? (.+)"),
            Regex("(.+?) (?:pe|par) (?:tap|click) (?:karo|kar do)"),
            Regex("(.+?) (?:dabao)"),
        )

        private val OPEN_EN = Regex("(?:open|launch|start)(?: the)?(?: app)? (.+?)(?: app)?")
        private val OPEN_HI = Regex("(.+?)(?: app)? (?:kholo|khol do|open karo|open kar do|chalao|chala do|start karo)")
    }
}
