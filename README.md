# Suhub

Suhub is an Android video and audio downloader built on yt-dlp and ffmpeg, with a built-in browser, a media library and a player. It is written in Kotlin with Jetpack Compose and Material 3.

## Features

### Downloading

- yt-dlp engine with ffmpeg for merging and audio conversion, prepared in the background at app start
- Link preview with thumbnail, title, channel, duration and size
- Video and audio modes
- Format and quality picker with the formats yt-dlp reports: resolution, container, bitrate and size
- Audio conversion to m4a, mp3, opus or flac
- Playlist support: read the playlist, pick the items you want, choose video or audio, then queue them in order
- Subtitles: off, auto or chosen languages, embedded into the video or saved beside it
- Filename templates with {title}, {channel}, {quality}, {ext}, {date} and {index}, with a live example
- Engine controls in Tools: status, yt-dlp version, retry, manual update, and a daily background update check

### Queue and downloads

- One central queue shared by the Home tab, the Browser and imported link lists
- Two downloads at a time
- Pause and resume the queue, cancel, retry failed items, and move waiting items up or down
- Background downloads through a foreground service with a progress notification
- Progress, speed, a live speed graph and ETA on each running item
- Fragments: 1, 2, 4 or 8 parallel connections for yt-dlp fragments and for direct files that answer HTTP range requests, with resume and retry per segment and a fallback to one stream
- Duplicate check: a link and format already waiting, running or finished is skipped with a note
- Connection timeouts are reported as Connection timed out, with a fresh attempt per segment
- Speed limit (512 KB/s up to 5 MB/s, or unlimited) and a Wi-Fi only mode that waits for Wi-Fi and requeues when it drops
- Free space check before a download starts
- Files saved to Movies/Suhub, Music/Suhub or Download/Suhub, using MediaStore on Android 10 and above
- Temporary files removed after every finished, failed or cancelled download
- Export the active queue links to a text file and import links from one
- Scheduled start: pick a time and the queue starts on its own if it has waiting tasks, with a Scheduled for HH:MM line on the Downloads tab
- Checksum check when the source gave a hash for the exact file (a digest header on a direct download or a hash on the yt-dlp format of a single file); the row is marked Checksum verified, and a mismatch fails the row
- Download history kept separately from the queue and shown in Tools

### Browser

- In-app WebView browser with up to eight tabs and session restore
- Private tab: no cookies and no history
- Back, forward, reload and stop, with an address bar that takes a search or a URL
- Start page with search, frequent sites, bookmarks and recent history
- History (up to 1000 entries) and bookmarks
- Search engine choice: Google, Bing, DuckDuckGo, Startpage, Yandex or YouTube
- Ad blocker: bundled host list, path and query rules, cosmetic hiding of ad slots and anti-adblock overlays, and script stubs so pages do not detect the blocker
- Per-site shield toggle with a blocked-request counter for the page
- Media detection on pages: MP4, WEBM, HLS and DASH streams, MP3 and M4A (up to 40 items per page), each queued with the page's Referer, user agent and cookies
- Direct file links (mp4, mp3, zip, pdf, apk or Content-Disposition responses) queued straight for HTTP download

### Library and player

- Library with Video and Audio sections, file count, search, and sorting by newest, oldest, largest or name
- Row actions: play, open with another app, share, rename and delete
- Built-in player on AndroidX Media3: play and pause, seek slider, ±10 seconds, playback speed from 0.5x to 2x, subtitle track picker, full screen with landscape, picture in picture where supported, resume position, and next or previous through the played list

### Tools

- Engine card with status, yt-dlp version and update
- Storage card with app, cache and temporary sizes and a clear-temp action
- Download options: speed limit, fragments, Wi-Fi only, export links and import links
- Filename template card with live example and reset
- Download history card
- Settings: light theme, search engine, embed subtitles, subtitle languages
- About card with the app version and engine

## Install

Download the APK from the [Releases](https://github.com/knight172004/suhub/releases/latest) page. Release files are named `suhub.v<version>.apk` for the signed build and `suhub.v<version>.debug.apk` for the debug build.

- Android 8.0 (API 26) or newer
- arm64-v8a devices
- Allow installs from unknown sources when the system asks

## Build

Requires JDK 17, the Android SDK with platform 34 and build-tools 34.0.0, and Gradle 8.7. The Gradle wrapper is not committed; CI uses Gradle 8.7.

```
gradle testDebugUnitTest
gradle assembleDebug assembleRelease
```

The release build is signed with a keystore decoded in CI from the `SUHUB_KEYSTORE_B64` secret, with the password in `SUHUB_KEYSTORE_PASSWORD` and the key alias in `SUHUB_KEY_ALIAS` (default `suhub`). Without the secrets, `assembleDebug` still produces a debug APK. The workflow in `.github/workflows/build.yml` runs the unit tests, builds both APKs, checks the release signature and publishes a release on pushes to `main`.

## Project structure

```
app/src/main/java/com/suhub/app/
  Engine.kt              yt-dlp and ffmpeg setup, version, updates
  DownloadService.kt     foreground download service with two workers
  DirectDownloader.kt    plain HTTP downloads for direct files
  Queue.kt, QueueState.kt, QueueStore.kt, QueueCodec.kt
                         central queue, state machine and persistence
  Models.kt, Format.kt, Formats.kt, Playlist.kt, PreviewReader.kt
                         link probe, formats and playlist parsing
  Templates.kt           filename templates
  Prefs.kt               settings storage
  Files.kt               saving to MediaStore, sizes, temp files
  HistoryStore.kt, LinkImport.kt, Library.kt, Net.kt, Positions.kt,
  Renames.kt, SpeedLimit.kt, Thumbs.kt, Urls.kt, Tokens.kt,
  Checksum.kt, Schedule.kt, ScheduleReceiver.kt,
  Transfer.kt, Segments.kt, Duplicates.kt, Fragments.kt
  browser/
    BrowserController.kt, BrowserClient.kt, BrowserTab.kt, BrowserBridge.kt
    BrowserStore.kt, BrowserUrl.kt, BrowserScripts.kt, BrowserDownloads.kt
    Blocker.kt, MediaClassifier.kt, SearchEngine.kt, SniffStore.kt, HeaderScope.kt
  ui/
    SuhubRoot.kt, Theme.kt
    HomeScreen.kt, DownloadsScreen.kt, LibraryScreen.kt, PlayerScreen.kt
    BrowserScreen.kt, BrowserStartPage.kt, BrowserStartPageSections.kt
    BrowserListsOverlay.kt, BrowserMediaOverlay.kt, BrowserTabsOverlay.kt
    FormatSheet.kt, PlaylistPicker.kt
    ToolsScreen.kt, ToolsEngineCard.kt, ToolsStorageCard.kt, ToolsDownloadsCard.kt
    ToolsSettingsCard.kt, ToolsHistoryCard.kt, ToolsAboutCard.kt, ToolsSearchPicker.kt
app/src/main/res/      colors, themes, strings, drawables, adaptive launcher icon
app/src/main/assets/   bundled ad-block host lists (blocklist.1 to blocklist.5)
app/src/test/java/com/suhub/app/
                       JVM unit tests for the queue, formats, templates, playlists,
                       library, link import, positions, speed limit, tokens and browser logic
.github/workflows/build.yml
```

## Screenshots

Screenshots will be added in a later update.

## License

Suhub is licensed under the [GNU General Public License v3.0](LICENSE).
