# Frequency

<img src="docs/brand/logo-mockup.png" alt="Frequency logo: a cyan-to-green f that flows into a sound wave, on a navy square" width="280">

A light, fast music app for Android, streaming from YouTube Music, with each song's YouTube comments and the moments people mention marked on the seek bar.

> **Status: planning.** No app code yet. This repository holds the plan the app will be built from.
> The previous app lives on as [`frequency-legacy`](https://github.com/daveans1/frequency-legacy).

## What Frequency is

- **Stack design:** bold black-and-white type, album art as the only colour, light and dark modes that follow the phone.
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
