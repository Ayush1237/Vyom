# Feature switches

Generated from `core/.../FeatureFlag.kt`. Every feature can be switched in Settings or by voice
("animations off"). Features marked "coming soon" are shown greyed out and cannot be switched on yet.

| Feature | Key | Group | Default | Milestone | Coming soon |
| --- | --- | --- | --- | --- | --- |
| Vyom | `master` | Voice | Off | M0 |  |
| Wake word ("Hey Vyom") | `wake_word` | Voice | On | M1 |  |
| Hold volume-down to talk | `volume_key_trigger` | Voice | On | M1 |  |
| Step aside during calls, recordings and music | `smart_pause` | Voice | On | M1 |  |
| Rest the wake word in Battery Saver or below 10% | `save_battery` | Voice | On | M1 |  |
| Human-like listening | `human_listening` | Voice | On | M1 |  |
| Stay quiet when volume is off | `auto_silent` | Voice | On | M1 |  |
| Speak while working | `narrate_steps` | Voice | On | M2 |  |
| Animations | `animation` | Voice | On | M2 |  |
| Number overlay ("tap 7") | `number_overlay` | Phone control | On | M2 |  |
| Multi-step tasks (WhatsApp, files) | `multi_step_tasks` | Phone control | On | M2 |  |
| Read notifications aloud | `read_notifications` | Phone control | On | M2 |  |
| Power mode (Wi-Fi, data, airplane) | `power_mode` | Phone control | Off | M2 | Yes |
| Offline brain | `offline_llm` | Brain and vision | On | M3 |  |
| Read text with the camera | `camera_reading` | Brain and vision | On | M3 |  |
| Describe surroundings | `scene_description` | Brain and vision | On | M3 |  |
| Identify currency notes | `currency` | Brain and vision | Off | M3 | Yes |
| Emergency SOS | `sos` | Safety | On | M5 |  |
| Step aside in payment and banking apps | `payment_safe` | Safety | On | M5 |  |
| Screen curtain | `screen_curtain` | Safety | On | M5 |  |
| Voice unlock | `voice_unlock` | Safety | Off | M5 | Yes |
| Someone-watching alert | `watch_alert` | Safety | Off | M5 | Yes |
| Home vs public mode | `home_public` | Safety | Off | M5 | Yes |
| Vyom's personality | `personality` | Personality and companion | On | M4 |  |
| Remember what I tell her | `companion_memory` | Personality and companion | On | M4 |  |
| Emotional support | `emotional_support` | Personality and companion | On | M4 |  |
| Mood sensing | `mood_sensing` | Personality and companion | Off | M4 | Yes |
| Daily check-in | `daily_checkin` | Personality and companion | Off | M4 | Yes |
| English | `lang_english` | Languages | On | M1 |  |
| Hindi | `lang_hindi` | Languages | On | M1 |  |
| Hinglish | `lang_hinglish` | Languages | On | M1 |  |
| Online boost (public questions only) | `online_mode` | Privacy | Off | M3 | Yes |
