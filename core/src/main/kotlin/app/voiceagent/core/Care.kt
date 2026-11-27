package app.voiceagent.core

/**
 * Notices when someone may be in crisis, so she always answers with care and a helpline,
 * even when the offline brain is off or not downloaded.
 */
object Care {
    fun isCrisis(raw: String): Boolean {
        val t = " ${CommandRouter.normalize(raw)} "
        return CRISIS.any { t.contains(" $it ") }
    }

    private val CRISIS = listOf(
        "suicide", "kill myself", "end my life", "want to die", "wanna die", "dont want to live", "do not want to live",
        "no reason to live", "hurt myself", "harm myself", "khudkushi", "khud khushi", "atmahatya", "aatmahatya",
        "marna chahta", "marna chahti", "mar jana chahta", "mar jana chahti", "mar jaana chahta", "mar jaana chahti",
        "jeena nahi chahta", "jeena nahi chahti", "jina nahi chahta", "jina nahi chahti", "jeene ka mann nahi",
        "jine ka man nahi", "khud ko khatam", "zindagi khatam karna", "apni jaan", "jaan de dunga", "jaan de dungi",
    )
}
