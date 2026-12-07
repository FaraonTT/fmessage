# fMessage: release history and update.md roadmap

## Done
- 2.0: real notifications via a foreground service, working settings, SQL v7.
- 2.1: 21 fonts with picker (Google Sans Flex default), new bubbles, email registration/login with code confirmation (SQL v8), "also @username" display.
- 2.2: fThemes, five designs (Standard, Glass, Dark Neon, Social, Premium Minimal). Settings -> Design. AMOLED, accents and dynamic colors apply to Standard only.
- 2.3: bottom navigation reworked toward update.md §3. Overview and Games are "coming soon" stubs (NavStubs.kt): fStories and fGames are not implemented yet, so no fake buttons were added for them.
- 2.4: dock bar is Chats, Overview, Games, Profile, Settings (Gifts live in Settings and in the Profile "Shop" button; Admin panel is a page opened from Settings for void_fworld). Login and registration are by nick and password only (service email nick@fmessage.app; email UI hidden, email methods stay in Api.kt). Several accounts on one device: 3, or 4 with fPremium (checked in the app only); switching via AccountBar above Settings; logout removes the active account and switches to the next. Notifications work for the active account only.
- 2.5: groups and channels (text only), SQL v10 (supabase/v10_groups.sql). Strip above the Chats list (GroupsStrip): create a group or channel, join by address (slug), open mine. Group: every member writes; channel: only the owner writes. Owner can delete, others can leave. Messages are polled every 3 seconds. Not done yet: invites/links, member list, roles beyond owner, media, unread counters, notifications for groups, communities.

## Supabase dashboard
- Auth -> Providers -> Email: Confirm email = OFF (needed since 2.4: nick-only sign-up uses a service address that cannot receive mail, and v8 deletes unconfirmed accounts after 3 hours).
- Run supabase/v10_groups.sql in the SQL Editor for 2.5.
- (2.1 steps for email confirmation templates and custom SMTP are only needed again if email registration returns.)

## Staged plan for update.md
1. ~~Five-section navigation.~~ Done in 2.3-2.4 (navigation shell only; Overview/Games content below).
2. Groups, channels, communities: groups and channels (text) done in 2.5; communities, members, invites, media and notifications remain.
3. Stickers, stories (fills the Overview tab), games (fills the Games tab).
4. Sync and device keys.
5. E2EE (libsignal) and encrypted media.
6. Voice messages.
7. Calls (needs a TURN server, conflicts with the zero budget).
8. fMotion.
9. Tests.

Deferred: FCM (needs Firebase and a server function), English translation, DataStore/Room (the app uses SharedPreferences), server-side check of the account limit, background notifications for non-active accounts.

Note: the "Configs" section snapshot in CLAUDE.md is older than the code; the files themselves are the source of truth.
