# Vyom

Vyom is an offline-first voice assistant that controls the whole Android phone. Built first for blind and
low-vision users, later for everyone. Target phone: iQOO Neo 10R (12 GB / 256 GB, Android 16).

## Status

**Version 0.4.1.** Say **"Hey Vyom"** (or your own wake words), hold volume-down, or tap the orb, and
speak in Hindi, Hinglish or English.

- **Wake word:** "Hey Vyom" works hands-free, offline, with the screen off and the phone across the room.
  The owner can add their own wake words ("suno babu", "suno Vyom", anything), protected by an owner passkey.
- **Phone control:** apps, back/home/lock, tap by name, "numbers dikhao" + "tap 7", scroll, type, read screen.
- **Calls, SMS, WhatsApp** chats, files and messages; alarms, timers, torch, volume, Do Not Disturb.
- **Multi-step tasks** narrated step by step, with a floating animated orb; "bina bole kaam karo" to work silently.
- **Offline brain** (on-device LLM) for questions, planning longer tasks and describing photos.
- **Camera:** "ye padho" reads printed text aloud (English and Hindi, offline); "mere saamne kya hai"
  describes the scene with the offline brain.
- **Emergency SOS:** "Help Vyom" / "Bachao Vyom" or a secret code word texts your location and battery to
  trusted people, calls the first one and sends updates until "I am safe".
- **Companion:** Vyom's warm personality, remembers what you ask ("yaad rakho ki…"), gentle emotional
  support, and a helpline (Tele-MANAS 14416) whenever someone sounds in crisis.
- **Screen curtain:** "parda lagao" blacks out the screen so nobody nearby can read it.
- Reads notifications aloud. Silent mode when the phone is muted.
- **Works around other apps by herself:** steps aside in payment and bank apps, rests during calls and
  recordings, pauses music while talking, leaves the volume key alone for music, calls and the camera,
  rests on low battery, and asks you to unlock instead of failing.
- Every feature has a switch in Settings (see `docs/FEATURE_FLAGS.md`).

Coming soon: Shizuku power mode, in-app updates, currency notes, voice unlock, someone-watching alert,
home vs public mode, mood sensing, daily check-in, online boost, photo and recording sorting, routines.

## Install on the phone

Every push to `main` is built in the cloud by GitHub Actions (`.github/workflows/build.yml`):
core tests run, the APK is built, and it is published as the **latest** release.

1. On the phone, open this repo's **Releases** page and tap `vyom-latest.apk`.
2. Allow installing from this source. If Play Protect blocks it, turn off Play Protect scanning for
   the install (Play Store → profile → Play Protect → settings), install, then turn it back on.
3. App info → ⋮ → **Allow restricted settings**, then Settings → Accessibility → Vyom → On.
4. Open Vyom, turn on the switch and follow the setup list on the Home screen (permissions,
   battery, wake word, offline brain, owner passkey, trusted people for SOS).
5. Optional, so Vyom comes back by herself after payment apps: Safety › Payment and bank apps ›
   allow Usage access, then once from a computer with USB debugging on:
   `adb shell pm grant app.voiceagent android.permission.WRITE_SECURE_SETTINGS`

To build locally instead: open the folder in Android Studio and press Run, or run
`./gradlew :core:test :app:assembleDebug`.

## Project layout

```
core/   Pure Kotlin, no Android, unit-tested: CommandRouter (English/Hinglish/Hindi → command),
        Transliterator (Devanagari → Hinglish), Phonetic (sound-alike names), WakeMatcher (wake and
        SOS phrases), Care (crisis words), TaskSplitter (multi-step tasks), IntentPredictor,
        Lang + Replies (English/Hindi replies), FeatureFlag, Situation (when to step aside, which
        apps are payment apps).
app/    Android app: ui (tabs, orb, theme), voice (VoiceLoop), audio (Listener), wake (wake word),
        action (CommandExecutor), brain (on-device LLM, model download, planner), camera (text
        reading, scene description), safety (SOS), memory (companion memory), skills (contacts,
        files, WhatsApp), situation (calls, recordings, battery), settings (switches, owner
        passkey), service (assistant, phone control,
        notifications, Quick Settings tile), overlay (task orb, numbers, screen curtain), output.
docs/   ARCHITECTURE, FEATURE_FLAGS, ROADMAP, SECURITY.
```

## Rules for every change

- Every change gets a line in `CHANGELOG.md`.
- Every new feature gets a switch in `FeatureFlag` (marked coming soon until it is built).
- Personal data never leaves the phone; see `docs/SECURITY.md`.
- `main` must always build: check the Actions tab after each push.
