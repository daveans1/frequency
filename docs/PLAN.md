# Frequency rebuild plan

_Last updated: 2 December 2026_

## Summary

Frequency is rebuilt from scratch as a new Android app, `com.daveans.frequency`, in this repository. It keeps what people actually used in the old fork (YouTube Music streaming, a solid player, a library, downloads and lyrics), shows **each song's YouTube comments** with the moments people mention marked on the seek bar, needs no server or account of its own, and uses the **Stack** look in light and dark. The plan was approved on 2 December 2026 and phase 0 is being built.

## Feature map

Every feature the app should have, where a person finds it, and the phase that builds it.

| Area | Feature | Where it lives | Phase |
|---|---|---|---|
| Playback | Stream audio from YouTube Music (audio only, no video player), gapless, background play | Player, mini player in the dock | 1 |
| Playback | Music videos are swapped for their studio song version when one exists; option to hide video-only results | Everywhere; Settings › Playback and audio | 1 |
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
| Social | Read the playing song's YouTube comments: Top, Newest, By time, replies, tap a time to jump there; switch to the music video's comments when one is linked | Player › Comments | 2 |
| Social | Comment dots on the seek bar from comments that mention a time (can be turned off) | Player, Settings › Comments and privacy | 2 |
| Social | Post, reply, like and delete your own comments on YouTube (needs YouTube Music sign-in); "At 2:21" toggle | Player › Comments | 4 |
| Social | Report a comment to YouTube; hide a person's comments on this phone | Comment options, Settings › Comments and privacy | 2 (report signed in: 4) |
| Social | Share a song or playlist link | Song options, playlist page | 2 |
| Account | YouTube Music sign-in (sync your library, post comments), sign out. No Frequency account | Account menu, Settings › Accounts | 4 |
| Settings | Theme: system, light or dark; tint the player from the cover | Account menu (quick switch), Settings › Appearance | 0 |
| Settings | App language, content country | Settings › Appearance | 3 |
| Settings | Backup file saved to any folder or cloud app (Google Drive, Nextcloud…), weekly automatic backup, restore; import from the old Frequency app | Settings › Backup | 3 (automatic: 4) |
| Settings | About: version, open-source licences, source code, terms, privacy policy | Settings › About | 0 |
| Settings | About extras: the GitHub repository, report a bug (opens a new GitHub issue with the app version filled in), what's new in this version, the developer's GitHub profile | Settings › About | 4b |
| Settings | App updates: check for updates now, automatic daily check (can be turned off), a banner with Update that downloads the new APK from GitHub Releases and opens Android's installer | Settings › About, Home banner | 4b |
| Later | Android Auto, home screen widget, Last.fm, Chromecast, a Replies view from YouTube's notifications | Settings › Connected apps | 5 |

**Dropped from the old app:** JioSaavn 320 kbps matching, Musixmatch lyrics and the Kizzy Discord status (their licences forbid reuse in a fork), the committed signing key, ViVi-hosted pages, and Listen Together on ViVi's servers.

## Phases

| Phase | Length (approx.) | What gets built | Result |
|---|---|---|---|
| 0 · Foundation | 1 week | Modules, design tokens and core components (light and dark), Room and DataStore setup, CI, new signing key kept out of git, GPL notice and credits | An empty app that builds and looks right |
| 1 · Play music | 2 weeks | Search, stream links, player service, full player, mini player, queue, notification, cache | Search a song and listen with the screen off |
| 2 · Browse and library | 2 weeks | Home feed, album / artist / playlist pages, likes, playlists, history, autoplay, share, reading YouTube comments with seek-bar dots | A full everyday music app |
| 3 · Offline and lyrics | 2 weeks | Downloads, storage limits, synced lyrics, audio settings, crossfade, sleep timer, backup file, import from the old app | Works offline |
| 4 · Sign-in and posting | 2 weeks | YouTube Music sign-in and two-way sync, posting / replying / liking comments, automatic backup to a folder | Your library everywhere, and your own comments |
| 4b · Polish and release | 1 week | Baseline Profiles, performance checks against budgets, accessibility pass, GitHub Pages site (privacy policy, terms, remote config), in-app updates from GitHub Releases, About extras | First public release |
| 5 · Extras | as wanted | Android Auto, widget, Last.fm, Replies view | |

Times assume steady part-time work and can shift.

**Performance budgets** (mid-range phone): cold start under 1.2 s, under about 150 MB RAM while playing in the background, no dropped frames when scrolling the home feed.

## Decisions so far

- Design: Stack, with light and dark modes. No radio or "MHz" ideas.
- App id: `com.daveans.frequency`.
- Name: **Frequency**, kept (2 December 2026). A check found no YouTube Music client with that name; other apps and US trademarks use the word, which is a low risk for a free, non-commercial open-source app. If a store listing needs to stand out, "Frequency Music" can be used as the listing title without renaming the app.
- Audio only (2 December 2026): no video playback anywhere; a music video is swapped for its studio song version when one exists, and video-only tracks play as audio; downloads are audio.
- Repository: this new `frequency` repo; the old one is renamed `frequency-legacy`.
- Comments come from YouTube (2 December 2026): each song's own YouTube comments, readable without any account; posting, replying and liking use the YouTube Music sign-in and appear publicly on YouTube. This replaces the earlier Supabase plan.
- No Frequency server and no Frequency account. Backup is a file; the remote config is a static file on GitHub Pages.
- Reply notifications come from YouTube itself; Frequency runs nothing in the background for them.
- Listening history: kept by YouTube Music when connected; included in the backup file only for people not signed in to YouTube Music.

## Safeguards added after review

A review of the plan on 2 December 2026 closed these gaps (details in [ARCHITECTURE.md](ARCHITECTURE.md)):

- No proprietary libraries (no Firebase, no Play Services), so the app can go on IzzyOnDroid / F-Droid.
- Comments: posting is limited to one comment every 30 seconds, says it is public on YouTube, and can be switched off remotely if YouTube changes it; reading keeps working without an account.
- Edge cases: expiring stream links, removed songs, expired YouTube Music sign-in, comments turned off, Android 13–15 background rules.
- Early warning: saved-response tests and a daily CI check that playback and comments still work.
- Licence: LICENSE and NOTICE with original authors in phase 0.
- Moving from the old app: new app id, so people import their library with a backup file.

## Still open

- **Community and donate links (before phase 4b).** David may add a Telegram group and a donate link to About. Ask him for them when 4b starts. Keep them in the remote config so they can change without an app update.
- **Where to publish.** Google Play removes apps that stream or download from YouTube, so GitHub Releases plus IzzyOnDroid is recommended. David will decide later.
- Remaining design work (large text, loading placeholders, a few banners): see the end of [DESIGN.md](DESIGN.md).
