package app.voiceagent.core

/**
 * Turns Hindi written in Devanagari into everyday Hinglish spelling, e.g.
 * "टॉर्च चालू करो" -> "torch chalu karo", "कितनी" -> "kitni", "यूट्यूब खोलो" -> "yutyub kholo".
 *
 * Android's Hindi speech recognizer writes in Devanagari, so this lets one command router
 * understand Hindi, Hinglish and English. It drops the silent "a" (schwa) the way people speak.
 */
object Transliterator {

    fun hasDevanagari(text: String): Boolean = text.any { it in 'ऀ'..'ॿ' }

    fun toLatin(text: String): String {
        if (!hasDevanagari(text)) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            if (isDevanagariLetter(text[i])) {
                val start = i
                while (i < text.length && (isDevanagariLetter(text[i]) || isMark(text[i]))) i++
                out.append(word(text.substring(start, i)))
            } else {
                val c = text[i]
                out.append(DIGITS[c] ?: if (c == '।' || c == '॥') '.' else c)
                i++
            }
        }
        return out.toString()
    }

    private class Piece(val latin: String, val isConsonant: Boolean, var vowel: String?, var halant: Boolean, var nasal: Boolean)

    private fun word(w: String): String {
        val units = mutableListOf<Piece>()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val next = w.getOrNull(i + 1)
            when {
                c in CONSONANTS || c in NUKTA_CONSONANTS -> {
                    var latin = NUKTA_CONSONANTS[c] ?: CONSONANTS.getValue(c)
                    if (next == NUKTA) {
                        latin = NUKTA_FORMS[c] ?: latin
                        i++
                    }
                    units += Piece(latin, isConsonant = true, vowel = null, halant = false, nasal = false)
                }
                c in MATRAS -> units.lastOrNull()?.takeIf { it.isConsonant }?.vowel = MATRAS.getValue(c)
                c == HALANT -> units.lastOrNull()?.halant = true
                c == ANUSVARA || c == CHANDRABINDU -> units.lastOrNull()?.nasal = true
                c == VISARGA -> units += Piece("h", isConsonant = false, vowel = null, halant = false, nasal = false)
                c in VOWELS -> units += Piece(VOWELS.getValue(c), isConsonant = false, vowel = null, halant = false, nasal = false)
                c == OM -> units += Piece("om", isConsonant = false, vowel = null, halant = false, nasal = false)
            }
            i++
        }
        if (units.isEmpty()) return ""

        val sb = StringBuilder()
        for ((index, u) in units.withIndex()) {
            sb.append(u.latin)
            if (u.isConsonant && !u.halant) {
                when {
                    u.vowel != null -> sb.append(u.vowel)
                    keepsInherentA(units, index) -> sb.append('a')
                }
            }
            if (u.nasal) sb.append('n')
        }
        return sb.toString()
    }

    /** Hindi schwa deletion, simplified: "kitani" -> "kitni", "minat" stays, final "a" drops. */
    private fun keepsInherentA(units: List<Piece>, index: Int): Boolean {
        if (units.size == 1) return true
        if (units[index].nasal) return true
        val isLast = index == units.lastIndex
        if (isLast) return false
        if (index == 0) return true
        val prev = units[index - 1]
        val prevHasVowel = !prev.isConsonant || (!prev.halant && (prev.vowel != null || index - 1 == 0))
        val next = units[index + 1]
        val nextIsFinalBare = index + 1 == units.lastIndex && next.isConsonant && next.vowel == null
        val nextHasVowel = !next.isConsonant || next.vowel != null || (!next.halant && !nextIsFinalBare)
        return !(prevHasVowel && nextHasVowel && next.isConsonant)
    }

    private fun isDevanagariLetter(c: Char) =
        c in CONSONANTS || c in NUKTA_CONSONANTS || c in VOWELS || c == OM

    private fun isMark(c: Char) =
        c in MATRAS || c == HALANT || c == NUKTA || c == ANUSVARA || c == CHANDRABINDU || c == VISARGA

    private const val HALANT = '्'
    private const val NUKTA = '़'
    private const val ANUSVARA = 'ं'
    private const val CHANDRABINDU = 'ँ'
    private const val VISARGA = 'ः'
    private const val OM = 'ॐ'

    private val VOWELS = mapOf(
        'अ' to "a", 'आ' to "a", 'इ' to "i", 'ई' to "i", 'उ' to "u", 'ऊ' to "u", 'ऋ' to "ri",
        'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o", 'ऍ' to "e", 'ऎ' to "e", 'ऒ' to "o",
    )

    private val MATRAS = mapOf(
        'ा' to "a", 'ि' to "i", 'ी' to "i", 'ु' to "u", 'ू' to "u", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o", 'ॅ' to "e", 'ॆ' to "e", 'ॊ' to "o",
    )

    private val CONSONANTS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n",
        'च' to "ch", 'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n",
        'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh", 'ण' to "n",
        'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n",
        'प' to "p", 'फ' to "f", 'ब' to "b", 'भ' to "bh", 'म' to "m",
        'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh", 'ष' to "sh", 'स' to "s", 'ह' to "h", 'ळ' to "l",
    )

    /** Precomposed letters with a nukta dot. */
    private val NUKTA_CONSONANTS = mapOf(
        '\u0958' to "k", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z",
        '\u095C' to "d", '\u095D' to "dh", '\u095E' to "f", '\u095F' to "y",
    )

    /** Letter followed by a separate nukta dot. */
    private val NUKTA_FORMS = mapOf(
        'क' to "k", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "d", 'ढ' to "dh", 'फ' to "f", 'य' to "y",
    )

    private val DIGITS = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9',
    )
}
