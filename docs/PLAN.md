# Frequency rebuild plan

_Last updated: 2 December 2026_

## Summary

Frequency is rebuilt from scratch as a new Android app, `com.daveans.frequency`, in this repository. It keeps what people actually used in the old fork (YouTube Music streaming, a solid player, a library, downloads and lyrics), adds **song comments** tied to moments in a track, and uses the **Stack** look in light and dark. No code is written until the plan is approved.

## Feature map

Every feature the app should have, where a person finds it, and the phase that builds it.

| Area | Feature | Where it lives | Phase |
|---|---|---|---|
| Playback | Stream from YouTube Music, gapless, background play | Player, mini player in the dock | 1 |
| Playback | Notification, lock screen, Bluetooth and headset buttons | System | 1 |
| Playback | Play / pause, next, previous, seek, swipe the cover to skip | Player | 1 |
| Playback | Shuffle, repeat, reorder and remove in the queue | Player › Up next | 1 |
| Playback | Autoplay similar songs when the queue ends | Player › Up next (toggle) | 2 |
| Playback | Like a song | Player title row, song options | 1 |
| Playback | Audio output (phone, Bluetooth) | Player top bar | 1 |
| Playback | Sleep timer (minutes or end of song) | Player › More | 3 |
| Playback | Start radio from a song or artist | Song options, artist page | 2 |
| Playback | Streaming method: automatic fallback across several YouTube clients, or pick one; optional Piped proxy | Settings › Playback and audio, playback error banner | 1 (proxy: 3) |
| Audio | Quality on Wi-Fi and mobile data, normalize volume, skip silence, crossfade, gapless, equalizer | Settings › Playback and audio | 3 |
| Lyrics | Synced lyrics, tap a line to jump there | Player › Lyrics | 3 |
| Discovery | Home feed: mood chips, Daily Mix, Jump back in, New releases | Home | 2 |
| Discovery | Search with recent searches, suggestions and filtered results | Search tab | 1 |
| Discovery | Browse by mood and genre | Search tab (empty state) | 2 |
| Discovery | Album, artist and playlist pages | Anywhere a name is tapped | 2 |
| Library | Liked songs, playlists, saved albums and artists | Library tab | 2 |
| Library | Create, rename, reorder and delete playlists; add to playlist | Library, song options | 2 |
| Library | Listening history, clear or pause it | Account menu › History, Settings › Privacy | 2 |
| Library | Sync likes and playlists with a YouTube Music account (optional) | Settings › Accounts | 4 |
| Offline | Download songs, albums and playlists | Song options, album and playlist pages | 3 |
| Offline | Downloaded filter, storage used, storage limit, Wi-Fi only, auto-download likes | Library, Settings › Downloads and storage | 3 |
| Social | Timestamped comments: read, post, like, reply, report, block, delete your own | Player › Comments | 4 |
| Social | Comment dots on the seek bar (can be turned off) | Player, Settings › Comments | 4 |
| Social | Your profile: name, photo, your comments, blocked people | Account menu › Your profile | 4 |
| Social | Reply and like notifications (in-app inbox; optional push later) | Account menu › Notifications | 4 |
| Social | Share a song or playlist link | Song options, playlist page | 2 |
| Account | Frequency account (for comments and backup), sign out, delete account (in the app and on the web) | Account menu, Settings › Accounts | 4 |
| Settings | Theme: system, light or dark; tint the player from the cover | Account menu (quick switch), Settings › Appearance | 0 |
| Settings | App language, content country | Settings › Appearance | 3 |
| Settings | Backup and restore; import from the old Frequency app | Settings › Backup | 3 |
| Settings | About: version, open-source licences, source code, terms, privacy policy | Settings › About | 0 |
| Later | Android Auto, home screen widget, Last.fm, Chromecast, push notifications | Settings › Connected apps | 5 |

**Dropped from the old app:** JioSaavn 320 kbps matching, Musixmatch lyrics and the Kizzy Discord status (their licences forbid reuse in a fork), the committed signing key, ViVi-hosted pages, and Listen Together on ViVi's servers.

## Phases

| Phase | Length (approx.) | What gets built | Result |
|---|---|---|---|
| 0 · Foundation | 1 week | Modules, design tokens and core components (light and dark), Room and DataStore setup, CI, new signing key kept out of git, GPL notice and credits | An empty app that builds and looks right |
| 1 · Play music | 2 weeks | Search, stream links, player service, full player, mini player, queue, notification, cache | Search a song and listen with the screen off |
| 2 · Browse and library | 2 weeks | Home feed, album / artist / playlist pages, likes, playlists, history, autoplay, share | A full everyday music app |
| 3 · Offline and lyrics | 2 weeks | Downloads, storage limits, synced lyrics, audio settings, crossfade, sleep timer, backup file, import from the old app | Works offline |
| 4 · Comments and accounts | 3 weeks | Supabase project, sign-in, comments, likes, replies, report and block, moderation page, account deletion, YouTube Music sync, Frequency backup | The social layer |
| 4b · Polish and release | 1 week | Baseline Profiles, performance checks against budgets, accessibility pass, Supabase Pro, GitHub Pages site (privacy policy, terms, account deletion) | First public release |
| 5 · Extras | as wanted | Android Auto, widget, Last.fm, push notifications | |

Times assume steady part-time work and can shift.

**Performance budgets** (mid-range phone): cold start under 1.2 s, under about 150 MB RAM while playing in the background, no dropped frames when scrolling the home feed.

## Decisions so far

- Design: Stack, with light and dark modes. No radio or "MHz" ideas.
- App id: `com.daveans.frequency`.
- Repository: this new `frequency` repo; the old one is renamed `frequency-legacy`.
- Comments are part of the app, backed by Supabase.
- Reply notifications: in-app inbox at launch; optional push later, off by default.
- Listening history: kept by YouTube Music when connected; included in Frequency backup only for people not signed in to YouTube Music.

## Safeguards added after review

A review of the plan on 2 December 2026 closed these gaps (details in [ARCHITECTURE.md](ARCHITECTURE.md)):

- No proprietary libraries: Google sign-in through the browser and UnifiedPush instead of Firebase, so the app can go on IzzyOnDroid / F-Droid.
- Comments can only be written through server functions with rate limits; row-level security on every table, checked in CI; the server key never leaves the server.
- Abuse: CAPTCHA at sign-up, limits for new accounts, reports only count from accounts older than 7 days, no photo uploads at launch, age 13+ to comment.
- Supabase free projects pause after a week without use, so Pro is planned from the first public release.
- Edge cases: expiring stream links, removed songs, expired YouTube Music sign-in, phone clock errors, Android 13–15 background rules.
- Early warning: saved-response tests and a daily CI check that playback still works.
- Licence: LICENSE and NOTICE with original authors in phase 0.
- Moving from the old app: new app id, so people import their library with a backup file.

## Still open

- **Where to publish.** Google Play removes apps that stream or download from YouTube, so GitHub Releases plus IzzyOnDroid is recommended. David will decide later.
- Whether reading comments needs an account (proposed: no; posting, liking and replying do).
- Screens still to design: see the list at the end of [DESIGN.md](DESIGN.md).
- Whether to use Supabase Pro (about $25 a month) from the first public release, as recommended.
- Check whether Ghana's Data Protection Act requires registering with the Data Protection Commission before comments go live.
- **The name.** Checked on 2 December 2026: no YouTube Music client uses "Frequency", but an iOS app "Frequency – Streaming Radio" exists, many Android "Frequency Sound Generator" apps exist, and "Frequency" trademarks are registered in the US by other companies. A free, non-commercial open-source app is a low risk, but the name is generic and hard to find in search. Options: keep "Frequency", use a more distinctive store name such as "Frequency Music", or pick a new name.
- **Backend provider.** Supabase is the recommendation (SQL database, sign-in, security rules, open source, can be self-hosted, no closed-source library in the app). Alternatives: PocketBase on a small server you run yourself (about $5 a month, more upkeep) or Firebase (closed-source library, blocks IzzyOnDroid / F-Droid).
