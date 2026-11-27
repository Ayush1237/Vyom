# Assistant (name to be decided)

An offline-first voice assistant that controls the whole Android phone. Built first for blind and
low-vision users, later for everyone. Target phone: iQOO Neo 10R (12 GB / 256 GB, Android 16).

## Status

**Version 0.2.0-m1: milestones M0 and M1.**

**M1 – voice:** hold volume-down (or tap Talk in the notification, the Quick Settings tile or the
app) and speak. She hears you on-device, guesses while you talk, answers right after you stop,
keeps listening briefly for a follow-up, and stops talking when you interrupt. Pick her female
voice under "Her voice". The wake word arrives in M1b once her name is chosen.

**M0 – foundation:**

- A master switch that starts the assistant's background service ("Assistant is on" notification).
- Every feature switch from the plan, grouped (Voice, Phone control, Brain, Safety, Companion,
  Languages, Privacy). Features waiting for approval are off and marked.
- A **type-to-test box**: type commands like `torch on`, `Rahul ko call karo`, `5 minute ka timer`,
  `go back`, `read the screen`, `mood sensing off`, and the assistant does them and replies.
- **Silent mode**: with volume at zero or the phone on silent, replies are shown and buzzed, not spoken.
- Phone control through the Accessibility service: back, home, recents, notifications, lock,
  screenshot, tap by name, scroll, read the screen.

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
core/   Pure Kotlin, no Android: CommandRouter (English/Hinglish/Hindi → command),
        IntentPredictor (guesses intent while you speak), FeatureFlag (every switch). Unit-tested.
app/    Android app: settings and voice screens, AssistantService (background), VoiceLoop,
        Listener (on-device speech), PhoneControlService (Accessibility), CommandExecutor, Feedback.
docs/   ARCHITECTURE, FEATURE_FLAGS, ROADMAP, SECURITY.
```

## Rules for every change

- Every change gets a line in `CHANGELOG.md`.
- Every new feature gets a switch in `FeatureFlag` (off by default if it still needs approval).
- Personal data never leaves the phone; see `docs/SECURITY.md`.
- `main` must always build: check the Actions tab after each push.
