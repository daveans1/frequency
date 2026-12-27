# Design

_Last updated: 26 December 2026_

Frequency uses the **Stack** look: heavy type, rounded cards, and album art as the main colour. The app follows the phone's light or dark setting, with a quick switch in the account menu. Light and dark share the same layout and only swap colours, so nothing moves when the theme changes.

## Colour styles

Pure black on pure white felt harsh (David, 13 December 2026), so the app has three colour styles, picked in **Settings › Appearance › Colour style**. **Tide** is the default. Every style keeps the cover-tinted player, the glow, the rounded cards and the navy logo tile; pages sit on an off-white, while the dock, sheets and dialogs stay white so they lift off the page. The comparison and screen previews are on the [colour plan canvas](https://claude.ai/artifact/EE45pshPKqRBxkeHwXrgn1).

- **Tide (default):** the logo's cyan becomes the accent, with navy-tinted ink and a cool off-white; dark mode is a deep navy, not black.
- **Cover colour:** soft neutral greys, and the accent follows the playing song's cover (picked once per song, faded in over 400 ms). Its shade is clamped so text and icons on it pass 4.5:1. Covers with no colour (black-and-white ones) and the time before anything plays use Tide's cyan.
- **Soft mono:** keeps the black-and-white idea, softened: warm paper instead of white, graphite instead of black, charcoal in dark mode. Only the cyan tab pill and album art bring colour.

**Where the accent goes:** the Play button (player, album and playlist pages, Search's top result, the card at the top of Home), the selected chip, segmented choices, primary buttons, and switches that are on are filled with *Accent*, with *On accent* for their icon or label. The seek bar, the mini player's progress line, other progress bars, the liked heart, shuffle and repeat when on, radio buttons and the Undo action use *Accent strong*. The Liked songs and Downloaded tiles on Library use *Accent soft* with *On accent soft*. The active tab pill is the accent at 18 %.

### Tide tokens

| Token | Light | Dark |
|---|---|---|
| Background | `#F5F7FA` | `#0D1321` |
| Text | `#141B2D` | `#EDF1F7` |
| Secondary text | `#5E6678` | `#97A0B3` |
| Surface (chips, cards, rows) | `#E9EDF3` | `#182033` |
| Placeholder | `#DCE2EA` | `#222B40` |
| Divider | `#E1E6ED` | `#1F283B` |
| Sheet and dialog | `#FFFFFF` | `#121A2B` |
| Mini player card, 97% opaque | `#FFFFFF` with an 8% navy hairline and a soft shadow | `#1B2438` with an 8% white hairline |
| Tab bar, 84% opaque | `#FFFFFF` with an 8% navy hairline on top | `#1B2438` with an 8% white hairline on top |
| Accent | `#1EC3F5` (brand cyan) | `#1EC3F5` |
| On accent | `#10182D` (brand navy) | `#0D1321` |
| Accent strong | `#0A7699` | `#4FD3FA` |
| Accent soft / on accent soft | `#CDEEFA` / `#075F7D` | `#14354B` / `#7FDCFA` |
| Player background | soft tint of the cover, default `#E9F2F7` | dark tint of the cover, default `#0F1A1F` |

### Cover colour and Soft mono tokens

| Token | Cover light | Cover dark | Mono light | Mono dark |
|---|---|---|---|---|
| Background | `#F7F7F5` | `#111113` | `#FAF8F5` | `#151412` |
| Text | `#1C1C1F` | `#F0F0F2` | `#262421` | `#F3F0EB` |
| Secondary text | `#67676D` | `#A0A0A8` | `#6F6A63` | `#A7A199` |
| Surface | `#ECECE8` | `#1D1D21` | `#F0EDE8` | `#22201D` |
| Sheet and dialog | `#FFFFFF` | `#17171A` | `#FFFFFF` | `#1A1917` |
| Dock | `#FFFFFF` | `#222226` | `#FFFFFF` | `#262421` |
| Accent / on accent | from the cover, white on it | from the cover, `#111113` on it | `#34312D` / `#FAF8F5` | `#ECE7E0` / `#1C1B19` |
| Accent soft | from the cover | from the cover | `#E3DED6` | `#35322E` |

The home-screen widgets use Tide's colours.

- **Type:** Inter Tight, ExtraBold for titles, Regular and SemiBold for body. Bundled with the app.
- **Shape:** 14–24 px corners on cards and sheets; pills for chips and buttons.
- **Touch targets:** at least 44 × 44 px everywhere.
- **No blur, glass or animated gradients**, which keeps drawing cheap on mid-range phones.
- **Player tint:** worked out once per track, on a background thread, from a tiny copy of the cover.

## Brand and app icon

The logo is a hand-drawn "f" whose crossbar flows into a sound wave, in a cyan-to-green gradient on a navy rounded square. Original mockup: [brand/logo-mockup.png](brand/logo-mockup.png). Vector redraw (phase 0): [brand/logo.svg](brand/logo.svg), with the Android icons in `app/src/main/res` and the in-app mark in `core/design`.

**Brand colours (sampled from the logo):**

| Token | Hex | Use |
|---|---|---|
| Brand navy | `#10182D` | Icon background, splash background |
| Brand cyan | `#1EC3F5` | Start of the gradient |
| Brand green | `#1CF0A0` | End of the gradient |

**How the brand fits the Stack look:** inside the app the brand shows as Tide's cyan accent and navy ink (see Colour styles). The brand gradient appears only where it marks "this is Frequency": the app icon, the splash screen, the first-run and sign-in screens, and the README. Inside the app the logo appears where you land, not where you browse: the mark and the "frequency" wordmark at the top of Home, and a small mark beside the Search and Library titles (David's request, 2 December 2026). It is not used on detail pages, sheets or the player, so the music stays the focus. The mark is always drawn on its navy tile, so it reads the same in light and dark. The other brand touch is the soft cyan pill behind the active tab, which slides and stretches between tabs (David asked for it in place of the dot, 9 December 2026). The dock follows the theme (a white card in light mode, David's request on 12 December 2026, because the black dock clashed with white pages); the cyan pill is a soft tint, so it reads on both. Where brand colour is used as text or a thin line on the light page, it is the deeper `#0A7699`, which passes 4.5:1. This keeps the logo special and the music the focus.

**Turning the mockup into production files (phase 0):**

1. **Redraw as a vector (SVG):** the "f" and wave as one smooth stroke path with round caps, a linear gradient from cyan to green, on a navy square. The neon glow is dropped or kept very faint, because glows turn blurry at small icon sizes.
2. **Android adaptive icon:** background layer = flat navy; foreground layer = the stroke, kept inside the central 66 % safe zone so no launcher shape (circle, squircle, teardrop) cuts it.
3. **Themed (monochrome) icon:** the same stroke as a single flat colour, for Android 13+ themed icons.
4. **Splash screen:** Android 12+ splash API with the foreground on navy, animated (David's request, 16 December 2026): a white highlight runs down the "f" and along the wave while the wave beats twice, then a short rest, in a 1.2 s loop that Android draws while the app starts. The highlight is empty at the start and end of each pass, so the splash can close at any moment and still look like the icon. It never stays up longer for the animation, and it goes the moment Home is drawn, with no exit animation, so it never covers Home (David's request, 16 December 2026: an exit fade could make the splash show again over Home). Android 8 to 11 show the still logo. While Home's music loads, a cyan-to-green band flows through the "frequency" wordmark (deep cyan and deep green on the light page), stopping when the music arrives or after 15 s; when the music arrives the mark gives one small beat. The same band flows through the "Search" title while Trending, moods or a search load, and through the "Library" title while the library syncs with YouTube Music (David's request, 16 December 2026). With "Remove animations" on, both stay still.
5. **Notification icon:** a white, single-colour simplified "f" wave for the status bar.
6. **Small-size check:** test at 48 px and 24 px; if the wave's fine peaks merge, use fewer, wider peaks in the small versions.
7. **README and store art:** a 512 px PNG export, plus a wide banner with the logo and wordmark.

## How the app is organised

- **Three tabs:** Home, Search, Library, shown as icons in a see-through bar across the whole bottom of the screen. The page passes faintly behind it. The mini player is a card of its own that floats just above the bar, nearly solid, with the glow running around it alone (David's request, 26 December 2026, in place of one floating dock that held both). There is no blur behind either: it would cost smoothness while scrolling.
- **Your photo, top right of every tab,** opens the account menu as a bottom sheet.
- **One options sheet for every song:** the player's More button, the three dots on any song in a list, and a long press on any song anywhere open the same sheet, which includes Details. A long press on an album, playlist or artist opens a matching sheet: Play, Shuffle (Start radio for an artist), Play next, Add to queue, Add to playlist, Download, Save to library, Share, Go to artist.
- **Progressive disclosure:** only what you use every few seconds is big on screen; occasional actions live one tap away.
- **Icons without labels where the meaning is familiar** (tabs, player tools). Each has a screen-reader name and shows its name on long press. Lists (options, account menu, settings) keep their words.

### Held sideways
David's request, 26 December 2026. A phone on its side is wide and only about 360 dp high, so what is stacked upright goes side by side. This applies below 480 dp of height with at least 480 dp of width; tablets and narrow split screens keep the upright layout.

- **Tabs:** a see-through bar down the start edge, 76 dp wide, with the three icons under each other in the middle. The mini player keeps the bottom, beside the bar. Pages keep clear of the camera cutout and of a navigation bar at the side.
- **Now playing:** the cover on one side, as high as the screen, and everything else beside it. The title has one line, the Song / Video switch takes the place of "Playing from …", and the tool row is lower. Very large text stops growing at 1.3× here (the tools then show only their icons). An error card takes the seek bar's place, and if the rest no longer fits it scrolls.
- **Music video:** turning the phone while a video plays in the open player shows it full screen, and turning it back returns to the player. Full screen opened upright still turns the picture by itself.
- **Lyrics:** the song, seek bar and controls in a column at the start, the lines beside them over the full height. Turning the phone keeps the current line in view.
- **Up next and Comments:** open at full height at the end of the screen, over the controls, so the cover stays in view. Up next leaves out the playing song. While typing a comment only the comments and the composer show.
- **Pages:** an album, artist or playlist has its cover beside its title and buttons. Search has its field next to its name. Tiles are a little smaller and more of them fit in a row, fewer with large text.
- **Popups:** every sheet scrolls, so its last row can always be reached, and is at most 640 dp wide in the middle of the screen.
- **Tour:** the card goes next to the lit icon, level with it.
- Turning the phone moves the player's parts and builds nothing anew, so a video plays on.

## Screens

### Home
Reworked on 27 December 2026 (David's request: "a proper rework on the entire content and categories and display fashion"). Before that every section was the same row of square covers, in whatever order YouTube Music sent them.

- **Top:** logo mark and wordmark, account photo, then the greeting as the page's title.
- **Categories:** For you, New (albums and singles that just came out as a grid, then music videos), then YouTube Music's moods. Podcasts are left out, because the app doesn't play them. Each category has a page of its own; Jump back in and the phone's own sections are only on For you.
- **The card at the top** is a mix picked at random (David's request, 27 December 2026; it used to be the first mix in the feed, so always the same one). It changes when the app is opened again after five minutes or more, on a pull to refresh, and with its arrows button, and while the app runs it never picks the same one twice in a row. It doesn't change while scrolling or coming back to Home. With fewer than three mixes on Home, its other playlists can be picked too. Behind it lies a wash of the cover's colours: the cover at six pixels, stretched, so nothing is blurred.
- **Jump back in:** the last 20 songs as small cards, three to a column and two columns in view, scrolling sideways, with a History link.
- **For you, in order:** Quick picks (or Recommended for you when there are none), mixes, Because you played, Your artists (the ones played most lately), new albums, Recommended for you, then the rest of YouTube Music's shelves with two of a kind kept apart, and Rediscover (liked songs not played lately) among them. A song shown higher up isn't shown again. The order is only set once everything Home starts with has loaded, with placeholders until then, so sections never jump.
- **A section's look follows from what's in it,** which works in any language: songs as a list, four to a page; mixes as bigger covers on a pile; music videos widescreen; artists round; everything else a row of covers.
- **Someone YouTube Music doesn't know yet** gets next to nothing from it in some countries. For you then adds the country's chart and new releases.
- YouTube Music's "Song mixes" row is left out, because Start radio in a song's menu does the same (David's request, 26 December 2026).

### Search
- **Browsing:** search field, Trending, then YouTube Music's moods and genres. No recent searches here.
- **Search bar tapped, nothing typed (David's request, 26 December 2026):** Recent searches take the page (each removable, plus Clear all). Back, or running a search, puts them away. With no recent searches the page stays as it is.
- **Moods and genres (David's request, 26 December 2026):** each section shows six tiles, the most popular ones first, then "Show all 24" with an arrow, which opens the rest in place; "Show less" folds them again. A section of eight or fewer shows them all. A tile is a plain card with the name over its own sound wave, drawn in the accent like the wave in the logo: always the same for a genre, slow for calm ones, tight for loud ones. No other colour (YouTube's mood colours clashed with the Stack look; David, 4 December 2026).
- **Trending (David's request, 13 December 2026):** a row of numbered covers from YouTube Music's charts for the content country: "Trending 20" where the country has it, otherwise the daily top music videos (Global for countries YouTube has no charts for). The chart's name shows under the title. Tapping a song plays the chart from there, a long press opens its options, and See all opens the whole chart as a playlist. Pull to refresh loads it again. If it can't load, the row is left out.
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
Song header, then three quick actions (Add to playlist, Download, Share), then Start radio, Go to album, Go to artist (with several artists, a second sheet asks which one; so does tapping the names on the player), Sleep timer, Equalizer, Song details (quality and source), Not interested.

**Not interested** (David, 26 December 2026) works on songs, albums and artists, and hides them wherever the app suggests music: Home, Trending, moods, mixes, radio and autoplay. An artist takes their songs, features and albums with them; a song takes its music video and other releases. It also leaves the queue, with Undo. What the person asks for or keeps still shows it: search, an album or playlist they open, Liked songs, their own playlists, downloads and history. On something already hidden the row says "Suggest again". Album and artist pages have the same menu behind three dots at the top.

### Comments
A sheet over the player showing the song's **YouTube comments**: count, sort by Top / Newest / By time, and a small "Comments from: Song · Music video" switch as the first row of the list when the song has a linked music video (it scrolls away with the comments and changes only the comments shown; the app plays audio only and has no video player). Each comment shows avatar, name, the moment it mentions (if any, tap to jump), age, text, Reply and like. Names are small and grey so the comment itself leads (David, 11 December 2026). The composer is one line: the text, an "At 2:21" toggle (off by default, lit when on) and Send. When on, the comment starts with that time: it follows the song until you start typing, then stays put. "Posts publicly on YouTube as @handle" shows under the text from the moment the keyboard opens. Long-press a comment (or its three dots) for Report to YouTube, Hide this person (on this phone), Copy text, and Delete on your own. Anyone can read without signing in; the composer is then one line, "Sign in to post, reply and like", with Sign in.

The comments get the screen (David, 25 December 2026): the sheet opens at half the screen, with the song still in view, and scrolling or dragging up takes it to just under the status bar before the comments themselves move (David, 26 December 2026). The composer stays in view at both heights, and typing opens the sheet fully. There is one line above the comments (sort chips and the count, no title) and one below (the composer). Both bars are see-through and the comments scroll behind them: the sheet's colour as a gradient, 98% at the outer edge, about 82% behind the controls, then fading out over 20 dp. It is a gradient, not a blur, so it keeps the "no blur" rule.

**Replies** hang from their comment (David, 26 December 2026): a thin line runs down from the comment's picture and branches off to each reply. Replies start where the comment's text does, with smaller pictures and text and less space between them than between comments. When a reply starts with someone's @name, the name is in the accent. "87 replies" on the comment turns into "Hide replies" while the thread is open, and the thread ends with "Show more replies" and "Hide replies".

### Library
Title with New playlist and account photo, filter chips (All, Playlists, Albums, Artists), Liked songs and Downloaded tiles, then recent items with a downloaded marker and a three-dot menu.

### Account menu (from your photo)
Header with your YouTube name and @handle (or "Sign in to YouTube Music" when signed out), Listening history, Downloads, an Appearance switch (System / Light / Dark), Settings, Help and feedback, Sign out. There is no Frequency profile or inbox: comments and their replies live on YouTube.

### Settings
A search field at the top finds any page or setting by its name, its description, the page it is on, or everyday words ("dark mode", "data saver", "subtitles"). Each result says where the setting lives ("Playback and audio › Sound"); tapping one opens that page, scrolls to the setting and lights it up for a moment. Back clears the search first (David, 13 December 2026).

Every page is made of small groups: a short grey label, the rows on one rounded surface card with hairlines between them, and sometimes a short note under the card. The main page, top to bottom (David, 13 December 2026):
- **Quick settings:** Play music videos, Videos on Wi-Fi only, Download on Wi-Fi only, Storage limit
- **Listening:** Playback and audio, Music videos, Downloads and storage
- **Personalise:** Appearance (theme, colour style, player colour, glow), Home and search (content language and country, hide video-only results), Comments (comment dots, hidden people)
- **Your data:** Listening history and privacy (pause, clear, the "Not interested" list), Backup and restore (back up now, weekly backup, restore)
- **Frequency:** Take the tour, About (version, updates, source code, the developer, licences, privacy)

Planned, not built yet: Accounts (YouTube Music sign-in lives in the account menu for now), Lyrics, Connected apps (Android Auto, Last.fm).

### Settings › About › What's new

When there's an update, the Updates card says what it brings in plain sentences (David, 25 December 2026): everything since the installed version, not only the newest one, grouped as **New**, **Improved** and **Fixed**. It starts with five changes and "Show all 12 changes", so the Update button stays near. No version-by-version list, links or author names. The sentences come from `CHANGELOG.md`, whose top says how to write them.

### Settings › Playback and audio
Autoplay similar songs, then streaming quality on Wi-Fi and on mobile data (Auto / Normal / High, with data use per hour), Sound (normalize volume, skip silence), Fade between songs, and under Advanced the Streaming method (its own page: Automatic / choose a client / Piped proxy, with a short note that Automatic is best for most people). "Hide video-only results" moved to Home and search. Still planned: gapless playback, equalizer (opens the phone's), resume when headphones connect.

### Album, Artist and Playlist pages
One shared layout: back and More at the top, the cover (round photo for an artist, a 2 × 2 mosaic for your own playlist), an ExtraBold title, one line of details, then one row of actions: secondary actions as icons on the left (Save, Download, Share; Start radio on an artist; Edit and Add songs on your playlist), Shuffle and a big round Play on the right. Then the songs, each with a three-dot menu. An artist page adds Top songs and an "Albums and singles" row. Your playlist adds "Find in playlist", a sort button and downloaded markers.

### Up next
A sheet over the player: the playing song highlighted, "Next in queue" with Shuffle, Repeat and Clear, a drag handle on every song (swipe a song to remove it, with Undo), then an "Autoplay similar songs" switch and a faded preview of what autoplay will add.

### Lyrics
A sheet on the player's cover tint. It opens over half the screen, with the cover (or the playing video) still in view above and a little darker, and it can still be used there. Pulling up, scrolling the lines up or the full screen button in the header takes it to the whole screen; the same button, a pull down or Back takes it back to half, and once more closes it (David, 26 December 2026). At half the header has Play or Pause, since the player's own buttons are covered; in full the small cover is there instead and a seek bar and controls are at the bottom. On a phone held sideways, or in a split screen too low to share, lyrics are always full screen.

Small song header, synced lines in big ExtraBold type with the current line larger and full-contrast (word by word as it is sung, when the words' times are known), tap any line to jump, a compact seek bar and controls at the bottom, and a small "Lyrics from LRCLIB" credit after the last line. The lines fill the screen and pass behind the header and the controls, where they go faint (about 16%, less towards the edges), as the comments do behind their bars (David, 26 December 2026). More holds text size and "Report wrong lyrics".

### Comments: signed out, and turned off
- **Signed out:** comments read normally; the composer is a single line, "Sign in to post, reply and like", with a Sign in button.
- **Turned off:** "Comments are off for this song" with one action, "Show music video comments" when a linked video has them.

### First-time tour
The first start after installing takes you through the app in six short cards (David's request, 25 December 2026). The page dims, a cyan ring lights up the thing being explained and a card beside it says what it's for, while the tour opens the tab it talks about:
1. **Welcome:** the logo, "Welcome to Frequency", and Show me.
2. **Home, 3. Search, 4. Library:** the tab's icon in the bar at the bottom.
5. **Your account:** the photo, top right.
6. **Now playing:** the mini player when a song is loaded, otherwise a card on its own (a new install has nothing playing yet). It shows the player's four tools with their names: Lyrics, Up next, Comments, More.

Next, or a press on the lit thing, moves on; Back goes to the stop before; Skip ends the tour for good. The rest of the page doesn't react meanwhile, and screen readers read only the card. The card never covers what it explains, and scrolls at very large text sizes. Someone who updates from an earlier version doesn't get the tour; **Settings › Take the tour** runs it any time. The app still loads Home behind the first card.

### Sign in to YouTube Music
Opens only when you try to comment or turn on sync. Says everything works without it, lists what signing in adds (library sync, posting comments, history and recommendations), and three plain notes: you sign in on Google's own page and the sign-in stays encrypted on the phone; comments are public on YouTube under your channel name; YouTube can rarely flag accounts used in unofficial apps. Buttons: "Continue to Google sign-in" and "Not now".

### Offline, empty and playback blocked
- **Offline (Home):** a slim "You're offline. Showing downloads." banner, categories and the card at the top greyed out with "Needs a connection", then Your downloads. The mini player keeps playing downloaded music.
- **Empty (Library):** "Songs you like show up here" and "Find music". The dock has no mini player because nothing has played yet.
- **Playback blocked (Player):** a card "Playback is down right now" with the reason in plain words and "Try again". It shows only after the app has tried every streaming method several times by itself.

## Motion and gestures

Motion explains where things come from and where they go. It never decorates, and it only moves what the GPU can move cheaply.

**Timing and easing**

| Kind | Duration | Easing |
|---|---|---|
| Small feedback (press, toggle, like, play/pause icon) | 120–150 ms | Standard |
| Content changes (tab switch, placeholder to content, banners) | 150–220 ms | Emphasized decelerate in, accelerate out |
| Big moves (open a page, sheets, player expand) | 250–320 ms | Emphasized |
| Anything you drag (player, cover, sheets, queue rows) | Spring, no fixed time | Damping 0.85–1, medium stiffness; picks up the finger's speed on release |

**Navigation**
- Switching tabs: a quick crossfade (150 ms), no slide, because tabs are side by side, not stacked. Each tab keeps its scroll position.
- **Opening a page from a cover or card (David's request, 26 December 2026):** the page grows out of what you tapped in 320 ms. Its own cover starts exactly on the tapped cover and glides to its place while the page unfolds around it; the page behind stays still and dims to 40%. Back does the reverse in 260 ms, into the same cover. It covers albums, playlists, artists, Liked songs, Downloads and moods.
  - **Smooth on any phone (David's report, 26 December 2026):** nothing slow is built while the page moves. The song list and anything that loads wait for the page to be open, behind placeholders that hold still. The page moves as one picture the phone only scales, and the one behind isn't drawn again.
  - The tapped cover shows on the page from the first frame, until the sharper one arrives.
  - If the page was scrolled so its cover is out of sight, the whole page shrinks into the tapped cover. If the phone was turned in between, the page only fades.
- Opening a page any other way (See all, a menu, the player, Settings): it slides in a short way (about 24 dp) from the end edge while fading in. Going back reverses it.
- Predictive back (Android 14+): the page follows the back swipe, shrinking towards the cover it came from (or fading and shifting if it didn't come from one), and only leaves when you let go; cancelling puts it back.

**Player**
- The mini player turns into the full player (David's request, 26 December 2026: "not like I'm pulling a whole new page"). Its card grows to fill the screen, its top edge under your finger, and every part of it goes gradually to the place of its counterpart: the small cover grows into the big one, the title and artist slide out from beside it to under it, play and next move to the controls, and the progress line becomes the seek bar. What only the full player has fades in around them, and the tab bar sinks away (sideways, out of the start edge). Held sideways the words and the progress line stay beside the cover all the way as it grows. On release it finishes opening or springs back, based on how far and how fast you moved. A tap plays the same movement in about 350 ms; dragging down, or Back, plays it in reverse.
  - The full player is built out of sight shortly after a song loads, and nothing is composed or laid out again on the way: parts are only shifted, scaled and faded. A video starts once its cover has landed.
  - The small cover fills the big one's place until the full picture is there. Without a connection it stays, and the full one is fetched when the phone is back online.
- Swiping the mini player down about its own height stops playback and clears it, with a haptic tick at the line. Sliding back up before letting go cancels.
- **Swipe the cover to skip:** the cover follows your finger sideways and the cover you're heading to (next on a swipe left, previous on a swipe right) rises from 92% size behind it. Let go past a third of the width, or with a flick (400 dp a second, after at least 24 dp), and it skips; moving back towards the centre cancels, and anything else springs back, so the cover never rests off-centre. With no song on that side it only gives a little. The gesture locks to one direction after the first few pixels, so a downward drag closes the player and never skips by accident. A light haptic tick confirms the skip. The previous and next buttons play the same card animation.
- Like: the heart pops (1 → 1.2 → 1) with a haptic tick. Play and pause morph into each other.
- Seek bar: the thumb grows while you drag it. Comment dots fade in once comments load. A light tick plays when scrubbing passes a comment dot.
- **Little room left** (an error card, a small phone, a two-line title): the cover gets smaller and stays centred. It never lies over the Song/Video switch or the title. The error card takes the seek bar's place and stays low, with its one button beside the words (under them at very large text sizes), so on most phones the cover keeps its size.
- Cover tint: the player background fades to the new song's tint over 400 ms.
- Lyrics (David, 27 December 2026: smooth and buttery; no pop on words, and no zoom going from letter to letter): nothing springs back while a line is sung, and nothing bounces.
  - **Light:** when the words' times are known, each place brightens over about 0.4 seconds as the voice passes, so a wide, soft light runs through the line.
  - **Letters** float up 2.5 dp as they are sung, over 0.9 seconds, and stay up until the line is over. Then they settle together.
  - **Long notes** (a word held for 0.85 seconds or more, and 0.14 for each letter) go up as one, slowly grow 3.5% and glow, and ease back.
  - **Lines:** the new line glides to its place a moment before it is sung and grows from 92% to its full size. The lines under it follow one after another, 50 ms apart. A line that comes early joins the move that is under way.
  - Slow movements are drawn between whole pixels, or they would go in small steps.
  - In scripts with joined letters (Arabic, Hindi and others) a word moves as one. "Remove animations" keeps the light and drops the rest. Captions on a video show the words still to come at 62%, with no movement.

**Lists**
- **Reorder the queue:** press and drag a song's handle. The row lifts (slightly larger, darker surface), the others slide out of its way, and a haptic tick marks pick-up and each new slot.
- **Swipe to remove** (queue, playlist, history): the row slides out, the list closes the gap, and an Undo snackbar shows for 5 seconds. In the queue the row follows only a clearly sideways finger, and goes when let go past 45% of its width, or past 25% with a fast flick; anything less springs back.
- **Pull to refresh** on Home, Search, Library and album, artist and playlist pages (David's requests, 16 December 2026; feel taken from Telegram and Snapchat):
  - **Tabs with a header (Home, Search, Library):** the header stays at the top and the page below it comes down with your finger, with rubber-band resistance. The logo leaves its place beside the title, grows a little (to 42 dp) with a soft shadow and drops into the middle of the space that opens under the header, while the title slides left into the logo's old place. Both move one-to-one with the pull, never ahead of the finger (David's request, 16 December 2026). The logo turns into the wire (see Loading) gradually along its flight, starting the moment it leaves its place, so it arrives as the wire; on the way back it turns back into the icon the same way (David's request, 25 December 2026).
  - **Pages without one (album, artist, playlist):** the whole page comes down and the logo draws itself in the space above it, the "f" first and then the wave.
  - **Release point (84 dp):** a haptic tick and a small beat. Let go there and the page springs to its loading spot, 76 dp down. Let go earlier and it springs back.
  - **Loading:** the logo turns into a wire over 0.4 s. The navy tile fades, the logo grows by 30 %, and the strokes thin and dim. A cyan-white-green band flows through them left to right every 1.6 s while the wave line gently breathes. It shows for at least 0.9 s so it never just flickers. When the new data arrives it turns back into the icon, the page springs back up and the logo settles into its place.
  - **Keep pulling:** while it loads you can pull again, just for the feel of it. The pull is firm: it gives about half your finger's travel up to the release point, then stiffens, and never goes more than 56 dp past it (David's request: not too far). Letting go springs the page back to the loading spot, and it never starts a second refresh.
  - **Only a pull moves anything:** a refresh the app starts by itself (Library syncing in the background) leaves the logo in its place and the page still; the title's colour flow shows it's loading (David's request, 16 December 2026).
  - The current content stays on screen and updates in place; nothing blanks out. With "Remove animations" on, nothing loops or beats.
- **Bounce on every page (David's request, 26 December 2026: the feel Search's moods and genres have):** when you pull a page down, its top part moves exactly with your finger and everything under it trails behind on a soft spring (critically damped, stiffness 400), catches up while you hold, and swings back last when you let go. A fast pull never closes the space between them by more than 14 dp, so nothing covers the text above. The top part is the greeting on Home, the filters in Library, the search field on Search's results, and the row with the back arrow elsewhere.
  - **Home's categories (All, Relax, Energize and so on; David's request, 26 December 2026):** besides moving with the page, each one follows it on a looser spring of its own (damping 0.35), a little slower for each next one, so a pull and its release run through the row as a ripple. They swing a few dp past their place and settle within about a second, never more than 12 dp from the row, so they stay clear of the title and the cards. The first time they show, they also bounce in one by one, as in a menu; never again on Back.
  - **Pages with nothing to refresh (Settings, Downloads, Library while signed out):** the same pull and bounce, with no logo and no tick.
  - Sheets and the player keep their own drag, because pulling them down closes them. With "Remove animations" on, the page moves as one piece.
- **Popups and lists bounce in (David's requests, 26 December 2026):** when a sheet or menu opens, its rows rise into place one after another, each on a soft spring (damping 0.58): from 48 dp below (20 dp in a small menu), fading in over 120 ms and growing from 94%, about 10% past its place, then still. The second row sets off 35 ms after the first and the gaps shrink from there, so even a long list is in place within about 0.7 s, and every row can be tapped while it moves. The heading at the top glides without the bounce; the three tiles in the options sheet come one by one from the start edge.
  - It covers the account menu, every options sheet, Add to playlist, the download sheet, details, sleep timer, equalizer, Up next, the language and country lists, and every three-dot and sort menu. Comments don't, since they are for reading. Rows that unfold inside a menu (channels, hold speeds) bounce in the same way.
  - The same wave plays on pages that are lists: See all, playlists, Liked songs, history and Downloads, once their songs have loaded, and on the moods and genres that Show all adds. It plays when the page opens, never when Back returns to it, and not on a page that grows out of its cover, which has its own way in.
  - Rows fade without an off-screen picture each, to spare slow phones. The motion itself isn't cut down for them (David, 26 December 2026).
  - With "Remove animations" on, everything is in place at once.
- **Header logo size:** 36 dp beside Home's wordmark, 34 dp beside the Search and Library titles (David's request, 16 December 2026: the old 32 and 26 dp read too small).

**Loading and reloading**
- First load: grey placeholder shapes in the layout of the real content, gently pulsing (opacity, about 1 s cycle), then a 150 ms crossfade to the content. No spinners in the middle of the screen.
- Covers fade in over 120 ms when they come from the network, and appear at once when they are already in memory, so scrolling back never flickers.
- Errors appear in place of the part that failed, with Try again. Retrying turns that part back into placeholders, not the whole screen.
- The playback and offline banners slide down from the top in 200 ms and push content down rather than covering it.

**Haptics**
Light ticks only, and only where they confirm something: like, long press, a committed swipe-to-skip, reorder pick-up and slot changes, passing a comment dot while scrubbing. They follow the phone's own haptics setting.

**Reduce motion**
When the phone's "Remove animations" setting is on (animator duration scale 0), every animation above becomes an instant change. The card stack stays still, the tint switches at once and placeholders stop pulsing. Gestures still work and snap to their result. The app reads this setting once at start and whenever it changes.

**Keeping it cheap**
- Only position, scale and opacity are animated, through Compose graphics layers, so moving things never triggers a fresh layout or recomposition each frame.
- Scroll-linked and drag-linked values are read in drawing or layout lambdas, not in composition.
- No blur, glass, animated gradients, Lottie files or video backgrounds. One animation driver per gesture.
- The home feed and the player are checked for dropped frames with benchmarks and Baseline Profiles in phase 4b.

## Design rules (from the design review)

These rules apply to every screen, in light and dark.

**Layout and reach**
- **Aura (12 December 2026):** while a song plays, a thin line of light in the cover's colours runs slowly around the dock's edge (one turn every 14 seconds) with a faint halo that breathes. It fades in on play and out on pause, stops completely when nothing plays, and holds still when the phone's animations are off. It's drawn only in the draw phase, so it never recomposes the dock. The Now playing widget gets the same colours as a still 2 dp edge while playing, since a widget can't animate. The same glow also runs around the playing song's cover wherever it shows (song rows, tiles, Jump back in, search's top result, Up next) and around the album, playlist, artist, Liked songs or Downloads it was started from: its tile, row and page cover (David's request, 12 December 2026). Rows get a tighter edge and halo than big covers. Settings › Appearance › Glow while playing turns all of it off.
- Every scrolling list gets bottom padding equal to the dock's height, so the last row is never hidden behind it.
- The mini player only appears once something has played. Swiping it down stops playback and clears it.
- Phone-first. A phone held sideways has its own layout (see Held sideways). On tablets and foldables, content is centred with a maximum width.
- Right-to-left languages mirror the layout. Playback icons (play, next, previous) do not flip.

**Touch and gestures**
- Every control has a touch area of at least 48 × 48 dp, even when it looks smaller: the seek thumb, the comment dots area, chips and small icons.
- The comment dots above the seek bar are for looking only. Tapping near them seeks as usual, so a tiny dot can never be hit by mistake.
- Swiping the cover skips only after a clear horizontal drag (a third of its width) or a sideways flick, so a vertical swipe to close the player or the system back gesture never skips a song by accident. Previous and next buttons stay visible.
- Back (including Android 14's predictive back) closes sheets first, then the player, then goes back a screen.
- **Back returns to exactly where you were (David's request, 26 December 2026):** the same page, scrolled to the same spot. Each tab keeps its own open pages; once those are done, Back goes to the tab you came from, with whatever was open on it. A page opened from the full player (its artist, album or source) goes back to the page under the player, which stays closed: bringing the player back felt redundant (David, 27 December 2026). Each tab is gone back to once, so Back always leaves the app in the end.
- Removing something (from the queue, a playlist, likes, history) shows an Undo snackbar for 5 seconds instead of asking "Are you sure?". Only actions that can't be undone ask for confirmation: Clear all history, Delete downloads, Delete account.
- A light haptic tick on like, on a long press, and when a swipe-to-skip commits.

**Icons without labels**
- The active tab is shown by a filled icon **and** a small brand-coloured dot under it, never by colour alone, so it works for colour-blind users and in grayscale.
- Every icon-only button has a screen-reader name and shows a tooltip on long press.
- At very large text sizes (above 150%), the bottom tabs and the player's tool row show their labels under the icons, because icons alone get harder to scan.

**Text and colour**
- Body text contrast at least 4.5:1; large titles at least 3:1. The player's cover tint is clamped (very light in light mode, very dark in dark mode) so text on it always passes, whatever the cover.
- **Details lines (David's request, 25 December 2026):** facts under a title ("Album, Adele, 2011") are parted by a short thin line, never a dot. Strings still join them with " • "; `DetailsText` draws the line. Under a page's title the numbers and the maker are SemiBold in the text colour. Downloads, which is all counts, shows them as figures side by side: a big number over a small label (`HeaderStats`). A detail never breaks across rows: "1 hour, 13 minutes" moves to the next row whole.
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

- Large-font layouts (200% text size) for every screen.
- Loading placeholders (grey shapes) drawn for Home, Search results and the album, artist and playlist pages.
- The "Sign in to YouTube Music again" banner and the "song unavailable" message, drawn in place (described in the states table above).
