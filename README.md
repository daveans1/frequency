<p align="center">
  <img src="docs/brand/logo.svg" alt="Frequency logo: a cyan-to-green f that flows into a sound wave, on a navy square" width="128">
</p>

<h1 align="center">Frequency</h1>

<p align="center">
  A light, fast music app for Android. It streams from YouTube Music, shows what people say about each song, and marks the moments they mention on the seek bar.
</p>

<p align="center">
  <a href="https://github.com/daveans1/frequency/releases/latest"><b>Download the latest version</b></a><br>
  Android 8.0 or newer. Free, open source, no ads.
</p>

<table>
  <tr>
    <td><img src="docs/screenshots/home.webp" width="260" alt="Home in light mode: the categories, a mix picked at random, Jump back in and Quick picks, with the glowing mini player above the see-through tab bar"></td>
    <td><img src="docs/screenshots/player.webp" width="260" alt="The full player in dark mode, with dots on the seek bar where comments mention a moment"></td>
    <td><img src="docs/screenshots/lyrics.webp" width="260" alt="Lyrics in dark mode, lighting up letter by letter as they are sung"></td>
  </tr>
  <tr>
    <td><img src="docs/screenshots/comments.webp" width="260" alt="A song's comments, open over half of the player"></td>
    <td><img src="docs/screenshots/liked-songs.webp" width="260" alt="Liked songs in light mode"></td>
    <td><img src="docs/screenshots/library.webp" width="260" alt="Library in light mode, with playlists and saved albums"></td>
  </tr>
</table>

<p align="center"><sub>The songs, covers and comments in these pictures are made up.</sub></p>

## What it does

**Comments on songs**
- Read any song's YouTube comments, with replies, without an account.
- Comments that mention a time, like "1:42", show as dots on the seek bar. Tap the time in a comment to jump there.
- Sign in to YouTube Music to post, reply and like.

**Player**
- The mini player turns into the full player as you pull it up. Swipe the cover to skip.
- Lyrics light up word by word where the timing is known, and line by line otherwise.
- Turn the phone sideways: the cover goes on one side and the controls on the other, and a music video fills the screen.
- A queue you can reorder, autoplay of similar songs, song radio, a sleep timer, an equalizer, fades between songs, even volume and skip silence.

**Music videos**
- Switch between Song and Video, up to 1080p, with captions and fullscreen.
- Keep watching in a small window over other apps.

**Finding music**
- Home with a random mix to start with, songs, mixes, your artists, new releases and suggestions based on what you play.
- Search with trending songs, moods and genres.
- "Not interested" hides a song, album or artist from every suggestion.

**Library and offline**
- Liked songs, playlists, saved albums and artists, and listening history.
- Download songs and music videos, with their lyrics and covers. You set the storage limit and whether it waits for Wi-Fi.
- With a YouTube Music sign-in, likes and saved albums, artists and playlists sync both ways, and what you play goes to your YouTube Music history. Playlists you make in Frequency stay on the phone.

**Look and feel**
- Light and dark modes in three colour styles: Tide, Cover colour (follows the playing song) and Soft mono.
- Two home screen widgets: Now playing and Quick play.

## Install

1. On your phone, open the [latest release](https://github.com/daveans1/frequency/releases/latest) and download the `.apk` file.
2. Open it. Android may ask you to allow installs from your browser first.
3. After that, Frequency tells you when a new version is out and can update itself. Android always asks you to confirm.

Frequency isn't on Google Play. [CHANGELOG.md](CHANGELOG.md) lists what each version brought.

## Privacy

Frequency has no server, no account of its own and no analytics. Your library, history and settings stay on the phone, and a YouTube Music sign-in is kept there encrypted.

The app talks to YouTube for music and comments, to [LRCLIB](https://lrclib.net) for lyrics, and to GitHub for updates. If you turn on the optional Piped proxy, audio goes through the server you choose, and whoever runs it can see what you play.

You can back up to a file, by hand or every week, and restore it on another phone. The file never holds your sign-in or your downloads.

## Building

You need JDK 17 or newer and the Android SDK (Android Studio sets both up).

```sh
./gradlew assembleDebug                                                  # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest :core:model:test :core:innertube:test        # unit tests
./gradlew :app:lintDebug                                                 # lint for every module
```

Debug builds install next to a release build, as `com.daveans.frequency.debug`. They run much slower than a release. For release speed without the signing key, use `./gradlew assemblePreview`, which installs as `com.daveans.frequency.preview`.

A merge to `main` that raises the version publishes a release by itself. [docs/SIGNING.md](docs/SIGNING.md) explains how, and how signing works. Keys never go into git.

### How the code is organised

Kotlin, Jetpack Compose, Media3 (ExoPlayer), Room, DataStore and Coil.

| Module | Job |
|---|---|
| `app` | Start-up, navigation, the tab bar, app tour, library sync, backup, updates and widgets |
| `core:model` | Plain data types: songs, albums, comments, settings |
| `core:innertube` | YouTube Music, stream links with their fallbacks, comments, and lyrics from LRCLIB |
| `core:player` | The playback service, stream cache, saved queue and downloads |
| `core:design` | Colours, type, shapes, shared components and the logo |
| `core:database` | The library, history, downloads and saved lyrics |
| `core:datastore` | Settings, the encrypted sign-in and remote config |
| `feature:home`, `feature:search`, `feature:library`, `feature:browse`, `feature:player`, `feature:settings` | The screens. `browse` holds the album, artist, playlist, history and downloads pages |
| `build-logic` | Shared Gradle setup |

### Read more

| Document | What's in it |
|---|---|
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How playback, downloads, sync, backup and comments work |
| [docs/DESIGN.md](docs/DESIGN.md) | Look and feel, colours, motion and every screen |
| [docs/PLAN.md](docs/PLAN.md) | The original plan from before the app was built. Some of it has changed since, such as music videos |

## Problems and ideas

[Open an issue](https://github.com/daveans1/frequency/issues) and include your version, shown under Settings › About.

## Licence

GPL-3.0. See [LICENSE](LICENSE), and [NOTICE](NOTICE) for credits. Frequency is not affiliated with YouTube or Google.
