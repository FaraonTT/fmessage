# fMessage: release history and update.md roadmap

## Done
- 2.0: real notifications via a foreground service, working settings, SQL v7.
- 2.1: 21 fonts with picker (Google Sans Flex default), new bubbles, email registration/login with code confirmation (SQL v8), "also @username" display.
- 2.2: fThemes, five designs (Standard, Glass, Dark Neon, Social, Premium Minimal). Settings -> Design. AMOLED, accents and dynamic colors apply to Standard only.
- 2.3: bottom navigation reworked toward update.md §3.
- 2.4: dock bar is Chats, Overview, Games, Profile, Settings (Gifts live in Settings and in the Profile "Shop" button; Admin panel is a page opened from Settings for void_fworld). Login and registration are by nick and password only (service email nick@fmessage.app; email UI hidden, email methods stay in Api.kt). Several accounts on one device: 3, or 4 with fPremium (checked in the app only); switching via AccountBar above Settings; logout removes the active account and switches to the next. Notifications work for the active account only.
- 2.5: groups and channels (text only), SQL v10. Strip above the Chats list (GroupsStrip): create a group or channel, join by address (slug), open mine. Group: every member writes; channel: only the owner writes. Owner can delete, others can leave. Polled every 3 seconds.
- 2.6: fGames, SQL v11. Tic-tac-toe with a friend (server-checked), Memory, Guess the word, Reaction, statistics, history, top-10 table per game.
- 2.7: fStories, SQL v12 (supabase/v12_stories.sql). The Overview tab is now the stories feed. Text stories (5 gradients) and photo stories (picked from the gallery, re-encoded to JPEG up to 1600 px, stored in the profile-media bucket). 24 hours of life, then they move to the author's archive. Audience: everyone, my chats (people with a personal conversation), only me; enforced by RLS. Viewer: tap right/left, auto advance every 5 seconds, 5 reactions (one per user), reply (sent as a normal personal message "Reply to story: ..."), view list with reactions for the author, delete. Not done: video stories, per-person audience lists, notifications about new stories, photo orientation from EXIF.

## Supabase dashboard
- Auth -> Providers -> Email: Confirm email = OFF (needed since 2.4).
- Run in the SQL Editor in order: supabase/v10_groups.sql (2.5), v11_games.sql (2.6), v12_stories.sql (2.7).

## Build status
- Latest successful release seen: build-33 (after 2.6 plus two manual import fixes by the owner: dp in NavStubs.kt, horizontalScroll in Games.kt). Check Actions after each release; compile errors so far were all missing imports.

## Staged plan for update.md
1. ~~Five-section navigation.~~ Done in 2.3-2.4.
2. Groups, channels, communities: groups and channels (text) done in 2.5; communities, members, invites, media and notifications remain.
3. Stickers, stories, games: games (2.6) and stories (2.7) done; stickers remain.
4. Sync and device keys.
5. E2EE (libsignal) and encrypted media.
6. Voice messages.
7. Calls (needs a TURN server, conflicts with the zero budget).
8. fMotion.
9. Tests.

Deferred: FCM (needs Firebase and a server function), English translation, DataStore/Room (the app uses SharedPreferences), server-side check of the account limit, background notifications for non-active accounts.

Note: the "Configs" section snapshot in CLAUDE.md is older than the code; the files themselves are the source of truth.
