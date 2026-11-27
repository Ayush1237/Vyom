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
 * [defaultOn] is the factory setting. [needsApproval] features stay off until the owner
 * approves them in the requirements doc.
 */
enum class FeatureFlag(
    val key: String,
    val title: String,
    val group: FeatureGroup,
    val defaultOn: Boolean,
    val milestone: String,
    val needsApproval: Boolean = false,
    val aliases: List<String> = emptyList(),
) {
    MASTER("master", "Assistant", FeatureGroup.VOICE, false, "M0", aliases = listOf("assistant")),
    WAKE_WORD("wake_word", "Wake word", FeatureGroup.VOICE, true, "M1b", aliases = listOf("wake word")),
    VOLUME_KEY_TRIGGER("volume_key_trigger", "Volume-key trigger", FeatureGroup.VOICE, true, "M1", aliases = listOf("volume key")),
    HUMAN_LISTENING("human_listening", "Human-like listening", FeatureGroup.VOICE, true, "M1", aliases = listOf("human listening", "prediction")),
    AUTO_SILENT("auto_silent", "Stay quiet when volume is off", FeatureGroup.VOICE, true, "M1", aliases = listOf("auto silent", "silent listening")),
    FEMALE_VOICE("female_voice", "Female voice", FeatureGroup.VOICE, true, "M1", aliases = listOf("female voice")),

    NARRATE_STEPS("narrate_steps", "Speak while working", FeatureGroup.VOICE, true, "M2", aliases = listOf("narration", "speak steps", "bolna")),
    ANIMATION("animation", "Animated orb while working", FeatureGroup.VOICE, true, "M2", aliases = listOf("animation", "orb")),

    PHONE_CONTROL("phone_control", "Full phone control", FeatureGroup.CONTROL, true, "M2", aliases = listOf("phone control")),
    NUMBER_OVERLAY("number_overlay", "Number overlay (\"tap 7\")", FeatureGroup.CONTROL, true, "M2", aliases = listOf("number overlay", "numbers")),
    POWER_MODE("power_mode", "Power mode (Wi-Fi, data, airplane via Shizuku)", FeatureGroup.CONTROL, true, "M2", aliases = listOf("power mode", "shizuku")),
    CALLS_SMS("calls_sms", "Calls and SMS", FeatureGroup.CONTROL, true, "M2", aliases = listOf("calls")),
    MULTI_STEP_TASKS("multi_step_tasks", "Multi-step tasks (WhatsApp, files)", FeatureGroup.CONTROL, true, "M2", aliases = listOf("tasks", "multi step")),
    READ_NOTIFICATIONS("read_notifications", "Read notifications aloud", FeatureGroup.CONTROL, true, "M2", aliases = listOf("notification reading")),
    LOCK_SCREEN_MODE("lock_screen_mode", "Works on lock screen", FeatureGroup.CONTROL, true, "M2", aliases = listOf("lock screen mode")),

    OFFLINE_LLM("offline_llm", "Offline brain (LLM)", FeatureGroup.BRAIN, true, "M3", aliases = listOf("offline brain")),
    CAMERA_READING("camera_reading", "Read text from camera", FeatureGroup.BRAIN, true, "M3", aliases = listOf("camera reading", "text reading")),
    SCENE_DESCRIPTION("scene_description", "Describe surroundings", FeatureGroup.BRAIN, true, "M3", aliases = listOf("scene description")),
    CURRENCY("currency", "Identify currency notes", FeatureGroup.BRAIN, true, "M3", aliases = listOf("currency")),

    SOS("sos", "SOS code word", FeatureGroup.SAFETY, false, "M5", needsApproval = true, aliases = listOf("sos")),
    VOICE_UNLOCK("voice_unlock", "Voice unlock", FeatureGroup.SAFETY, false, "M5", needsApproval = true, aliases = listOf("voice unlock")),
    WATCH_ALERT("watch_alert", "Someone-watching alert", FeatureGroup.SAFETY, false, "M5", needsApproval = true, aliases = listOf("watch alert", "shoulder surfing")),
    HOME_PUBLIC("home_public", "Home vs public mode", FeatureGroup.SAFETY, false, "M5", needsApproval = true, aliases = listOf("public mode", "home mode")),
    SCREEN_CURTAIN("screen_curtain", "Screen curtain", FeatureGroup.SAFETY, false, "M5", needsApproval = true, aliases = listOf("screen curtain", "curtain")),

    PERSONALITY("personality", "Personality", FeatureGroup.COMPANION, false, "M4", needsApproval = true, aliases = listOf("personality")),
    COMPANION_MEMORY("companion_memory", "Personal memory", FeatureGroup.COMPANION, false, "M4", needsApproval = true, aliases = listOf("memory", "personal memory")),
    MOOD_SENSING("mood_sensing", "Mood sensing", FeatureGroup.COMPANION, false, "M4", needsApproval = true, aliases = listOf("mood sensing", "mood")),
    EMOTIONAL_SUPPORT("emotional_support", "Emotional support", FeatureGroup.COMPANION, false, "M4", needsApproval = true, aliases = listOf("emotional support", "support mode")),
    DAILY_CHECKIN("daily_checkin", "Daily check-in", FeatureGroup.COMPANION, false, "M4", needsApproval = true, aliases = listOf("check in", "daily check in")),

    LANG_ENGLISH("lang_english", "English", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("english")),
    LANG_HINDI("lang_hindi", "Hindi", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("hindi")),
    LANG_HINGLISH("lang_hinglish", "Hinglish", FeatureGroup.LANGUAGES, true, "M1", aliases = listOf("hinglish")),

    ONLINE_MODE("online_mode", "Online boost (public questions only)", FeatureGroup.PRIVACY, true, "M3", aliases = listOf("online mode", "internet mode")),
    STRICT_OFFLINE("strict_offline", "Strict offline", FeatureGroup.PRIVACY, false, "M3", aliases = listOf("strict offline", "offline mode")),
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
