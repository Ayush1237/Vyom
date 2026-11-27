# Feature switches

Generated from `core/.../FeatureFlag.kt`. Every feature can be switched in Settings or by voice ("mood sensing off").

| Feature | Key | Group | Default | Milestone | Needs approval |
| --- | --- | --- | --- | --- | --- |
| Assistant | `master` | Voice | Off | M0 |  |
| Wake word | `wake_word` | Voice | On | M1b |  |
| Volume-key trigger | `volume_key_trigger` | Voice | On | M1 |  |
| Human-like listening | `human_listening` | Voice | On | M1 |  |
| Stay quiet when volume is off | `auto_silent` | Voice | On | M1 |  |
| Female voice | `female_voice` | Voice | On | M1 |  |
| Speak while working | `narrate_steps` | Voice | On | M2 |  |
| Animated orb while working | `animation` | Voice | On | M2 |  |
| Full phone control | `phone_control` | Phone control | On | M2 |  |
| Number overlay ("tap 7") | `number_overlay` | Phone control | On | M2 |  |
| Power mode (Wi-Fi, data, airplane via Shizuku) | `power_mode` | Phone control | On | M2 |  |
| Calls and SMS | `calls_sms` | Phone control | On | M2 |  |
| Multi-step tasks (WhatsApp, files) | `multi_step_tasks` | Phone control | On | M2 |  |
| Read notifications aloud | `read_notifications` | Phone control | On | M2 |  |
| Works on lock screen | `lock_screen_mode` | Phone control | On | M2 |  |
| Offline brain (LLM) | `offline_llm` | Brain and vision | On | M3 |  |
| Read text from camera | `camera_reading` | Brain and vision | On | M3 |  |
| Describe surroundings | `scene_description` | Brain and vision | On | M3 |  |
| Identify currency notes | `currency` | Brain and vision | On | M3 |  |
| SOS code word | `sos` | Safety | Off | M5 | Yes |
| Voice unlock | `voice_unlock` | Safety | Off | M5 | Yes |
| Someone-watching alert | `watch_alert` | Safety | Off | M5 | Yes |
| Home vs public mode | `home_public` | Safety | Off | M5 | Yes |
| Screen curtain | `screen_curtain` | Safety | Off | M5 | Yes |
| Personality | `personality` | Personality and companion | Off | M4 | Yes |
| Personal memory | `companion_memory` | Personality and companion | Off | M4 | Yes |
| Mood sensing | `mood_sensing` | Personality and companion | Off | M4 | Yes |
| Emotional support | `emotional_support` | Personality and companion | Off | M4 | Yes |
| Daily check-in | `daily_checkin` | Personality and companion | Off | M4 | Yes |
| English | `lang_english` | Languages | On | M1 |  |
| Hindi | `lang_hindi` | Languages | On | M1 |  |
| Hinglish | `lang_hinglish` | Languages | On | M1 |  |
| Online boost (public questions only) | `online_mode` | Privacy | On | M3 |  |
| Strict offline | `strict_offline` | Privacy | Off | M3 |  |
