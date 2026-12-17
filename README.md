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
- Redirect and pop-up protection: Strict, Ask before redirecting and Allow modes; classification of script, meta-refresh, HTTP and javascript redirects and pop-ups; per-site temporary (30 minutes) and permanent allow/block rules; blocked counters and a blocked notice
- Smart back and home fallback: Back walks the active tab history, then shows Suhub's start page with the tab kept alive; Forward stays off at home
- Media detection on pages: verified video (MP4, WEBM, MKV, MOV, HLS, DASH), audio (MP3, M4A, AAC, FLAC, OGG, Opus), content images and other files; ignores SVG icons, logos, thumbnails and tracking pixels; up to 250 resources; HLS master and DASH manifest parsing with quality variants and separate audio tracks; network inspection per site; per-site detection switch; multi-select and batch queue with folder and file name; expired-link refresh
- Authenticated HLS and browser session downloads (2.6.0): the WebView session's cookies, Referer, User-Agent and host-scoped authorization headers are carried into every media queue task, sealed at rest and never sent to unrelated hosts or logged; the HLS/DASH master manifest is re-checked with the current session and qualities appear when it is readable; specific statuses Login required, Session expired, Unavailable manifest, Unsupported stream and DRM protected replace the generic verdict, with Refresh Link retrying through the page session; a 401/403 probe never marks a page media link not downloadable, and Download stays disabled unless the item is genuinely accessible; credentials come only from the page's own authorized session and DRM, paywalls and access controls are never bypassed
- Direct file links (mp4, mp3, zip, pdf, apk or Content-Disposition responses) queued straight for HTTP download
- 2.6.1 hardening: the redirect/pop-up prompt is a compact bottom bar above the bottom navigation with the page kept still until answered; one pop-up request per tap (no duplicate prompts); lighter page observers; capped media probe pool with shorter timeouts; idempotent legacy import with transactional markers; a broken database is kept aside instead of deleted; the vault never falls back to plaintext or rotates an unreadable key; shared files are refused when free space is short; legacy "null" queue fields are cleaned on load
- Suhub Ad Blocker (2.7.0): a native filter engine that parses EasyList and EasyPrivacy syntax (network rules with host anchors, paths, * wildcards and /regex/, options like $third-party, $domain=, $script, $image, $xmlhttprequest, $document, $popup and important, @@ exception rules, ## cosmetic hiding and #@# cosmetic exceptions; scriptlets are kept as clear no-ops), a fast host hash map with a keyword-indexed rule list applied in the browser request interceptor alongside the existing anti-detection stubs, the bundled host list kept as the base list, EasyList and EasyPrivacy downloads with mirrors, enable/disable per list, on-demand and weekly updates, custom list URLs, a validated custom rules editor, per-site temporary and permanent allowlist/blocklist and third-party allow/block, an in-page element picker that saves a site-scoped ## rule, a Tools dashboard with active lists, rule counts, updated times, real blocked totals and per-site counts, recent blocked rules for debugging, and local-only storage with no browsing data sent anywhere

### Library and player

- Library with Video and Audio sections, file count, search, and sorting by newest, oldest, largest or name
- Row actions: play, open with another app, share, rename and delete
- Built-in player on AndroidX Media3: background audio with media session, play and pause, seek slider, ±10 seconds, playback speed from 0.25x to 4x, multiple audio tracks, external subtitles with delay, sleep timer, A-B repeat, gestures, picture in picture where supported, resume position, next or previous through the played list, and playlists

### Tools

- Engine card with status, yt-dlp version and update
- Storage card with app, cache and temporary sizes and a clear-temp action
- Download options: speed limit, fragments, Wi-Fi only, export links and import links
- Filename template card with live example and reset
- Download history card
- Settings: theme (system, light, dark, true black, wallpaper colour), search engine, embed subtitles, subtitle languages
- More tools: link analyzer, video metadata inspector, file hash generator, archive extractor, batch URL importer, storage analyzer, private file manager, QR scanner, app lock, color/format inspector, error log, privacy wipe
- Room database for queue, history, browser data, session and playlists with one-time import from the old JSON files
- Background work through WorkManager, crash/error log, scheduled queue start, reliable background download option
- Vault encryption at rest for private files, queue links, cookies and headers; clear private data with a decision list
- Share target: shared links and HTML, shared text files (links queued), shared files saved as-is, and tapped links open in the browser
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
