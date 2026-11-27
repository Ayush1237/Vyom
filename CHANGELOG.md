# Changelog

Newest first.

## 0.3.1 – 2026-11-27

- Fixed: the setup list kept showing "Offline brain" after the download finished.
- Fixed: tapping it there deleted the downloaded brain and started downloading again.
  The row now just opens the Brain tab, and a finished brain is never deleted or re-downloaded.
- Deleting the brain now asks for confirmation first.
- Added a sample question chip to try the brain.

## 0.3.0 – 2026-11-27

- **Hindi:** understands Hindi (Devanagari), Hinglish and English. Listens with the Hindi
  recognizer (falls back to English if the Hindi pack is missing) and replies in the language
  you spoke, with a Hindi voice for Hindi.
- **Sound-alike names:** "यूट्यूब" finds YouTube, "व्हाट्सएप" finds WhatsApp, contacts too.
- **Offline brain:** on-device LLM (Gemma 4 E2B, about 2.6 GB, downloaded from the Brain tab).
  Answers questions, spoken sentence by sentence as it writes. Loads on demand, unloads when idle.
- **Multi-step tasks:** e.g. "WhatsApp kholo, Ayush ki chat kholo, usko xyz.pdf bhejo, phir message
  likho ki kaam ho gaya aur Ayush ko bhej do". Rules handle common chains instantly; the brain plans
  the rest. Each step is spoken ("Ayush ko xyz.pdf bhej rahi hoon…") and skipped steps keep it fast.
- **WhatsApp:** open a chat, send a file, send a message (presses Send for you).
- **Work silently:** "bina bole kaam karo" / "bol ke batao".
- **Animated orb:** on the home screen, and floating over other apps while she works.
- **Number overlay:** "numbers dikhao", then "tap 7".
- **Read notifications aloud:** "notifications padho".
- **Type by voice:** "type hello" / "hello likho".
- **New interface:** Home, Brain & voice, Settings tabs, with a setup checklist.
- Kotlin 2.4, 64-bit ARM build.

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
