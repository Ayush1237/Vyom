# Security and privacy rules

These apply to every change.

1. **Personal data stays on the phone.** Contacts, messages, photos, recordings, location history,
   voice and companion memory are never sent to any server or cloud AI.
2. **Online only for public questions**, with names and numbers removed first, and only when
   Online boost is on and Strict offline is off. The user is told when something goes online.
3. **Least privilege.** Each sensitive permission belongs to one feature switch; switch off = not used.
4. **Accessibility power is ours alone.** `PhoneControlService` only acts on commands from this app.
   Password fields are never read aloud in public.
5. **Never automate money secrets.** No typing of UPI PINs, card numbers or payment OTPs.
6. **Encrypted storage** for memory and secrets, keys in the Android Keystore (from M4/M5).
7. **Signed updates.** Model, language and app-fix packs are signature-checked; failures roll back.
8. **Release builds** are shrunk and obfuscated; no analytics or ad SDKs; no secrets in the repo.
9. **Honest AI.** Vyom says she is an AI when asked.
10. `allowBackup` is off so phone backups cannot copy the assistant's data.
11. **Internet** is used only to download the offline brain model (from Hugging Face) and the wake
    word model (from alphacephei.com). Both run on the phone; questions, answers and audio never leave it.
12. **All files access** is used only to find a file the user names and share it with the app
    they choose (WhatsApp). Files are never uploaded anywhere by this app.
13. **Wake word** listening is done entirely on the phone. Audio is not recorded or stored; only the
    words it hears are checked against the wake and SOS phrases, then dropped.
14. **Owner passkey** protects wake words, SOS code words and trusted people. Only a salted,
    many-times-hashed (SHA-256) value is stored; unlocking lasts until the user leaves the app.
15. **SOS** sends an SMS only to the trusted people the owner picked, only when an SOS phrase is said,
    and stops when the owner says "I am safe". Location is read only during an SOS.
16. **Companion memory** keeps only what the user explicitly asks Vyom to remember, on the phone; every
    memory can be deleted from the Wake & SOS tab or by voice ("…bhool jao").
17. **Crisis care.** If someone sounds like they may hurt themselves, Vyom always answers with care and
    the free Tele-MANAS helpline (14416), even without the offline brain.
18. **Camera** pictures for reading or describing are processed on the phone and deleted right after.
19. **Payment and bank apps.** Vyom never tries to hide from the checks these apps make. She switches
    her phone control off while one is open and on again afterwards. Switching it back on by herself
    uses WRITE_SECURE_SETTINGS, which only the owner can grant (once, with adb); it is used for nothing
    else. Usage access is used only to see which app is on screen while she waits, never stored.
20. **Problem report** keeps crash locations only (no messages, contacts, audio or screen text), on the
    phone; it leaves the phone only if the owner shares it.
