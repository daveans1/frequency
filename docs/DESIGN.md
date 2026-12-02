# Design

_Last updated: 2 December 2026_

Frequency uses the **Stack** look: heavy black-and-white type, rounded cards, and album art as the only colour. The app follows the phone's light or dark setting, with a quick switch in the account menu. Light and dark share the same layout and only swap colours, so nothing moves when the theme changes.

## Colour tokens

| Token | Light | Dark |
|---|---|---|
| Background | `#FFFFFF` | `#0B0B0B` |
| Text | `#0A0A0A` | `#F5F5F5` |
| Secondary text | `#6B6B6B` | `#A3A3A3` |
| Surface (chips, cards, rows) | `#F2F2F2` | `#1A1A1A` |
| Dock (mini player + tabs) | `#0A0A0A` | `#202020` |
| Player background | soft tint of the cover, e.g. `#EEF8F3` | dark tint of the cover, e.g. `#0E1714` |

- **Type:** Inter Tight, ExtraBold for titles, Regular and SemiBold for body. Bundled with the app.
- **Shape:** 14–24 px corners on cards and sheets; pills for chips and buttons.
- **Touch targets:** at least 44 × 44 px everywhere.
- **No blur, glass or animated gradients**, which keeps drawing cheap on mid-range phones.
- **Player tint:** worked out once per track, on a background thread, from a tiny copy of the cover.

## Brand and app icon

The logo is a hand-drawn "f" whose crossbar flows into a sound wave, in a cyan-to-green gradient on a navy rounded square. Current file: [brand/logo-mockup.png](brand/logo-mockup.png) (a mockup on a grey background, not yet a production file).

**Brand colours (sampled from the logo):**

| Token | Hex | Use |
|---|---|---|
| Brand navy | `#10182D` | Icon background, splash background |
| Brand cyan | `#1EC3F5` | Start of the gradient |
| Brand green | `#1CF0A0` | End of the gradient |

**How the brand fits the Stack look:** the app itself stays black, white and album art. The brand gradient appears only where it marks "this is Frequency": the app icon, the splash screen, the first-run and sign-in screens, and the README. Inside the app, the only brand touch is the small dot under the active tab (cyan in dark mode; a deeper teal `#0B8FB8` in light mode so it stays visible on white). This keeps the logo special and the music the focus.

**Turning the mockup into production files (phase 0):**

1. **Redraw as a vector (SVG):** the "f" and wave as one smooth stroke path with round caps, a linear gradient from cyan to green, on a navy square. The neon glow is dropped or kept very faint, because glows turn blurry at small icon sizes.
2. **Android adaptive icon:** background layer = flat navy; foreground layer = the stroke, kept inside the central 66 % safe zone so no launcher shape (circle, squircle, teardrop) cuts it.
3. **Themed (monochrome) icon:** the same stroke as a single flat colour, for Android 13+ themed icons.
4. **Splash screen:** Android 12+ splash API with the foreground on navy; no extra animation, so start-up stays fast.
5. **Notification icon:** a white, single-colour simplified "f" wave for the status bar.
6. **Small-size check:** test at 48 px and 24 px; if the wave's fine peaks merge, use fewer, wider peaks in the small versions.
7. **README and store art:** a 512 px PNG export, plus a wide banner with the logo and wordmark.

## How the app is organised

- **Three tabs:** Home, Search, Library, shown as icons in one floating dock at the bottom. The dock also holds the mini player, so the common actions sit within thumb reach.
- **Your photo, top right of every tab,** opens the account menu as a bottom sheet.
- **One options sheet for every song:** the player's More button and the three dots on any song in a list open the same sheet.
- **Progressive disclosure:** only what you use every few seconds is big on screen; occasional actions live one tap away.
- **Icons without labels where the meaning is familiar** (tabs, player tools). Each has a screen-reader name and shows its name on long press. Lists (options, account menu, settings) keep their words.

## Screens

### Home
Greeting and "For you" title, mood chips (All, Relax, Energize, Focus, Workout), a Daily Mix hero card with a play button, Jump back in (3 tiles), New releases (horizontal row). Account photo top right with a dot when there are unread notifications.

### Search
- **Empty:** search field, Recent searches (each removable, plus Clear all), and a Browse grid of genres and moods.
- **Typing:** suggestions with the typed part dimmed and the completion bold, an arrow to fill the field, and matching songs, albums or artists just above the keyboard.
- **Results:** filter chips (All, Songs, Albums, Artists, Playlists), a top result card with play, then songs with a three-dot menu each.

### Now playing
- Top bar: collapse, "Playing from …" (tap to open the source), audio output.
- Cover card stack: swipe left or right to skip.
- Title, artist (tap to open the artist) and like.
- Seek bar with small dots where people commented; elapsed and remaining time.
- Controls: shuffle, previous, play / pause, next, repeat.
- Tool row, icons only: **Lyrics** (quotation marks), **Up next** (queue), **Comments** (speech bubble with count), **More** (three dots).

### More (song options sheet)
Song header, then three quick actions (Add to playlist, Download, Share), then Start radio, Go to album, Go to artist, Sleep timer, Equalizer, Song details (quality and source), Not interested.

### Comments
A sheet over the player showing the song's **YouTube comments**: count, sort by Top / Newest / By time, and a small "Comments from: Song · Music video" switch when the song has a linked music video (it changes only the comments shown; the app plays audio only and has no video player). Each comment shows avatar, name, the moment it mentions (if any, tap to jump), age, text, Reply and like. The composer has an "At 2:21" toggle (on by default) that starts the comment with the current time, and a one-line note "Posts publicly on YouTube as @handle". Long-press a comment (or its three dots) for Report to YouTube, Hide this person (on this phone), Copy text, and Delete on your own. Anyone can read without signing in; tapping the composer offers "Sign in to YouTube Music to comment".

### Library
Title with New playlist and account photo, filter chips (Playlists, Albums, Artists), Liked songs and Downloaded tiles, then recent items with a downloaded marker and a three-dot menu.

### Account menu (from your photo)
Header with your YouTube name and @handle (or "Sign in to YouTube Music" when signed out), Listening history, Downloads, an Appearance switch (System / Light / Dark), Settings, Help and feedback, Sign out. There is no Frequency profile or inbox: comments and their replies live on YouTube.

### Settings
Search settings, then groups that each open their own page:
- **Accounts:** YouTube Music (sign in, sync now, sign out). There is no Frequency account
- **Appearance:** Theme, tint the player from the cover, language and content country
- **Listening:** Playback and audio, Lyrics, Downloads and storage
- **Comments and privacy:** comment dots on the seek bar, hidden people, listening history
- **Connected apps:** Android Auto, Last.fm
- **Backup:** back up to a file now, automatic weekly backup to a folder you pick (Google Drive and similar apps work), restore, import from the old Frequency
- **About:** version, source code, open-source licences, terms, privacy policy

### Settings › Playback and audio
Streaming quality on Wi-Fi and on mobile data (Auto / Normal / High, with data use per hour), Streaming method (Automatic / choose a client / Piped proxy, with a short note that Automatic is best for most people), normalize volume, skip silence, "Hide video-only results" (off; music videos are already swapped for their song version), crossfade (slider, off to 12 s), gapless playback, autoplay similar songs, equalizer (opens the phone's), resume when headphones connect.

## Design rules (from the design review)

These rules apply to every screen, in light and dark.

**Layout and reach**
- Every scrolling list gets bottom padding equal to the dock's height, so the last row is never hidden behind it.
- The mini player only appears once something has played. Swiping it down stops playback and clears it.
- Phone-first. On tablets, foldables and landscape, content is centred with a maximum width, and the player switches to a two-column layout (cover left, controls right).
- Right-to-left languages mirror the layout. Playback icons (play, next, previous) do not flip.

**Touch and gestures**
- Every control has a touch area of at least 48 × 48 dp, even when it looks smaller: the seek thumb, the comment dots area, chips and small icons.
- The comment dots above the seek bar are for looking only. Tapping near them seeks as usual, so a tiny dot can never be hit by mistake.
- Swiping the cover skips only after a clear horizontal drag (about a third of its width), so a vertical swipe to close the player or the system back gesture never skips a song by accident. Previous and next buttons stay visible.
- Back (including Android 14's predictive back) closes sheets first, then the player, then goes back a screen.
- Removing something (from the queue, a playlist, likes, history) shows an Undo snackbar for 5 seconds instead of asking "Are you sure?". Only actions that can't be undone ask for confirmation: Clear all history, Delete downloads, Delete account.
- A light haptic tick on like, on a long press, and when a swipe-to-skip commits.

**Icons without labels**
- The active tab is shown by a filled icon **and** a small brand-coloured dot under it, never by colour alone, so it works for colour-blind users and in grayscale.
- Every icon-only button has a screen-reader name and shows a tooltip on long press.
- At very large text sizes (above 150%), the bottom tabs and the player's tool row show their labels under the icons, because icons alone get harder to scan.

**Text and colour**
- Body text contrast at least 4.5:1; large titles at least 3:1. The player's cover tint is clamped (very light in light mode, very dark in dark mode) so text on it always passes, whatever the cover.
- Song titles wrap to two lines and then end with "…". No scrolling marquee text; it is hard to read and distracting.
- Layouts are checked at 200% text size: titles wrap, rows grow taller, nothing clips.
- "Reduce motion" in Android's settings turns off the card-stack animation and the cover tint fade.
- When a cover is missing or still loading, a neutral grey tile with a music note is shown, never an empty hole.

**States every screen needs**

| State | What the person sees |
|---|---|
| Loading | Grey placeholder shapes in the layout of the real content (no spinners in the middle of the screen) |
| Empty | A one-line explanation and one action, e.g. Library: "Songs you like show up here" with a "Find music" button |
| Offline | A slim banner "You're offline. Showing downloads." Home shows downloaded music; online-only actions are disabled, not hidden |
| Error | What went wrong in plain words and a Try again button |
| Song unavailable | "This song isn't available" and the player moves to the next song |
| Playback blocked by YouTube | A banner explaining playback is temporarily down and a fix is coming (text comes from the remote config), with downloads still playable |
| Signed out of YouTube Music | The avatar shows a generic person icon; the account menu shows "Sign in to YouTube Music" at the top; the greeting on Home has no name; comments can be read, and tapping the comment box asks to sign in |
| No comments yet | The comments icon shows no number; the sheet says "Be the first to comment at 2:21" |
| Comments turned off | The comments icon is dimmed with no number; the sheet says "Comments are off for this song" |
| YouTube Music session expired | A banner "Sign in to YouTube Music again to keep syncing", with nothing lost meanwhile |

## Still to design

- Album, Artist and Playlist pages, Up next, Lyrics, Your profile, Notifications inbox, sign-in.
- First run: a short welcome (theme, content country, optional sign-in), skippable.
- Empty, offline and error states for every list (no results, no connection, song unavailable, playback blocked), plus the "sign in again" banner for an expired YouTube Music session.
- Large-font layouts (200% text size).
