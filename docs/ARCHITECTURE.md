# Architecture

```
Trigger (wake word / volume key)            ← M1
   ↓
Chunked speech recognition                  ← M1
   ↓   (partial text every fraction of a second)
IntentPredictor  → gets ready early (contact lookup, LLM warm-up), never acts
   ↓   (final text, when the user stops)
CommandRouter    → known command?  ──yes──► CommandExecutor → Android APIs / PhoneControlService / Shizuku (M2)
   │                                                     ↓
   └──no──► Brain: offline LLM, online firewall (M3) ──► Feedback: female voice, or buzz + text when silent
```

## Modules

| Module | Package | Job | Milestone |
| --- | --- | --- | --- |
| core | `app.voiceagent.core` | Router, predictor, feature switches. Pure Kotlin, unit-tested | M0 |
| app/settings | `app.voiceagent.settings` | Switch storage (DataStore, on the phone only) | M0 |
| app/service | `app.voiceagent.service` | `AssistantService` (background), `PhoneControlService` (Accessibility) | M0 |
| app/action | `app.voiceagent.action` | `CommandExecutor` carries out commands | M0 |
| app/output | `app.voiceagent.output` | `Feedback`: speech, silent mode, vibration codes | M0 |
| app/ui | `app.voiceagent.ui` | Home and settings screens (TalkBack-friendly) | M0 |
| app/audio | `app.voiceagent.audio` | `Listener`: on-device chunked speech recognition, early finish | M1 |
| app/voice | `app.voiceagent.voice` | `VoiceLoop`: listen → predict → act → reply → follow-up | M1 |
| app/status | `app.voiceagent.status` | Live state, transcript and reply for the screen | M1 |
| wake word | planned | sherpa-onnx keyword spotter with her name | M1b |
| brain | planned | Offline LLM (llama.cpp / LiteRT-LM), privacy firewall, memory | M3–M4 |
| vision | planned | Text reading, scene description, currency, photo search | M3, M6 |
| safety | planned | SOS, voice unlock, watch alert, home vs public | M5 |
| updates | planned | Signed model, language and app-fix packs | M3 |

## Speed rule

Known commands must go from end of speech to action in under 0.5 s. Only open questions use the LLM.
