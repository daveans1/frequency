# Backend and architecture

_Last updated: 2 December 2026_

Almost everything runs on the phone: finding songs, streaming, caching, downloads, the library and settings. One small cloud service (Supabase) handles only what has to be shared between people or devices: Frequency accounts, comments, and optional backup of your library and settings. No server sits between the app and the audio, which keeps it free to run, fast, and private.

## 1. How the app is put together

The app is split into small modules with one job each, so a bug or a YouTube change stays contained and the app only loads what a screen needs.

| Module | Job |
|---|---|
| `core:model` | Plain data types: Song, Album, Artist, Playlist, Comment |
| `core:innertube` | Talks to YouTube Music: search, home feed, pages, stream links, likes, playlists |
| `core:player` | The playback service: one Media3 player, queue, media notification |
| `core:download` | Offline downloads and storage limits |
| `core:database` | Room database: library, history, queue, downloads, lyrics cache, sync outbox |
| `core:datastore` | Settings |
| `core:sync` | Two-way sync with YouTube Music and with the Frequency account |
| `core:cloud` | Supabase client: sign-in, comments, notifications, backup |
| `core:design` | Colours, type, shared components (light and dark) |
| `feature:*` | One per area: home, search, library, player, comments, account, settings |

**Data flow:** every screen reads one state object from its ViewModel. The ViewModel asks a repository, and repositories read from the local database first and refresh from the network in the background. Screens open instantly, work offline, and the network never gets in the way of scrolling.

## 2. Playback

**Player service.** One Media3 ExoPlayer inside a `MediaLibraryService` (the same service later powers Android Auto). It owns the queue, audio focus, "headphones unplugged" pause, the media notification, lock screen, Bluetooth and headset buttons. The UI only sends commands to it, so music keeps playing when the screens are closed and their memory is freed.

**Getting the stream.** The app asks YouTube Music's internal API ("InnerTube") for the song's audio formats right before playing, never earlier, because stream links expire after about 6 hours.

| Option | Pros | Cons |
|---|---|---|
| Mobile client profiles (Android Music, iOS) | Direct links, no decoding step, fast | YouTube changes them a few times a year |
| Web client + signature decoding | Most complete formats | Needs JavaScript decoding of signatures; heavier |
| NewPipe Extractor library (GPL-3.0) | Maintained by a large community; handles decoding | Bigger dependency; Java |

**What the old app did (checked in `frequency-legacy`):** it resolved streams with a fast main client (VISIONOS, which needs no "proof of origin" token), fetched login-dependent details (history, loudness) from WEB_REMIX, and on failure walked a fixed list of 11 fallback clients: WEB_REMIX, TV embedded, TV, Android Creator, iPadOS, iOS, Android, Web, Web Creator, and two Android VR versions. It used NewPipe Extractor to decode signatures and a WebView-based token generator (adapted from NewPipe) for clients that need a proof-of-origin token. Age-restricted songs started directly at the TV embedded and Web Creator clients. JioSaavn was a second source. There was no user setting; everything was automatic.

**The new fallback chain (keeps all of that, minus JioSaavn):**

1. **Last good client first.** The app remembers which client worked most recently and starts there, so a song usually starts in one request.
2. **Ordered client list from remote config.** The same kinds of clients as the old app, but the list and order live in the remote config file. When YouTube breaks one, it is moved down or removed for everyone within a day, with no app update.
3. **Health tracking.** A client that fails twice in a row is skipped for 30 minutes, so the app doesn't waste seconds retrying a dead one on every song.
4. **Special cases:** age-restricted songs go straight to the clients that can play them; private or uploaded songs go to the signed-in clients.
5. **Decoding and tokens:** NewPipe Extractor (GPL-3.0) decodes signatures; a WebView token generator (GPL-3.0, from NewPipe as in the old app) is used only for clients that need it, and only while needed.
6. **Optional proxy (off by default):** a Piped instance chosen by the person. It streams through a third-party server, which helps when YouTube blocks a whole network or region, but it is slower and that server sees what you play, so it is opt-in with a clear note.
7. **Then an honest error** with "Try again" and "Report playback problem" (which saves a short log without personal data).

**Person-selectable options** in Settings › Playback and audio › **Streaming method**:
- **Automatic** (default and recommended): the chain above.
- **Choose a client:** pin one client from the list, for testing or when one is known to work best on your network.
- **Use a Piped proxy:** enter or pick an instance.
- **Try another method** button in the playback error banner, which jumps to the next client immediately.

All of this is clean to reuse: the old app's client list and NewPipe-based code are GPL-3.0. Only the JioSaavn code was off-limits. A freshly written JioSaavn source would not break that licence, but it would rely on JioSaavn's unofficial API, so it is left out unless David decides otherwise.

**Quality.** Opus about 160 kbps ("High") or AAC 128 kbps ("Normal"), chosen from the Wi-Fi and mobile data settings. "Auto" picks High on unmetered networks.

**Cache.** Media3's disk cache keeps recently played audio, so replays and seeking cost no data. Default 256 MB, adjustable, oldest removed first. The first 30 seconds of the next song in the queue are fetched in advance so skipping starts instantly.

**Audio features.**

- Normalize volume: YouTube sends a loudness value per song; the player adjusts gain to match. Costs nothing.
- Skip silence and gapless playback: built into ExoPlayer.
- Crossfade: not built into ExoPlayer; needs a second short-lived player during the fade. Optional setting, phase 3. Extra memory only for the seconds of the fade.
- Equalizer: open the phone's own equalizer for the player's audio session. Zero extra code and memory; a built-in one can come later.
- Sleep timer: a timer inside the service; "end of song" stops at the next transition.
- Autoplay similar songs: when the queue runs out, fetch the song's radio from YouTube Music and append it.
- The queue and position are saved whenever they change, so the app reopens where you left off.

**Lyrics.** LRCLIB (free, open lyrics database, no key) for synced lyrics, matched by title, artist, album and duration. YouTube Music's own plain lyrics as fallback. Results are cached locally.

## 3. Downloads

- Media3 `DownloadManager` and a foreground download service, resuming after a restart or network drop.
- Files go into the app's private storage: no storage permission needed, deleted with the app, not playable by other apps.
- The stream link is fetched fresh when each download starts.
- Cover art is saved next to each download so offline screens still show it.
- WorkManager rules: Wi-Fi only (setting), pause when storage or battery is low, a nightly job for "auto-download liked songs".
- A storage limit (default 5 GB) is checked before each download; Settings shows space used.

## 4. Local data and settings

- **Room tables:** songs, albums, artists, playlists and their songs, likes, listening history, search history, queue, downloads, lyrics cache, blocked people, sync outbox.
- **Settings:** Proto DataStore, a small typed file read once at start and watched for changes.
- **Images:** Coil with the memory cache capped at about 15% of app memory and a 100 MB disk cache, decoding each image at the size it is shown.
- **Backup file:** export and import one file (database plus settings) without any account. An importer reads the old Frequency backup so your library carries over.

## 5. Syncing

Two separate, optional kinds of sync.

**YouTube Music account (your library on YouTube)**

- Sign-in through a YouTube Music web page inside the app; the app keeps the session cookie, as the old app did. Trade-off: unofficial, and the cookie is a sensitive credential. It is encrypted with the Android Keystore and never leaves the phone.
- What syncs: likes, playlists and saved albums, both ways. Plays are reported so YouTube keeps your history and recommendations.
- When: pull on app start and every 12 hours in the background; local changes wait in the outbox and upload as soon as there is a connection.

**Frequency account (backup across your devices)**

- Opt-in "Back up to my Frequency account": settings, likes and local playlists stored in Supabase.
- **Listening history:** when YouTube Music is connected, history lives in YouTube Music and Frequency does not store it again. When you're not signed in to YouTube Music, history exists only on the phone, so the backup includes it (can be turned off).
- If YouTube Music is connected, YouTube stays the source of truth for the library and Frequency only backs up settings and local playlists, so two clouds never fight over the same data.
- Conflicts: each row has an `updated_at` time and the newest change wins. Deletions are kept as markers so they sync too.

## 6. Accounts and the comments server (Supabase)

**Why Supabase:** Postgres with sign-in, row-level security, small server functions and a free tier; open source, so it can be self-hosted later. Firebase is easier at first but locks you in and is harder to query.

**Sign-in:** Google sign-in through Supabase's browser sign-in (a Chrome Custom Tab), plus an email magic link. No passwords stored, and no Google Play Services library in the app, so the same build works on de-Googled phones and passes IzzyOnDroid / F-Droid checks. Sign-ups are protected by a CAPTCHA (Cloudflare Turnstile, supported by Supabase) and a per-IP sign-up limit. Commenting requires being 13 or older (asked once at sign-up).

**Tables:** `profiles` (username, avatar), `comments` (song id, user, text up to 300 characters, optional position in the song, parent for replies, like count, hidden flag), `comment_likes`, `reports`, `blocks`, `notifications`, and backup tables (`user_settings`, `user_likes`, `user_playlists`, `user_history`).

**Song identity:** the YouTube Music track id. The same song can exist as an album track and a music video, so both map to one canonical id where YouTube Music links them.

**Security rules (row-level security):**

- RLS is switched on for **every** table, deny-by-default. (Tables created with SQL start with RLS off; a CI check fails the build if any table lacks it.)
- Anyone can read visible comments. People can read and delete only their own private rows (backups, blocks, notifications).
- **Comments, likes and reports cannot be inserted directly** by the app; they only go in through the server functions below, so rate limits and filters can't be bypassed with the public key.
- Like counts are kept by a database trigger, never written by the app.
- The `service_role` key exists only in Edge Function secrets, never in the app or the repository.

**Server functions (Edge Functions)**

- `post_comment`: length check, basic word filter, link blocking, rate limit (about 5 per minute and 100 per day per account). New accounts (under 24 hours) are limited to 10 comments a day.
- `like_comment`, `report`: one per person per comment. A comment is hidden automatically after 3 reports from accounts older than 7 days, until reviewed, so a gang of fresh accounts can't silence people.
- `delete_account`: removes profile, comments, likes and backups, then the sign-in. Also reachable from a web page.

**Profiles:** usernames are unique, checked against a reserved and offensive-word list. Avatars start as initials or a choice of preset colours; no photo uploads at launch, which avoids having to moderate images.

**Moderation:** a simple admin page listing reported comments with Keep or Remove, plus suspending an account. Blocking someone hides their comments from you on the server side, not only in the app.

**Notifications:** the app never runs in the background to check for replies. At launch, an in-app inbox refreshes only when you open the app. Later (phase 5), optional push, off by default, through **UnifiedPush** (open standard; uses a distributor app such as ntfy, or Google's push via a small bridge where available). Like Google's push, it keeps no extra connection of Frequency's own, so it adds no background work. Firebase Cloud Messaging is avoided because its library is not open source and would block IzzyOnDroid / F-Droid.

**Cost:** the free tier (500 MB database, 50,000 monthly users) covers development. **Free projects are paused after 7 days without activity**, which would take comments offline, so the plan is to move to Pro (about $25 a month) at the first public release.

## 7. Distribution

Google Play removes apps that stream or download from YouTube outside its official player, so publishing there is likely to fail. Recommended: GitHub Releases and IzzyOnDroid (an F-Droid repository), with an in-app "new version available" check against GitHub's releases API. Android itself refuses an update signed with a different key, so a tampered APK can't replace the app. Reporting, blocking and account deletion stay in either way. _Decision pending._

**No proprietary libraries** (no Firebase, no Google Play Services sign-in, no closed analytics), so the app qualifies for IzzyOnDroid / F-Droid and runs on phones without Google services.

**Moving from the old app:** the app id changes to `com.daveans.frequency`, so the new app installs alongside the old one rather than updating it. People move their library with the old app's backup file and the importer (phase 3).

**Website:** the privacy policy, terms, account deletion page and remote config file are served from GitHub Pages on this repository.

## 7b. Remote config

A small JSON file (InnerTube client versions, feature switches, minimum supported app version, an optional message such as "playback is broken, a fix is coming"). Served from GitHub Pages, fetched at most once a day, cached, and validated against a schema: it can only change known values, never run code. If it can't be fetched, the last good copy and built-in defaults are used.

## 8. Light on memory and battery

- One app process; with the screens closed, only the playback service stays in memory.
- No wakelocks besides what Media3 holds while playing; all background jobs go through WorkManager with network and battery conditions.
- Network calls batched; the home feed cached for 30 minutes.
- Images decoded at display size; lists use stable keys; R8 full mode and Baseline Profiles.
- Targets on a mid-range phone: under about 150 MB of memory while playing in the background, cold start under 1.2 seconds.

## 9. Security and privacy

- No secrets in the repository. The signing key lives only in CI secrets. The Supabase public key is safe to ship because the security rules protect the data.
- The YouTube cookie is encrypted on the phone, and the sign-in web page's own cookies are cleared once it is captured. Frequency's server never sees YouTube credentials or listening activity unless you turn on backup.
- **The backup file never contains the YouTube cookie or the Frequency sign-in.** It does contain history and playlists, so the export screen says so.
- Crash reports through ACRA (open source), opt-in, no personal data.
- Privacy policy and terms published before comments launch. Because Frequency stores personal data (accounts, comments), check whether registration with Ghana's Data Protection Commission is required before the public release.

## 9b. Android platform rules

- Foreground services declare their types: `mediaPlayback` for the player and `dataSync` for downloads. Android 15 limits `dataSync` to 6 hours a day, so long download queues pause and resume through WorkManager.
- Android 13+ needs the notification permission for download progress and reply notifications; it is asked for only when first needed. The media notification works without it.
- Downloaded songs live in app storage and are lost if the app is uninstalled; the Downloads screen says this.

## 9c. Edge cases handled

- **Expired or IP-bound stream links:** on a 403 during playback or a download, the link is fetched again once, then the song is skipped with a message.
- **Song removed from YouTube:** downloaded copies keep playing; online playback shows "no longer available".
- **YouTube Music sign-in expires:** the sync outbox keeps changes, retries with backoff, and a banner asks you to sign in again. Nothing is lost.
- **Two devices change the same backup:** the server's clock sets `updated_at`, not the phone's, so a wrong phone clock can't win every conflict.
- **Downloads and cache:** a downloaded song always plays from its download, never re-streams; the playback cache never evicts downloads.
- **Content language and country** come from the phone's settings from phase 1, before the setting exists.

## 9d. Testing and early warning

- Parsers for YouTube Music responses are tested against saved sample responses, so changes are caught in CI.
- A daily scheduled CI job ("canary") checks that search and stream resolution still work, and opens an issue when they break, often before users notice.
- Accessibility checks: TalkBack labels on every icon, and layouts tested at 200% font size (the heavy titles must wrap, not clip).

## 9e. If YouTube blocks or breaks playback

This happens to every unofficial YouTube Music app a few times a year, usually for days, not months.

1. **What people notice:** songs won't start, or stop after a moment. Browsing and search often still work. **Downloaded songs keep playing**, because they are already on the phone.
2. **Automatic fallback:** the app walks the client chain (section 2), skipping clients that just failed, and offers the optional Piped proxy if it is set up, before showing an error. People can also pick a client themselves.
3. **Remote fix:** if YouTube only changed a version number or a client detail, the remote config file is updated and every app picks it up within a day, without an update.
4. **App update:** if the change is deeper, a fixed version is released on GitHub and IzzyOnDroid. The daily canary check usually finds the problem before users do.
5. **Telling people:** the remote config can show a banner explaining what's happening.
6. **Worst case, a long block:** there is no second music source (JioSaavn was dropped for licence reasons), so online playback would stop until a fix exists. Adding another source later would need a source whose terms and licence allow it.

**Risk to people's Google accounts:** when someone signs in to YouTube Music inside the app, YouTube could in rare cases flag that account for unusual activity. Sign-in stays optional, the app works fully without it, and the sign-in screen says this in one sentence.

## 9f. Biggest risks

| Risk | Likelihood | Mitigation |
|---|---|---|
| YouTube blocks or changes stream access (bot checks, "proof of origin" tokens) | High, recurring | Multiple client profiles, NewPipe Extractor fallback, remote config, daily canary, fast releases |
| YouTube takes legal action against the app or the repository (takedown notice) | Low to medium | Unofficial, non-commercial, no YouTube logos or branding, clear "not affiliated" notice; keep a backup of the repository |
| Comment spam or abuse | Medium once public | Server-side rate limits, CAPTCHA at sign-up, account-age rules, report auto-hide, blocking, moderation page |
| Supabase costs or limits | Low | Small rows, paged reads, no live connections; Pro plan covers well beyond the start |
| Licence breach from copied code | Low if checked | Only GPL-3.0-compatible code reused; NOTICE file with original authors; never copy JioSaavn, Musixmatch or Kizzy code |

## 10. When each piece gets built

| Phase | Backend work |
|---|---|
| 0 · Foundation | Modules, Room and DataStore setup, remote config file, CI and signing, LICENSE and NOTICE (credits to the original GPL authors) |
| 1 · Play music | InnerTube search and stream links, NewPipe fallback, player service, cache, queue saving, saved-response tests, daily canary |
| 2 · Browse and library | Home feed, album / artist / playlist pages, likes, playlists, history, autoplay |
| 3 · Offline and lyrics | Downloads, storage limit, LRCLIB lyrics, volume normalize, crossfade, sleep timer, backup file and old-app import |
| 4 · Comments and accounts | Supabase project, RLS and its CI check, sign-in with CAPTCHA, comment functions, moderation page, account deletion (app and web), privacy policy and terms, YouTube Music sync, Frequency backup |
| 4b · Release | Supabase Pro, GitHub Pages site, first release on GitHub Releases |
| 5 · Extras | Android Auto, UnifiedPush notifications, Last.fm, widget |
