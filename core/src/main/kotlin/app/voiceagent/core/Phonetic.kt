package app.voiceagent.core

/**
 * Sound-alike matching for app and contact names, so "यूट्यूब" (yutyub) finds "YouTube"
 * and "व्हाट्सएप" (vhatsaep) finds "WhatsApp".
 */
object Phonetic {

    /** A rough "sound key": main consonants only, spelling differences removed. */
    fun key(text: String): String {
        var t = text.lowercase().filter { it.isLetterOrDigit() }
        if (t.isEmpty()) return ""
        for ((from, to) in REWRITES) t = t.replace(from, to)
        val sb = StringBuilder()
        for ((i, c) in t.withIndex()) {
            val prev = t.getOrNull(i - 1)
            when {
                i == 0 -> sb.append(c)
                c == 'h' && prev != null && prev !in VOWELS -> Unit
                c in VOWELS || c == 'y' || c == 'h' -> Unit
                else -> sb.append(c)
            }
        }
        val collapsed = StringBuilder()
        for (c in sb) if (collapsed.isEmpty() || collapsed.last() != c) collapsed.append(c)
        return collapsed.toString()
    }

    /** 0.0 to 1.0: how well [query] matches [name]. */
    fun score(query: String, name: String): Double {
        val q = query.lowercase().trim()
        val n = name.lowercase().trim()
        if (q.isEmpty() || n.isEmpty()) return 0.0
        if (q == n) return 1.0
        if (n.startsWith(q)) return 0.95
        if (n.contains(q) || q.contains(n)) return 0.9
        val kq = key(q)
        val kn = key(n)
        if (kq.isEmpty() || kn.isEmpty()) return 0.0
        if (kq == kn) return 0.85
        if (kn.startsWith(kq) && kq.length >= 3) return 0.8
        val longest = maxOf(kq.length, kn.length)
        if (minOf(kq.length, kn.length) < 3) return 0.0
        return (1.0 - levenshtein(kq, kn).toDouble() / longest) * 0.85
    }

    fun <T> best(query: String, candidates: List<T>, minScore: Double = 0.62, label: (T) -> String): T? =
        candidates
            .map { it to score(query, label(it)) }
            .filter { it.second >= minScore }
            .maxByOrNull { it.second }
            ?.first

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

    private val REWRITES = listOf(
        "ph" to "f", "ce" to "se", "ci" to "si", "cy" to "sy", "ck" to "k", "c" to "k",
        "q" to "k", "x" to "ks", "w" to "v", "z" to "j", "ee" to "i", "oo" to "u", "ou" to "u",
    )
}
