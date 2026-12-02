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
A sheet over the player: count, sort by Top / Newest / By time, each comment with avatar, name, the moment it is pinned to, age, text, Reply and like. The composer has an "At 2:21" toggle (on by default) to pin the comment to the current moment. Long-press a comment (or its three dots) for Report, Block this person, Copy text, and Delete on your own. People who aren't signed in can read; tapping the composer asks them to sign in.

### Library
Title with New playlist and account photo, filter chips (Playlists, Albums, Artists), Liked songs and Downloaded tiles, then recent items with a downloaded marker and a three-dot menu.

### Account menu (from your photo)
Profile header (name, @handle, opens your profile and your comments), Notifications with an unread count, Listening history, Downloads, an Appearance switch (System / Light / Dark), Settings, Help and feedback, Sign out.

### Settings
Search settings, then groups that each open their own page:
- **Accounts:** Frequency account (edit profile, sign out, delete account), YouTube Music (connect, sync now, disconnect)
- **Appearance:** Theme, tint the player from the cover, language and content country
- **Listening:** Playback and audio, Lyrics, Downloads and storage
- **Comments and privacy:** comment dots on the seek bar, blocked people, listening history
- **Notifications:** replies and likes
- **Connected apps:** Android Auto, Last.fm
- **Backup:** backup and restore, import from the old Frequency
- **About:** version, source code, open-source licences, terms, privacy policy

### Settings › Playback and audio
Streaming quality on Wi-Fi and on mobile data (Auto / Normal / High, with data use per hour), normalize volume, skip silence, crossfade (slider, off to 12 s), gapless playback, autoplay similar songs, equalizer (opens the phone's), resume when headphones connect.

## Still to design

- Album, Artist and Playlist pages, Up next, Lyrics, Your profile, Notifications inbox, sign-in.
- First run: a short welcome (theme, content country, optional sign-in), skippable.
- Empty, offline and error states for every list (no results, no connection, song unavailable, playback blocked), plus the "sign in again" banner for an expired YouTube Music session.
- Large-font layouts (200% text size).
