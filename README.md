# Frequency

<img src="docs/brand/logo.svg" alt="Frequency logo: a cyan-to-green f that flows into a sound wave, on a navy square" width="160">

A light, fast music app for Android, streaming from YouTube Music, with each song's YouTube comments and the moments people mention marked on the seek bar.

> **Status: phase 3 (offline and lyrics).** Everything from phases 1 and 2 (search, the player, Home, album, artist and playlist pages, the library, history, autoplay and YouTube comments with seek-bar dots), plus downloads with a storage limit, synced lyrics from LRCLIB, audio settings (quality, normalize volume, skip silence, fades, the phone's equalizer), a sleep timer, a backup file with restore and import from the old app, content language and country, and the optional Piped proxy. YouTube Music sign-in and posting comments arrive in phase 4.
>
> **Testing:** install `frequency-preview` from a CI run. It is the optimized release build signed with a throwaway test key; `frequency-debug` is much slower.
> The previous app lives on as [`frequency-legacy`](https://github.com/daveans1/frequency-legacy).

## What Frequency is

- **Stack design:** bold type, rounded cards and album art, in three colour styles (Tide, the default, uses the logo's cyan; Cover colour follows the playing song; Soft mono is a softened black and white), with light and dark modes that follow the phone.
- **Everything you expect from a music app:** search, home feed, albums, artists, playlists, a library, offline downloads, synced lyrics, sleep timer, equalizer.
- **Comments on songs:** the song's own YouTube comments, readable without an account. Comments that mention a moment ("1:42") show as dots on the seek bar and jump there when tapped. Posting, replying and liking use your YouTube Music sign-in.
- **No server, no Frequency account:** everything runs on the phone; backup is a file you keep wherever you like.
- **Light on RAM and battery:** one player, no blur or heavy effects, nothing running in the background except music and downloads.

## Read the plan

| Document | What's in it |
|---|---|
| [docs/PLAN.md](docs/PLAN.md) | Goals, the full feature map, phases, decisions so far |
| [docs/DESIGN.md](docs/DESIGN.md) | Look and feel, colour tokens, every screen and how it's organised |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How playback, downloads, local data, syncing, backup and comments work |

## Quick facts

- **App id:** `com.daveans.frequency`
- **Tech:** Kotlin, Jetpack Compose, Media3 (ExoPlayer), Room, DataStore, Coil. No backend server
- **Licence:** GPL-3.0. Parts of the YouTube Music client are adapted from the earlier GPL-3.0 projects this app descends from; credits will be listed in the app's About screen.

## Building

You need JDK 17 and the Android SDK (Android Studio sets both up).

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # unit tests
./gradlew :app:lintDebug         # lint for every module
```

Debug builds install as `com.daveans.frequency.debug`, next to a release build. Release signing is described in [docs/SIGNING.md](docs/SIGNING.md); keys never go into git.

### Modules

| Module | Job |
|---|---|
| `app` | Activity, splash, navigation, the dock |
| `core:model` | Plain data types (Song, Album, Artist, Playlist, Comment, settings) |
| `core:innertube` | YouTube Music: search, suggestions, the `next` queue, stream links with the client fallback chain, NewPipe fallback |
| `core:player` | The Media3 playback service, stream resolving and cache, saved queue, and the screens' connection to it |
| `core:design` | Colour tokens, Inter Tight type, shapes, shared components, the logo |
| `core:database` | Room database (songs, search history, hidden comment authors) |
| `core:datastore` | Settings file and the remote config format |
| `feature:home`, `feature:search`, `feature:library`, `feature:player`, `feature:settings` | One per area of the app |
| `build-logic` | Shared Gradle setup for all modules |

Downloads live in `core:player` (they share its stream resolver and caches) rather than a separate `core:download` module; `core:sync` joins in phase 4. A daily CI job (`canary.yml`) checks search and stream links against the real YouTube Music.

## Licence

GPL-3.0. See [LICENSE](LICENSE) and [NOTICE](NOTICE) for credits.
