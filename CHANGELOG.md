# Changelog

Newest first.

## 0.4.1 – 2026-11-28

Vyom now works around other apps by herself, so nothing needs switching on and off.

- **Payment, UPI and bank apps work again.** They refuse to run while any screen-control app is on
  (to stop fraud), so Vyom now switches her phone control off by herself while PhonePe, Google Pay,
  Paytm, BHIM, bank, trading, wallet or Aadhaar apps are open, and hides her overlays. UPI apps on the
  phone are found automatically; more can be added or removed in Safety › Payment and bank apps.
  She comes back by herself after two one-time steps (Usage access + one adb command), or with the
  volume-key accessibility shortcut, or by saying "control chalu karo".
- **Calls:** the wake word rests and she never talks over a phone, WhatsApp or video call; a ringing
  call or an alarm cuts her off at once, and she doesn't start listening again by herself.
- **Other apps using the microphone** (voice notes, video, voice typing, other assistants) get it:
  the wake word rests until they finish.
- **Music and videos pause** while she listens and talks, and carry on afterwards.
- **Volume-down** works as a normal volume key while music or a video plays, during calls and in the
  camera; holding it talks to Vyom everywhere else.
- **Lock screen:** commands that need the screen now say "please unlock first" instead of failing.
- **Battery:** the wake word rests in Battery Saver or below 10% when not charging (volume key and
  Talk still work). Switch: "Rest the wake word in Battery Saver or below 10%".
- **After a restart** Android may not let an app use the microphone until the user taps something;
  Vyom now shows a "Tap to start Vyom" notification instead of failing or crashing.
- **Faster, lighter:** phone control now only listens for app changes instead of every scroll and
  animation in every app; the wake word checks only the last few words heard and skips repeats;
  download checks slow down once everything is downloaded.
- **Problem report:** crashes and serious errors are kept on the phone (no personal data) and can be
  shared from Settings › Something not working?
- New switches: "Step aside during calls, recordings and music", "Rest the wake word…",
  "Step aside in payment and bank apps" (all on).

## 0.4.0 – 2026-11-27

- **Her name is Vyom.** New app name, logo and launcher icon, and a new violet interface: glowing
  gradient background, rounded cards, smooth tab changes, quick actions on Home, and a setup list
  with progress.
- **"Hey Vyom" wake word:** hands-free and offline, works with the screen off and from across a quiet
  room. A small listening model (42 MB) is downloaded once from the Brain & voice tab.
- **Your own wake words:** add any phrase ("suno babu", "suno beta", "suno Vyom"…) in the new Wake & SOS
  tab. Changing them needs the **owner passkey**.
- **Emergency SOS:** "Help Vyom" / "Bachao Vyom" (or your own secret code words, which work silently)
  texts your location and battery to trusted people, calls the first one and sends updates every
  5 minutes for 30 minutes. "I am safe" stops it and tells everyone.
- **Camera reading:** "ye padho" / "read this" reads printed English and Hindi text aloud, offline.
  The picture is taken by itself, no button needed.
- **Describe surroundings:** "mere saamne kya hai" describes the scene using the offline brain.
- **Companion memory:** "yaad rakho ki…", "kya yaad hai", "…wali baat bhool jao", "sab bhool jao".
  Memories show in the Wake & SOS tab and can be deleted there.
- **Personality and care:** the brain now talks as Vyom, warm and caring; if someone sounds in crisis she
  always answers with care and the Tele-MANAS helpline (14416).
- **Screen curtain:** "parda lagao" / "parda hatao" blacks out the screen for privacy.
- Vyom restarts by herself after the phone restarts once phone control reconnects.
- Setup list: battery exemption ("Keep Vyom running"), wake word, owner passkey, SOS permissions and
  trusted people.
- Features not built yet are now greyed out as "coming soon" instead of switches that did nothing;
  unused switches were removed.
- The APK is now called `vyom-latest.apk`.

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
