package app.voiceagent.core

/** Reply language: she answers in the language the user spoke. */
enum class Lang {
    EN, HI;

    companion object {
        /** Hindi if the text is in Devanagari or uses common Hinglish words ("Rahul ko call karo"). */
        fun detect(text: String): Lang {
            if (Transliterator.hasDevanagari(text)) return HI
            val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
            val hindiWords = words.count { it in HINGLISH }
            return if (hindiWords >= 1) HI else EN
        }

        private val HINGLISH = setOf(
            "karo", "kar", "kardo", "kholo", "khol", "batao", "bata", "kya", "hai", "hain", "ko", "ka", "ki", "ke",
            "chalu", "chaalu", "band", "bandh", "lagao", "laga", "bhejo", "bhej", "jao", "chalo", "mera", "meri", "mujhe",
            "kitna", "kitni", "kitne", "baje", "wapas", "upar", "niche", "neeche", "padho", "sunao", "dabao", "aur",
            "nahi", "haan", "kaise", "kyun", "kaun", "kab", "kahan", "abhi", "zara", "jalao", "bujhao", "badhao", "ghatao",
        )
    }
}
