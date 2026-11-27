package app.voiceagent.core

/**
 * Spots a wake phrase ("hey vyom", "suno babu", anything the owner sets) or an SOS phrase in
 * what the always-on listener heard, in Hindi (Devanagari) or Latin letters, allowing for
 * small spelling differences ("हे व्योम", "hey viom", "he vyom").
 */
object WakeMatcher {

    /** The first of [phrases] heard at the end of [heard], or null. */
    fun match(heard: String, phrases: List<String>): String? {
        val words = CommandRouter.normalize(heard).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        for (phrase in phrases) {
            val target = CommandRouter.normalize(phrase).split(' ').filter { it.isNotEmpty() }
            if (target.isEmpty()) continue
            val targetKey = Phonetic.key(target.joinToString(""))
            if (targetKey.length < MIN_KEY) continue
            for (size in maxOf(1, target.size - 1)..target.size + 1) {
                for (start in 0..words.size - size) {
                    val window = words.subList(start, start + size)
                    if (window.joinToString(" ") == target.joinToString(" ")) return phrase
                    if (Phonetic.key(window.joinToString("")) == targetKey && firstSoundsMatch(window, target) &&
                        similar(window.joinToString(""), target.joinToString(""))
                    ) return phrase
                }
            }
        }
        return null
    }

    /** The phrase must start with the same sound, so "hum" never wakes "hey vyom". */
    private fun firstSoundsMatch(window: List<String>, target: List<String>): Boolean {
        val a = Phonetic.key(window.first()).firstOrNull()
        val b = Phonetic.key(target.first()).firstOrNull()
        return a != null && a == b
    }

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
