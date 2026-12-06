# fMessage: release history and update.md roadmap

## Done
- 2.0: real notifications via a foreground service, working settings, SQL v7.
- 2.1: 21 fonts with picker (Google Sans Flex default), new bubbles, email registration/login with code confirmation (SQL v8), "also @username" display.
- 2.2: fThemes, five designs (Standard, Glass, Dark Neon, Social, Premium Minimal). Settings -> Design. AMOLED, accents and dynamic colors apply to Standard only.

## Supabase dashboard steps for 2.1
- Auth -> Email: Confirm email ON.
- Edit the Confirm signup and Change Email Address templates to include {{ .Token }}.
- Disable Secure email change.
- The built-in SMTP allows about 2 letters per hour: set up a custom SMTP.

## Staged plan for update.md (not started)
1. Five-section navigation (Chats, Overview, Gifts, Games, Profile).
2. Groups, channels, communities.
3. Stickers, stories, games.
4. Sync and device keys.
5. E2EE (libsignal) and encrypted media.
6. Voice messages.
7. Calls (needs a TURN server, conflicts with the zero budget).
8. fMotion.
9. Tests.

Deferred: FCM (needs Firebase and a server function), English translation, DataStore/Room (the app uses SharedPreferences).

Note: task.md and CLAUDE.md still describe 1.9 and must be updated.
