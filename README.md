# Assistant (name to be decided)

An offline-first voice assistant that controls the whole Android phone. Built first for blind and
low-vision users, later for everyone. Target phone: iQOO Neo 10R (12 GB / 256 GB, Android 16).

## Status

**Version 0.3.0.** Hold volume-down (or tap the orb) and speak in Hindi, Hinglish or English.

- Phone control: apps, back/home/lock, tap by name, "numbers dikhao" + "tap 7", scroll, type, read screen.
- Calls, SMS, WhatsApp chats, files and messages; alarms, timers, torch, volume, Do Not Disturb.
- Multi-step tasks narrated step by step, with a floating animated orb; "bina bole kaam karo" to work silently.
- Offline brain (on-device LLM) for questions and planning longer tasks.
- Reads notifications aloud. Silent mode when the phone is muted.
- Every feature has a switch in Settings (see `docs/FEATURE_FLAGS.md`).

Next: Shizuku power mode and in-app updates, camera reading and scene description, safety
(SOS, voice unlock, watch alert), companion mode, photo and recording sorting.

## Install on the phone

Every push to `main` is built in the cloud by GitHub Actions (`.github/workflows/build.yml`):
core tests run, the APK is built, and it is published as the **latest** release.

1. On the phone, open this repo's **Releases** page and tap `assistant-latest.apk`.
2. Allow installing from this source; if Play Protect warns, choose **More details → Install anyway**.
3. App info → ⋮ → **Allow restricted settings**, then Settings → Accessibility → Assistant → On.
4. Open the app, turn on the master switch and allow the permissions.

To build locally instead: open the folder in Android Studio and press Run, or run
`./gradlew :core:test :app:assembleDebug`.

## Project layout

```
core/   Pure Kotlin, no Android, unit-tested: CommandRouter (English/Hinglish/Hindi → command),
        Transliterator (Devanagari → Hinglish), Phonetic (sound-alike names), TaskSplitter
        (multi-step tasks), IntentPredictor, Lang + Replies (English/Hindi replies), FeatureFlag.
app/    Android app: ui (tabs, orb), voice (VoiceLoop), audio (Listener), action (CommandExecutor),
        brain (on-device LLM, model download, planner), skills (contacts, files, WhatsApp),
        service (assistant, phone control, notifications, Quick Settings tile), overlay, output.
docs/   ARCHITECTURE, FEATURE_FLAGS, ROADMAP, SECURITY.
```

## Rules for every change

- Every change gets a line in `CHANGELOG.md`.
- Every new feature gets a switch in `FeatureFlag` (off by default if it still needs approval).
- Personal data never leaves the phone; see `docs/SECURITY.md`.
- `main` must always build: check the Actions tab after each push.
