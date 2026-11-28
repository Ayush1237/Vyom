package app.voiceagent.core

/** Settings groups, in the order they appear on the Settings screen. */
enum class FeatureGroup(val label: String) {
    VOICE("Voice"),
    CONTROL("Phone control"),
    BRAIN("Brain and vision"),
    SAFETY("Safety"),
    COMPANION("Personality and companion"),
    LANGUAGES("Languages"),
    PRIVACY("Privacy"),
}

/**
 * Every feature has its own switch (Settings screen or by voice: "mood sensing off").
 * [defaultOn] is the factory setting.
 */
enum class FeatureFlag(
    val key: String,
    val title: String,
    val group: FeatureGroup,
    val defaultOn: Boolean,
    val milestone: String,
    /** Planned but not built yet: shown greyed out with "coming soon". */
    val comingSoon: Boolean = false,
    val aliases: List<String> = emptyList(),
) {
    MASTER("master", "Vyom", FeatureGroup.VOICE, false, "M0", aliases = listOf("assistant", "vyom")),
    WAKE_WORD("wake_word", "Wake word (\"Hey Vyom\")", FeatureGroup.VOICE, true, "M1", aliases = listOf("wake word", "hey vyom")),
    VOLUME_KEY_TRIGGER("volume_key_trigger", "Hold volume-down to talk", FeatureGroup.VOICE, true, "M1", aliases = listOf("volume key")),
    SMART_PAUSE("smart_pause", "Step aside during calls, recordings and music", FeatureGroup.VOICE, true, "M1", aliases = listOf("smart pause")),
    SAVE_BATTERY("save_battery", "Rest the wake word in Battery Saver or below 10%", FeatureGroup.VOICE, true, "M1", aliases = listOf("save battery")),
        HUMAN_LISTENING("human_listening", "Human-like listening", FeatureGroup.VOICE, true, "M1", aliases = listOf("human listening", "prediction")),
    AUTO_SILENT("auto_silent", "Stay quiet when volume is off", FeatureGroup.VOICE, true, "M1", aliases = listOf("auto silent", "silent listening")),
    NARRATE_STEPS("narrate_steps", "Speak while working", FeatureGroup.VOICE, true, "M2", aliases = listOf("narration", "speak steps", "bolna")),
    ANIMATION("animation", "Animations", FeatureGroup.VOICE, true, "M2", aliases = listOf("animation", "orb")),

    NUMBER_OVERLAY("number_overlay", "Number overlay (\"tap 7\")", FeatureGroup.CONTROL, true, "M2", aliases = listOf("number overlay", "numbers")),
    MULTI_STEP_TASKS("multi_step_tasks", "Multi-step tasks (WhatsApp, files)", FeatureGroup.CONTROL, true, "M2", aliases = listOf("tasks", "multi step")),
    READ_NOTIFICATIONS("read_notifications", "Read notifications aloud", FeatureGroup.CONTROL, true, "M2", aliases = listOf("notification reading")),
    POWER_MODE("power_mode", "Power mode (Wi-Fi, data, airplane)", FeatureGroup.CONTROL, false, "M2", comingSoon = true, aliases = listOf("power mode", "shizuku")),

    OFFLINE_LLM("offline_llm", "Offline brain", FeatureGroup.BRAIN, true, "M3", aliases = listOf("offline brain", "brain")),
    CAMERA_READING("camera_reading", "Read text with the camera", FeatureGroup.BRAIN, true, "M3", aliases = listOf("camera reading", "text reading")),
    SCENE_DESCRIPTION("scene_description", "Describe surroundings", FeatureGroup.BRAIN, true, "M3", aliases = listOf("scene description")),
    CURRENCY("currency", "Identify currency notes", FeatureGroup.BRAIN, false, "M3", comingSoon = true, aliases = listOf("currency")),

    SOS("sos", "Emergency SOS", FeatureGroup.SAFETY, true, "M5", aliases = listOf("sos", "emergency")),
    PAYMENT_SAFE("payment_safe", "Step aside in payment and banking apps", FeatureGroup.SAFETY, true, "M5", aliases = listOf("payment mode", "payment safe")),
        SCREEN_CURTAIN("screen_curtain", "Screen curtain", FeatureGroup.SAFETY, true, "M5", aliases = listOf("screen curtain", "curtain")),
    VOICE_UNLOCK("voice_unlock", "Voice unlock", FeatureGroup.SAFETY, false, "M5", comingSoon = true, aliases = listOf("voice unlock")),
    WATCH_ALERT("watch_alert", "Someone-watching alert", FeatureGroup.SAFETY, false, "M5", comingSoon = true, aliases = listOf("watch alert", "shoulder surfing")),
    HOME_PUBLIC("home_public", "Home vs public mode", FeatureGroup.SAFETY, false, "M5", comingSoon = true, aliases = listOf("public mode", "home mode")),

    PERSONALITY("personality", "Vyom's personality", FeatureGroup.COMPANION, true, "M4", aliases = listOf("personality")),
    COMPANION_MEMORY("companion_memory", "Remember what I tell her", FeatureGroup.COMPANION, true, "M4", aliases = listOf("memory", "personal memory")),
    EMOTIONAL_SUPPORT("emotional_support", "Emotional support", FeatureGroup.COMPANION, true, "M4", aliases = listOf("emotional support", "support mode")),
    MOOD_SENSING("mood_sensing", "Mood sensing", FeatureGroup.COMPANION, false, "M4", comingSoon = true, aliases = listOf("mood sensing", "mood")),
    DAILY_CHECKIN("daily_checkin", "Daily check-in", FeatureGroup.COMPANION, false, "M4", comingSoon = true, aliases = listOf("check in", "daily check in")),

    LANG_ENGLISH("lang_english", "English", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("english")),
    LANG_HINDI("lang_hindi", "Hindi", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("hindi")),
    LANG_HINGLISH("lang_hinglish", "Hinglish", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("hinglish")),

    ONLINE_MODE("online_mode", "Online boost (public questions only)", FeatureGroup.PRIVACY, false, "M3", comingSoon = true, aliases = listOf("online mode", "internet mode")),
    ;

    companion object {
        fun fromKey(key: String): FeatureFlag? = entries.firstOrNull { it.key == key }

        /** Finds a feature by a spoken name, e.g. "mood sensing" or "online mode". */
        fun fromSpoken(name: String): FeatureFlag? {
            val n = name.trim().lowercase()
            if (n.isEmpty()) return null
            return entries.firstOrNull { flag -> n in flag.aliases || flag.title.lowercase() == n }
        }
    }
}
