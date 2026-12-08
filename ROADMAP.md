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
- 2.8: stickers, SQL v13 (supabase/v13_stickers.sql). Emoji stickers (a message of 1-3 emoji is drawn large without a bubble) and picture packs (PNG up to 512 px in the profile-media bucket, files named sticker-*). Packs are created and installed by address only through RPC (sticker_pack_create, sticker_add, sticker_pack_install). Sticker button and bottom panel in the chat.
- 2.9: fStars, gifts and fPremium, SQL v14 (supabase/v14_premium_stars.sql).
  - fStars: send any amount to any user (stars_send, from the fStars page or from another user's profile; the sender's balance is debited, a message "★ N fStars" appears in the chat). Buy fPremium with stars (buy_premium, plans in the premium_plans table: 1 month 299, 3 months 599, 6 months 899, 1 year 1500; a purchase extends from the current end date).
  - Gifts: open a gift you own to sell it for 85% of its price (gift_sell), transfer it (gift_transfer, 5 per rolling 24 hours, unlimited with fPremium; shows up as a gift message in the chat) or delete it (gift_delete). The price paid is stored in user_gifts.price; a gift survives the deletion of its sender's account (sender_id is now on delete set null).
  - fPremium has 17 perks. Existing: address, working hours, gold ring and badge, Exclusive Edition icon, 4 accounts (checked in the app only). New: 10% gift discount, unlimited gift transfers, daily bonus +3 stars every 24 hours, 30 groups/channels instead of 10, 100 stories per day instead of 30, stories live 48 hours, anonymous story views (user_settings.ghost_story_views), hidden gifts (user_settings.hide_gifts), 30 sticker packs instead of 10, 120 stickers per pack instead of 60, 100 installed packs instead of 30, support tickets marked with a star. All new perks are enforced on the server and apply only while the subscription is active.
  - Pages fPremium and fStars moved to Premium.kt (PremiumScreen, StarsScreen, SendStarsDialog, FinanceHost) and are routed in MainActivity (page:premium, page:stars). The old PremiumPage and StarsPage in SettingsScreen.kt are no longer used and can be deleted.
  - Gifts.kt: GiftDetailDialog got the sell/transfer/delete actions; GiftState hides gifts that were sold, transferred or deleted from every grid at once.
  - Tunable numbers: plan prices in premium_plans; the daily bonus (3) is in claim_daily_bonus and DAILY_BONUS in Premium.kt; limits are in create_chat, story_create, sticker_* and gift_transfer.
  - Not done: premium fonts/accents/designs, emoji status, longer "About", pinned chats (not part of this release).

## Supabase dashboard
- Auth -> Providers -> Email: Confirm email = OFF (needed since 2.4).
- Run in the SQL Editor in order: supabase/v10_groups.sql (2.5), v11_games.sql (2.6), v12_stories.sql (2.7), v13_stickers.sql (2.8), v14_premium_stars.sql (2.9). Run the SQL before installing the APK.

## Build status
- Latest successful release seen before 2.9: build-36 (2.8). Check Actions after each release; compile errors so far were all missing imports. 2.9 has not been compiled locally.

## Staged plan for update.md
1. ~~Five-section navigation.~~ Done in 2.3-2.4.
2. Groups, channels, communities: groups and channels (text) done in 2.5; communities, members, invites, media and notifications remain.
3. Stickers, stories, games: games (2.6), stories (2.7) and stickers (2.8) done.
4. Sync and device keys.
5. E2EE (libsignal) and encrypted media.
6. Voice messages.
7. Calls (needs a TURN server, conflicts with the zero budget).
8. fMotion.
9. Tests.

Deferred: FCM (needs Firebase and a server function), English translation, DataStore/Room (the app uses SharedPreferences), server-side check of the account limit, background notifications for non-active accounts.

Note: the "Configs" section snapshot in CLAUDE.md is older than the code; the files themselves are the source of truth.
