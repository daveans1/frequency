# Backend and architecture

_Last updated: 2 December 2026_

Everything runs on the phone: finding songs, streaming, caching, downloads, the library, settings and comments. **Frequency has no server of its own.** Comments are YouTube's own comments for each song, backup is a file you keep wherever you like, and the remote config is a static file on GitHub Pages. Nothing sits between the app and the audio, and there is nothing to pay for or keep running, which keeps it free, fast and private.

## 1. How the app is put together

The app is split into small modules with one job each, so a bug or a YouTube change stays contained and the app only loads what a screen needs.

| Module | Job |
|---|---|
| `core:model` | Plain data types: Song, Album, Artist, Playlist, Comment |
| `core:innertube` | Talks to YouTube Music: search, home feed, pages, stream links, likes, playlists, comments |
| `core:player` | The playback service: one Media3 player, queue, media notification |
| `core:download` | Offline downloads and storage limits |
| `core:database` | Room database: library, history, queue, downloads, lyrics cache, sync outbox |
| `core:datastore` | Settings |
| `core:sync` | Two-way sync with YouTube Music; backup file export and import |
| `core:design` | Colours, type, shared components (light and dark) |
| `feature:*` | One per area: home, search, library, player, comments, account, settings |

**Data flow:** every screen reads one state object from its ViewModel. The ViewModel asks a repository, and repositories read from the local database first and refresh from the network in the background. Screens open instantly, work offline, and the network never gets in the way of scrolling.

## 2. Playback

**Player service.** One Media3 ExoPlayer inside a `MediaLibraryService` (the same service later powers Android Auto). It owns the queue, audio focus, "headphones unplugged" pause, the media notification, lock screen, Bluetooth and headset buttons. The UI only sends commands to it, so music keeps playing when the screens are closed and their memory is freed. Covers on the notification and lock screen load through the app's Coil image loader (`ArtworkLoader` asks `PlaybackDependencies.loadArtwork`), so they share the screens' cache and the saved offline copies, and a failed load is tried again a few times before the notification shows none.

**Audio first.** Frequency plays and downloads audio by default, which saves data, memory and battery. A music video plays as a video only when the person picks Video (below); downloads are audio unless the person picks a music video in the download sheet.
- **Song version first.** YouTube Music links many music videos to their studio "song" version (the Song / Video switch in its own app). Whenever a music video appears, in search results, a playlist someone made, a shared link or radio, Frequency swaps it for the linked song version, which has the clean studio audio without intros, skits or edits. The swap uses the link YouTube Music returns with the track (`counterpart` in the `next` response), costs no extra request, and is cached.
- **Video-only tracks** (a live session, a video with no studio release) play their audio as they are.
- **Setting:** Settings › Playback and audio › "Hide video-only results" (off by default) removes the remaining video-only items from search, albums and artist pages for people who want studio songs only.
- **What the old app did:** it also played audio only, and had a "Hide video songs" switch, but it played a music video's own audio rather than swapping to the song version, and it had an animated "canvas" video behind the cover. The swap is new; the canvas video is dropped.
- Video ids are also used to read that video's comments when asked (section 6).

**Music videos (opt-in).** When the playing song has a music video (it is one, or YouTube Music links one; for album songs the link is looked up in the background for the playing and next song), Now playing shows a **Song · Video** switch above the cover. The choice is remembered (Settings › Playback and audio › Music videos › "Play music videos"), so the next songs with videos also play as videos.
- **One player, two streams.** A queue item playing as a video gets the link `frequency://video/{id}`. The service's media source factory (`QueueMediaSourceFactory`) opens it as the video's sound and its picture, read side by side (Media3 `MergingMediaSource`), both from the same InnerTube answer (`StreamResolver.resolveVideo`), so they stay in sync. The item keeps the song's id and details, so likes, history, the queue, the notification and the lock screen work as before. Video streams skip the song caches.
- **Format.** The tallest H.264 picture within "Video quality" (360p, 480p, 720p by default, 1080p), then VP9; AV1 is never picked because many phones decode it in software. The fallbacks (NewPipe, Piped) give audio only, so a song whose video can't be fetched plays as a song, with a short note under the switch.
- **Switching to Video** replaces the playing item and goes on from the same time. A song and its video can differ in length (intros), so it is the same time, not the same lyric.
- **Switching to Song** never pauses the music: the playing item keeps its video link and only the picture is switched off, because the song is another stream that would have to load first. The video's sound (and lyrics timed to it) goes on until another song plays (Repeat one keeps it); the rest of the queue plays as songs. If the video's sound fails, the song itself takes over. The same happens when Videos on Wi-Fi only meets mobile data.
- **Data and battery.** The picture is a separate track that is switched off unless a video view is on screen (Now playing open, app in front). With the screen off or the app in the background, only the video's sound loads and nothing is decoded. "Videos on Wi-Fi only" (off by default) plays videos as songs on mobile data.
- **Captions.** When a playing video has timed lyrics, the line being sung shows over the bottom of the video (on by default; Settings › Music videos › "Captions", or the video's own menu). Lyrics are looked up for the video itself, matched by its length, because a video's intro shifts the timing; when no timed lyrics fit the video, no captions show. The small floating window shows them too, in both kinds: Android's picture-in-picture and Frequency's own window on phones without it. There they are one small line with a shadow and no box, so the video stays in view.
- **Options on the video.** A ⋮ button on the small video, and buttons in fullscreen, switch captions and pick the quality. The quality is part of the video's link (`?h=720`), so a new choice reloads the video from the same moment.
- **Gestures.** Hold the video (small or fullscreen) to play faster until you let go (1.5×, 2× or 3×, chosen in the video's menu). In fullscreen, double-tap the left or right half to go back or forward 10 seconds. "Lock gestures" in the menu switches both off; a single tap still shows the controls.
- **Picture-in-picture.** Leaving the app while a video plays keeps it in a small floating window (on by default; Settings › Music videos). The window's ✕ stops the activity, which drops the picture, and the sound plays on. In fullscreen, pinch out to fill the screen (cropping the edges) and pinch in to see the whole picture; Lock gestures blocks pinching too.
- **Fullscreen.** A tap on the video, or its corner button, shows it over the whole screen turned sideways, with the system bars hidden and controls that fade while it plays. Back returns to Now playing. MainActivity handles rotation itself (`configChanges`), so the player stays open when the phone turns. Turning the phone sideways while a video plays in the open player opens fullscreen too, without locking the screen's direction, and turning it back closes it.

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
3. **Health tracking.** A client that fails twice in a row goes to the end of the line for 30 minutes, so the app doesn't waste seconds on a dead one with every song, yet still tries it when nothing else works. A client counts as working once one of its links opens, not when it merely gives one.
4. **Special cases:** age-restricted songs go straight to the clients that can play them; private or uploaded songs go to the signed-in clients.
5. **Decoding and tokens:** NewPipe Extractor (GPL-3.0) decodes signatures; a WebView token generator (GPL-3.0, from NewPipe as in the old app) is used only for clients that need it, and only while needed.
6. **Optional proxy (off by default):** a Piped instance chosen by the person. It streams through a third-party server, which helps when YouTube blocks a whole network or region, but it is slower and that server sees what you play, so it is opt-in with a clear note.
7. **Refused links.** When YouTube refuses a link (HTTP 403 and the like), `MethodSwitchingDataSource` asks the next method at once, on the loading thread, so the music goes on and no message shows. If only another audio format is left, the song is loaded anew in it and goes on from the same moment.
8. **New visitor.** Each app client keeps its own visitor id. When YouTube answers "Sign in to confirm you're not a bot", it is asked once more as a new visitor.
9. **Again by itself.** When every method was refused, all of them are tried again after 2, 6, 20, 60 and 120 seconds. The error shows from the third time on.
10. **Then an honest error** with "Try again" and "Report playback problem" (which saves a short log without personal data).

**Person-selectable options** in Settings › Playback and audio › **Streaming method**:
- **Automatic** (default and recommended): the chain above.
- **Choose a client:** this one goes first, and the others follow by themselves when it fails.
- **Use a Piped proxy:** enter or pick an instance.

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

**Lyrics.** LRCLIB (free, open lyrics database, no key) for synced lyrics, matched by title, artist, album and duration. YouTube Music's own plain lyrics as fallback. Results are cached locally. LRCLIB also sends a Lyricsfile (YAML, read with SnakeYAML Engine) that has the time of every word for many songs: 91 of 120 in a check on 26 December 2026. When the exact match has no word times, another copy with the same title, artist and length (within 2 seconds) is used if it has them. A Lyricsfile of another version than 1.0, or one that can't be read, falls back to the line times. Lyrics without word times are asked for again after a month, and nothing saved is ever replaced by less.

## 3. Downloads

- Media3 `DownloadManager` and a foreground download service, resuming after a restart or network drop.
- Files go into the app's private storage: no storage permission needed, deleted with the app, not playable by other apps.
- The stream link is fetched fresh when each download starts.
- **Covers offline** (`ArtworkStore`): every cover the app loads leaves one copy in private storage, the sharpest size seen, because Android and phone cleaners may empty the image cache. Covers of downloads, saved videos, the library and the profile photo are also fetched before they're drawn. On mobile data with "Wi-Fi only" on they come small (240 px), and are replaced at 720 px on Wi-Fi; covers of liked songs that aren't downloaded wait for Wi-Fi. Covers only seen in passing are capped at 80 MB, unused longest go first. A saved copy that is sharp enough is shown without asking the network; a smaller one is shown when the network doesn't answer within 4 seconds.
- **Lyrics offline** (`OfflineLyrics`): every download, song or music video, gets its lyrics saved too, including downloads made before this existed. They are looked up one song at a time shortly after a download is added, on start, and when the connection comes back, on mobile data as well because they are a few kilobytes each. A song is asked for again when a lyrics source didn't answer, after a week when it had none, and after a month when its words had no times. When LRCLIB says it is asked too often, it is left alone for as long as it wants.
- WorkManager rules: Wi-Fi only (setting), pause when storage or battery is low, a nightly job for "auto-download liked songs".
- A storage limit (default 10 GB, songs and videos together) is checked before each download; Settings shows space used, split into songs and videos. The download sheet shows the size, the space left against the limit and the network before anything starts, with links to the setting behind each warning.
- **Music videos** download as two Media3 downloads, the sound and the picture (`v:{videoId}:Sound` and `v:{videoId}:Picture`, each its own key in the download cache), at the chosen height (480p by default). They are listed from Media3's download index (no Room table). Playback reads a video from the download cache only once both parts are complete, so a half-saved video never mixes with a streamed one, and a saved video plays as a video offline or on mobile data. Albums and playlists download as audio; their videos are an opt-in on the same sheet. Auto-download of liked songs stays audio only. Video downloads can be paused or cancelled as a group.

## 4. Local data and settings

- **Room tables:** songs, albums, artists, playlists and their songs, likes, listening history, search history, queue, downloads, lyrics cache, hidden comment authors, sync outbox.
- **Settings:** Proto DataStore, a small typed file read once at start and watched for changes.
- **Images:** Coil with the memory cache capped at about 15% of app memory and a 100 MB disk cache, decoding each image at the size it is shown.
- **Backup file:** export and import one file (database plus settings) without any account. It is saved through Android's file picker, so it can go to the phone, an SD card, or any cloud app that offers a folder there (Google Drive, Nextcloud, Proton Drive). An optional automatic backup writes it to the chosen folder once a week.

## 5. Syncing

Two separate, optional kinds of sync.

**YouTube Music account (your library on YouTube)**

- Sign-in through a YouTube Music web page inside the app; the app keeps the session cookie, as the old app did. Trade-off: unofficial, and the cookie is a sensitive credential. It is encrypted with the Android Keystore and never leaves the phone.
- What syncs: likes, playlists and saved albums, both ways. Plays are reported so YouTube keeps your history and recommendations.
- Which profile: a Google account has its own YouTube profile and may manage channels (brand accounts). The cookie alone speaks for the account's own profile, so every signed-in request names the profile in use (`context.user.onBehalfOfUser`, plus `X-Goog-PageId` for a channel), or plays and likes land on a profile nobody looks at. The profile is read from the signed-in page's config (`DATASYNC_ID`, `DELEGATED_SESSION_ID`, `SESSION_INDEX`) at sign-in; older sign-ins take the one YouTube's account list (`account/accounts_list`) marks as selected. The account menu's Switch channel changes it.
- Checking plays: YouTube answers a stats report the same way whether it files it or not, so after each report the app reads the top of the history page (`FEmusic_history`). If the song isn't there, it reports once more to the other stats host (s.youtube.com or music.youtube.com) and keeps whichever works. The account menu shows a line only when the last play reached the history (or was saved offline); plays YouTube turned down show nothing there.
- Web player setup: the music web player's request must carry the signature timestamp of the current JavaScript player (`playbackContext.contentPlaybackContext.signatureTimestamp`), or YouTube answers UNPLAYABLE, "The page needs to be reloaded", with no stats links. Listen reports read the current client version and player id from the music web page (falling back to `www.youtube.com/iframe_api`), and the timestamp from that player's `base.js`, kept for six hours and refetched only when the player id changes.
- Offline and failed plays: a play that can't be sent (offline, or every try timed out) is kept in `pending-listens.json` and sent oldest first when the phone gets a validated connection, on start, and after the next play goes through. At most 500 are kept, none older than 30 days. YouTube files them when they arrive, so they show up in the history at that time.
- When: pull on app start and every 12 hours in the background; local changes wait in the outbox and upload as soon as there is a connection.

**Moving to another phone (backup file)**

- Save a backup file (section 4) and open it on the new phone. With the automatic weekly backup going to a cloud folder, the new phone only needs to pick that file.
- **Listening history:** when YouTube Music is connected, history lives in YouTube Music and the file does not need it. When you're not signed in to YouTube Music, history exists only on the phone, so the backup includes it (can be turned off).
- If YouTube Music is connected, YouTube stays the source of truth for the library and the file only restores settings and local playlists, so the two never fight over the same data.

## 6. Comments (from YouTube)

Frequency shows each song's own YouTube comments, the same ones YouTube Music shows on its Now Playing screen. There is no Frequency comments server and no Frequency account. The old app already read comments this way (`YouTube.comments()` in `frequency-legacy`).

**Reading (no account needed).** The app calls InnerTube's WEB `next` endpoint with the song's video id and follows the comment section's continuation token, as the old app and NewPipe do. It tries three places for that token in order (the watch page's comment section, an item section inside it, then YouTube Music's comments panel) and parses both formats YouTube sends today (the older comment renderers and the newer entity updates). Comments load in pages as you scroll, with replies under each. **Top** and **Newest** use YouTube's own sort; **By time** is sorted on the phone over the comments already loaded.

**Which video.** Comments belong to the video id that is playing. Album tracks play the auto-generated "Topic" audio track, whose comments line up with the song's timing. Playback is always the audio track, but music videos often have more comments, so when one is linked the sheet offers a small "Comments from: Song · Music video" switch. It changes only which comments are shown, never what plays. Seek-bar dots are shown only for the version playing, because a video's times can be shifted by an intro.

**Moments ("at 2:21").** YouTube turns a time typed in a comment into a link carrying the exact second. The app reads that link (or a time at the start of the text), shows "at 2:21" on the comment, and draws a dot on the seek bar; tapping the time seeks there. Only some comments contain a time, so many show no moment. Dots come from the comments already loaded, never from a separate crawl, to keep data use low.

**Posting, replying, liking (needs YouTube Music sign-in).** With the YouTube Music sign-in from section 5, the app posts, replies, likes and deletes your own comments through InnerTube's comment actions, as other open-source clients do (for example YouTube.js). The "At 2:21" toggle puts "2:21 " at the start of the text, which YouTube links automatically.
- The composer says in one line that the comment is posted **publicly on YouTube as your channel**.
- The app allows one comment every 30 seconds, so it never looks like a bot to YouTube's spam filter. If YouTube holds a comment for review, the app says so instead of pretending it posted.
- A remote config switch can turn posting off for everyone if YouTube changes the endpoint, while reading keeps working.

**Reporting and hiding.** Report uses YouTube's own report action when you're signed in, and otherwise opens the comment on YouTube. YouTube has no "block" for viewers, so **Hide this person** hides their comments on this phone only (kept in the hidden list and the backup file).

**Nothing to show.** When the uploader turned comments off, for made-for-kids videos and for local files, the comments icon shows no number and the sheet says "Comments are off for this song". Offline, it says "Comments need a connection".

**Notifications.** Replies to your comments are announced by YouTube itself (the YouTube app and YouTube's notification bell). Frequency runs nothing in the background for comments and has no inbox. A "Replies" view that reads YouTube's own notifications for signed-in people is a phase 5 idea.

**What this removes:** Supabase, the Frequency account, sign-up checks, a moderation page, server costs, and any personal data held by Frequency. The comment code sits behind one interface (`CommentSource`), so a second source could be added later (for example, Frequency's own comments on songs where YouTube has them off) without touching the screens. Supabase would still be the pick for that.

## 7. Distribution

Google Play removes apps that stream or download from YouTube outside its official player, so publishing there is likely to fail. Recommended: GitHub Releases and IzzyOnDroid (an F-Droid repository), with an in-app update check against GitHub's releases API (decided 2 December 2026, phase 4b): a daily check, a banner with Update, and the app downloads the APK and opens Android's installer, which always asks the person to confirm. Android itself refuses an update signed with a different key, so a tampered APK can't replace the app. On patchy mobile data the check retries, and when the API refuses (it allows 60 requests an hour per IP address, which a mobile network or VPN shares) it reads the tag from the release page's redirect instead; what's new is read from `CHANGELOG.md` at that tag, so it covers every version since the installed one; the download resumes with HTTP range requests and waits for the network to come back (13 December 2026). Comments use YouTube's own reporting either way. _Decision pending._

**No proprietary libraries** (no Firebase, no Google Play Services sign-in, no closed analytics), so the app qualifies for IzzyOnDroid / F-Droid and runs on phones without Google services.

**Moving from the old app:** the app id changes to `com.daveans.frequency`, so the new app installs alongside the old one rather than updating it. There is no importer from the old app.

**Website:** the privacy policy, terms and remote config file are served from GitHub Pages on this repository. There is no account to delete, because Frequency has none.

## 7b. Remote config

A small JSON file (InnerTube client versions, feature switches, minimum supported app version, an optional message such as "playback is broken, a fix is coming"). Served from GitHub Pages, fetched at most once a day, cached, and validated against a schema: it can only change known values, never run code. If it can't be fetched, the last good copy and built-in defaults are used.

## 8. Light on memory and battery

- One app process; with the screens closed, only the playback service stays in memory.
- No wakelocks besides what Media3 holds while playing; all background jobs go through WorkManager with network and battery conditions.
- Network calls batched; the home feed cached for 30 minutes.
- Images decoded at display size; lists use stable keys; R8 full mode and Baseline Profiles.
- Targets on a mid-range phone: under about 150 MB of memory while playing in the background, cold start under 1.2 seconds.

## 9. Security and privacy

- No secrets in the repository. The signing key lives only in CI secrets. The app ships no API keys of its own.
- The YouTube cookie is encrypted on the phone, and the sign-in web page's own cookies are cleared once it is captured. Frequency has no server, so nobody but YouTube ever sees your sign-in or listening.
- **The backup file never contains the YouTube cookie.** It does contain history and playlists, so the export screen says so.
- Crash reports through ACRA (open source), opt-in, no personal data.
- Privacy policy and terms published before the first public release. Frequency stores no personal data off the phone, which most likely means no registration with Ghana's Data Protection Commission is needed; this is checked again if a server is ever added.

## 9b. Android platform rules

- Foreground services declare their types: `mediaPlayback` for the player and `dataSync` for downloads. Android 15 limits `dataSync` to 6 hours a day, so long download queues pause and resume through WorkManager.
- Android 13+ needs the notification permission for download progress; it is asked for only when first needed. The media notification works without it.
- Downloaded songs live in app storage and are lost if the app is uninstalled; the Downloads screen says this.

## 9c. Edge cases handled

- **Expired or IP-bound stream links:** on a 403 during playback or a download, the link is fetched again, from every method in turn (section 2).
- **Song removed from YouTube:** downloaded copies keep playing; online playback shows "no longer available".
- **YouTube Music sign-in expires:** the sync outbox keeps changes, retries with backoff, and a banner asks you to sign in again. Nothing is lost.
- **Comments turned off or the comment format changes:** the sheet shows "Comments are off" or "Comments couldn't load" with Try again; playback is never affected.
- **Downloads and cache:** a downloaded song always plays from its download, never re-streams; the playback cache never evicts downloads.
- **Content language and country** come from the phone's settings from phase 1, before the setting exists.

## 9d. Testing and early warning

- Parsers for YouTube Music responses are tested against saved sample responses, so changes are caught in CI.
- A daily scheduled CI job ("canary") checks that search, stream resolution and comment loading still work, and opens an issue when they break, often before users notice.
- Accessibility checks: TalkBack labels on every icon, and layouts tested at 200% font size (the heavy titles must wrap, not clip).

## 9e. If YouTube blocks or breaks playback

This happens to every unofficial YouTube Music app a few times a year, usually for days, not months.

1. **What people notice:** songs won't start, or stop after a moment. Browsing and search often still work. **Downloaded songs keep playing**, because they are already on the phone.
2. **Automatic fallback:** the app walks the client chain (section 2), with clients that just failed last, and the optional Piped proxy if it is set up, and goes through all of them a few times before showing an error. People can also pick the client that goes first.
3. **Remote fix:** if YouTube only changed a version number or a client detail, the remote config file is updated and every app picks it up within a day, without an update.
4. **App update:** if the change is deeper, a fixed version is released on GitHub and IzzyOnDroid. The daily canary check usually finds the problem before users do.
5. **Telling people:** the remote config can show a banner explaining what's happening.
6. **Worst case, a long block:** there is no second music source (JioSaavn was dropped for licence reasons), so online playback would stop until a fix exists. Adding another source later would need a source whose terms and licence allow it.

**Risk to people's Google accounts:** when someone signs in to YouTube Music inside the app, YouTube could in rare cases flag that account for unusual activity, and posting comments from an unofficial app adds a little to that. Sign-in stays optional, the app works fully without it (comments included, read-only), posting is rate-limited, and the sign-in screen says this in one sentence.

## 9f. Biggest risks

| Risk | Likelihood | Mitigation |
|---|---|---|
| YouTube blocks or changes stream access (bot checks, "proof of origin" tokens) | High, recurring | Multiple client profiles, NewPipe Extractor fallback, remote config, daily canary, fast releases |
| YouTube takes legal action against the app or the repository (takedown notice) | Low to medium | Unofficial, non-commercial, no YouTube logos or branding, clear "not affiliated" notice; keep a backup of the repository |
| YouTube changes the comment format or blocks posting from the app | Medium | Three token paths and two parsers (as in the old app), saved-response tests, the daily canary, a remote switch that turns posting off while reading keeps working |
| Spam or abuse in comments | Low for Frequency | YouTube's own moderation applies; Report goes to YouTube; Hide this person on the phone |
| Licence breach from copied code | Low if checked | Only GPL-3.0-compatible code reused; NOTICE file with original authors; never copy JioSaavn, Musixmatch or Kizzy code |

## 10. When each piece gets built

| Phase | Backend work |
|---|---|
| 0 · Foundation | Modules, Room and DataStore setup, remote config file, CI and signing, LICENSE and NOTICE (credits to the original GPL authors) |
| 1 · Play music | InnerTube search and stream links, NewPipe fallback, player service, cache, queue saving, saved-response tests, daily canary |
| 2 · Browse and library | Home feed, album / artist / playlist pages, likes, playlists, history, autoplay, **reading YouTube comments** (sorts, replies, seek-bar dots) |
| 3 · Offline and lyrics | Downloads, storage limit, LRCLIB lyrics, volume normalize, crossfade, sleep timer, backup file and old-app import |
| 4 · Sign-in, sync and posting | YouTube Music sign-in and two-way sync, posting / replying / liking comments, hide people, automatic backup to a folder |
| 4b · Release | GitHub Pages site (privacy policy, terms, remote config), first release on GitHub Releases |
| 5 · Extras | Android Auto, a Replies view from YouTube's notifications, Last.fm, widget |
