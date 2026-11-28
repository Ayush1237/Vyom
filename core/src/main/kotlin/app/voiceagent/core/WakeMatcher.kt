package app.voiceagent.core

/**
 * Spots a wake phrase ("hey vyom", "suno babu", anything the owner sets) or an SOS phrase in
 * what the always-on listener heard, in Hindi (Devanagari) or Latin letters, allowing for
 * small spelling differences ("हे व्योम", "hey viom", "he vyom").
 */
object WakeMatcher {

    /** A wake or SOS phrase prepared once, so checking what the listener hears stays cheap. */
    class Target internal constructor(val phrase: String, internal val words: List<String>, internal val key: String) {
        internal val joined = words.joinToString("")
        internal val spaced = words.joinToString(" ")
        internal val firstKey = Phonetic.key(words.first()).firstOrNull()
    }

    /** Prepares [phrases]; unusable (too short) phrases are dropped. */
    fun compile(phrases: List<String>): List<Target> = phrases.mapNotNull { phrase ->
        val words = words(phrase)
        val key = if (words.isEmpty()) "" else Phonetic.key(words.joinToString(""))
        if (key.length < MIN_KEY) null else Target(phrase, words, key)
    }

    /** The first of [phrases] heard in [heard], or null. */
    fun match(heard: String, phrases: List<String>): String? = match(heard, compile(phrases))

    /**
     * The first target heard in [heard], or null. Only the last few words are checked: the
     * listener's running text keeps growing while someone talks, and the wake phrase is always new.
     */
    @JvmName("matchTargets")
    fun match(heard: String, targets: List<Target>): String? {
        if (targets.isEmpty()) return null
        val words = words(heard).takeLast(TAIL_WORDS)
        if (words.isEmpty()) return null
        for (target in targets) {
            for (size in maxOf(1, target.words.size - 1)..target.words.size + 1) {
                for (start in 0..words.size - size) {
                    val window = words.subList(start, start + size)
                    val joined = window.joinToString("")
                    if (window.joinToString(" ") == target.spaced) return target.phrase
                    if (Phonetic.key(joined) == target.key &&
                        Phonetic.key(window.first()).firstOrNull() == target.firstKey &&
                        similar(joined, target.joined)
                    ) return target.phrase
                }
            }
        }
        return null
    }

    private fun words(text: String) = CommandRouter.normalize(text).split(' ').filter { it.isNotEmpty() }

    private const val TAIL_WORDS = 8

    /** Letters must also be close, so "suno bhai" does not wake "suno babu". */
    private fun similar(a: String, b: String): Boolean {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return 1.0 - prev[b.length].toDouble() / maxOf(a.length, b.length) >= MIN_SIMILARITY
    }

    private const val MIN_SIMILARITY = 0.7

    /** Wake phrases need at least this many distinct sounds to avoid waking on random speech. */
    const val MIN_KEY = 3

    /** True if [phrase] is long enough to be a safe wake phrase. */
    fun isUsable(phrase: String): Boolean {
        val words = CommandRouter.normalize(phrase).split(' ').filter { it.isNotEmpty() }
        return words.isNotEmpty() && Phonetic.key(words.joinToString("")).length >= MIN_KEY
    }

    val DEFAULT_WAKE = listOf("hey vyom")
    val DEFAULT_SOS = listOf("help vyom", "bachao vyom", "vyom bachao")
}
