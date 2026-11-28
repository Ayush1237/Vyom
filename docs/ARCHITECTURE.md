# Architecture

```
Trigger ("Hey Vyom" wake word / volume key / orb / tile)   ← M1, M1b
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
| app/wake | `app.voiceagent.wake` | Always-on offline wake word (Vosk small Hindi model) + `WakeMatcher` phonetic matching; pauses while a command is being heard | M1b |
| app/brain | `app.voiceagent.brain` | Offline LLM (LiteRT-LM, Gemma 4 E2B): answers, task planner, persona + memories, photo description | M3–M4 |
| app/camera | `app.voiceagent.camera` | CameraX + ML Kit text reading (English, Hindi); scene description via the brain | M3 |
| app/safety | `app.voiceagent.safety` | Emergency SOS: SMS with location and battery, call, repeat updates | M5 |
| app/memory | `app.voiceagent.memory` | Companion memory (on the phone only) | M4 |
| app/settings | `app.voiceagent.settings` | Owner passkey (salted hash) for wake words and SOS settings | M5 |
| updates | planned | Signed model, language and app-fix packs | M6 |

## Speed rule

Known commands must go from end of speech to action in under 0.5 s. Only open questions use the LLM.

## Microphone sharing

Only one listener uses the microphone at a time. The wake word listener runs while Vyom is idle; the
moment she is triggered it lets go, the command recognizer listens, and the wake word listener resumes
when she is idle again.

## Stepping aside for other apps

`SituationMonitor` (calls via audio mode, other recordings via the recording callback, battery) feeds
`SituationPolicy` in core, which decides when the wake word rests and when she stays quiet.
`FocusKeeper` holds transient audio focus while she is busy, so music pauses and a ringing call
interrupts her. `PhoneControlService` receives only window changes: when a payment app opens it hides
its overlays and calls `disableSelf()`; `AssistantService` watches the app on screen (Usage access) and
`PaymentGuard.resume()` re-enables the service once the app is left.
