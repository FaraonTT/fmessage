# fMessage: release history and update.md roadmap

## Done
- 2.0: real notifications via a foreground service, working settings, SQL v7.
- 2.1: 21 fonts with picker (Google Sans Flex default), new bubbles, email registration/login with code confirmation (SQL v8), "also @username" display.
- 2.2: fThemes, five designs (Standard, Glass, Dark Neon, Social, Premium Minimal). Settings -> Design. AMOLED, accents and dynamic colors apply to Standard only.
- 2.3: five-section bottom navigation (Chats, Overview, Gifts, Games, Profile), per update.md §3. Gifts is now a real tab (GiftsContent, shared with the old GiftsPage). Overview and Games are "coming soon" stubs: fStories and fGames are not implemented yet, so no fake buttons were added for them. Settings and the Admin panel moved from bottom tabs to pages opened from Profile (Profile -> gear icon / Admin section inside Settings for void_fworld).

## Supabase dashboard steps for 2.1
- Auth -> Email: Confirm email ON.
- Edit the Confirm signup and Change Email Address templates to include {{ .Token }}.
- Disable Secure email change.
- The built-in SMTP allows about 2 letters per hour: set up a custom SMTP.

## Staged plan for update.md (not started)
1. ~~Five-section navigation (Chats, Overview, Gifts, Games, Profile).~~ Done in 2.3 (navigation shell only; Overview/Games content below).
2. Groups, channels, communities.
3. Stickers, stories (fills the Overview tab), games (fills the Games tab).
4. Sync and device keys.
5. E2EE (libsignal) and encrypted media.
6. Voice messages.
7. Calls (needs a TURN server, conflicts with the zero budget).
8. fMotion.
9. Tests.

Deferred: FCM (needs Firebase and a server function), English translation, DataStore/Room (the app uses SharedPreferences).

Note: task.md and CLAUDE.md still describe 1.9 in the "Configs" section snapshot and must be updated (the rest of CLAUDE.md is current).
