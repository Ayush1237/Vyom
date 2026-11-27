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
9. **Honest AI.** The assistant says it is an AI when asked.
10. `allowBackup` is off so phone backups cannot copy the assistant's data.
11. **Internet** is used only to download the offline brain model (from Hugging Face). The brain
    itself runs on the phone; questions and answers never leave it.
12. **All files access** is used only to find a file the user names and share it with the app
    they choose (WhatsApp). Files are never uploaded anywhere by this app.
