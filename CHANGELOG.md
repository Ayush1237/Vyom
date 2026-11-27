# Changelog

Newest first.

## 0.2.1 – 2026-11-27

- Test builds are now signed with one fixed key, so each new APK installs over the previous one
  instead of failing with "App not installed".
- Build actions updated to current versions.

## 0.2.0-m1 – 2026-11-23

- **Voice loop:** talk by holding volume-down (short press still lowers volume), the Talk button
  in the notification, the Talk tile in Quick Settings, or the in-app Talk button.
- **Human-like listening:** on-device speech recognition with live partial text; the intent
  predictor gets ready while you speak (e.g. loads the app list for "open ...") and she answers
  after a very short pause once the sentence is clearly complete.
- **Conversation follow-up:** after replying she listens again briefly, no trigger needed.
- **Interrupt her:** triggering again while she speaks stops her at once.
- **Her voice:** pick from the phone's offline voices (play each, choose the female voice you like).
- **Signature sounds** for listening and errors; vibration instead of sound in silent mode.
- Live "You: … / Her: …" transcript on screen, announced politely by TalkBack.
- Privacy: voice recognition is on-device only; your voice never leaves the phone.
- App list is cached for faster "open ..." commands.
- Wake word moved to M1b (needs her final name).

## 0.1.0-m0 – 2026-11-23

- Project created: `core` (pure Kotlin) and `app` (Android) modules.
- Feature switches for every planned feature, grouped and stored on the phone.
- Fast command router for English, Hinglish and simple Hindi, with unit tests.
- Intent predictor for human-like chunked listening (used from M1).
- Background service with "Assistant is on" notification.
- Accessibility-based phone control: global actions, tap by name, scroll, read screen.
- Executor: open apps, call contacts, SMS draft, alarms, timers, torch, volume, DND / silent,
  Wi-Fi / data / Bluetooth panels, battery, time, feature switches by voice.
- Silent mode: replies shown and buzzed instead of spoken when volume is off.
- Type-to-test box on the home screen.
