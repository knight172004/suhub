# Suhub

Suhub is an Android video and audio downloader built on yt-dlp and ffmpeg, with a built-in browser, a media library and a player. It is written in Kotlin with Jetpack Compose and Material 3.

Developed by Fares Hablas.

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
- Page-first download (2.9.0): when an item came from a page, the page URL is queued through the site's own yt-dlp extractor with the WebView session's cookies exported for the page host and its parent domains to a Netscape cookie file in app storage (`--cookies`), `--referer` and `--user-agent`, exactly like pasting the page link; the raw media link with full headers is the fallback when the page route fails, and the engine's own error line is shown when both fail

### Queue and downloads

- One central queue shared by the Home tab, the Browser and imported link lists
- Two downloads at a time
- Pause and resume the queue, cancel, retry failed items, and move waiting items up or down
- Retry reuses the same task row; the queue never holds two identical failed rows for the same link and format
- Background downloads through a foreground service with a progress notification
- Progress, speed, a live speed graph and ETA on each running item
- Fast download: a 2x to 30x parallel connections multiplier for yt-dlp fragments and for direct files that answer HTTP range requests, with resume and retry per segment and a fallback to one stream
- Duplicate check: a link and format already waiting, running or finished is skipped with a note; a failed or cancelled row with the same link and format is reused instead of duplicated
- Connection timeouts are reported as Connection timed out, with a fresh attempt per segment
- Speed limit (512 KB/s up to 5 MB/s, or unlimited) and a Wi-Fi only mode that waits for Wi-Fi and requeues when it drops
- Free space check before a download starts
- Files saved to Movies/Suhub, Music/Suhub or Download/Suhub, using MediaStore on Android 10 and above
- Temporary files and the cookie jar of a download are removed after every finished, failed or cancelled download
- Export the active queue links to a text file and import links from one
- Scheduled start: pick a time and the queue starts on its own if it has waiting tasks, with a Scheduled for HH:MM line on the Downloads tab
- Checksum check when the source gave a hash for the exact file (a digest header on a direct download or a hash on the yt-dlp format of a single file); the row is marked Checksum verified, and a mismatch fails the row
- Download history kept separately from the queue and shown in Tools

### Browser

- In-app WebView browser with hundreds of tabs, lazy live WebViews, session restore and a tab manager with list and simple modes
- Compact Chrome/Brave-style top bar: back, forward, a rounded address pill with the site icon and the tidy URL, the shield state as a small icon in the pill, the tab count box and the overflow menu with a media badge; no counter text row
- Start page with search, frequent sites, bookmarks and recent history
- Private tab: no cookies and no history
- Search engine choice: Google, Bing, DuckDuckGo, Startpage, Yandex or YouTube
- Ad blocker: bundled host list, path and query rules, cosmetic hiding of ad slots and anti-adblock overlays, and script stubs so pages do not detect the blocker
- Per-site shield toggle with a blocked-request counter for the page
- Redirect and pop-up protection: Strict, Ask before redirecting and Allow modes; classification of script, meta-refresh, HTTP and javascript redirects and pop-ups; per-site temporary (30 minutes) and permanent allow/block rules; blocked counters and a blocked notice
- Smart back and home fallback: Back walks the active tab history, then shows Suhub's start page with the tab kept alive; Forward stays off at home
- Media detection on pages: verified video (MP4, WEBM, MKV, MOV, HLS, DASH), audio (MP3, M4A, AAC, FLAC, OGG, Opus), content images and other files; ignores SVG icons, logos, thumbnails and tracking pixels; up to 250 resources; HLS master and DASH manifest parsing with quality variants and separate audio tracks; network inspection per site; per-site detection switch; multi-select and batch queue with folder and file name; expired-link refresh
- Authenticated HLS and browser session downloads (2.6.0, reworked in 2.8.0 and 2.9.0): the WebView session's cookies, Referer, User-Agent and host-scoped authorization headers are carried into every media queue task, sealed at rest and never sent to unrelated hosts or logged; the HLS/DASH master manifest is re-checked with the current session and qualities appear when it is readable; Retry refreshes the URL, live CookieManager cookies (for the media host, its parents and the page host) and auth headers from the browser session every time; a 401 or 403 that arrives with a page Referer is shown as Access denied or Hotlink protection, never Login required, with the short yt-dlp error line in the row; credentials come only from the page's own authorized session and DRM, paywalls and access controls are never bypassed
- Direct file links (mp4, mp3, zip, pdf, apk or Content-Disposition responses) queued straight for HTTP download
- 2.6.1 hardening: the redirect/pop-up prompt is a compact bottom bar above the bottom navigation with the page kept still until answered; one pop-up request per tap (no duplicate prompts); lighter page observers; capped media probe pool with shorter timeouts; idempotent legacy import with transactional markers; a broken database is kept aside instead of deleted; the vault never falls back to plaintext or rotates an unreadable key; shared files are refused when free space is short; legacy "null" queue fields are cleaned on load
- Suhub Ad Blocker (2.7.0): a native filter engine that parses EasyList and EasyPrivacy syntax (network rules with host anchors, paths, * wildcards and /regex/, options like $third-party, $domain=, $script, $image, $xmlhttprequest, $document, $popup and important, @@ exception rules, ## cosmetic hiding and #@# cosmetic exceptions), a fast host hash map with a keyword-indexed rule list applied in the browser request interceptor alongside the existing anti-detection stubs, the bundled host list kept as the base list, EasyList and EasyPrivacy downloads with mirrors, enable/disable per list, on-demand and weekly updates, custom list URLs, a validated custom rules editor, per-site temporary and permanent allowlist/blocklist and third-party allow/block, an in-page element picker that saves a site-scoped ## rule, a Tools dashboard with active lists, rule counts, updated times, real blocked totals and per-site counts, recent blocked rules for debugging, and local-only storage with no browsing data sent anywhere
- 2.8.0: ad-blocker leftovers (##+js scriptlets for the common ones, extended cosmetic syntax #?#/#@?#/#$#, $generichide, $badfilter, $redirect/$rewrite, $csp skipped with a reason shown on the dashboard); the redirect bar actions open in the current tab or a new tab and blocking keeps the original page; the address bar and title follow the page actually shown; each tab keeps its own state with no reload on switching, the active tab stays active, and tab order, selected tab and per-tab history come back after the app is killed; authenticated download headers fixed end to end
- 3.2.1: per-download Pause and Resume on each active row (progress and Suhub segment checkpoint kept, state survives a service restart; yt-dlp resumes its partial file, the Suhub HLS/DASH fetcher resumes from its checkpoint, Range segments resume from their part files), the top Pause stays for the whole queue. Design pass: one shared screen header that never wraps, overlay headers on one line, animated progress bars and row appear animations that respect Reduce motion, page text zoom in Browser settings. Code review: removed unused helpers, duplicate HTTP error formatting and unused DAO queries, shared manifest attribute parsing.
- 3.2.2: the browser has its own download system, fully separated from the app engine. The browser keeps its own queue, its own list, its own pause flag and its own concurrency, persisted apart from the app queue (a lane column in one database), and both systems save finished files into the same library; the Downloads screen switches between App and Browser. The browser's media detection and downloads use only the Suhub browser engine and its own state: the Auto and yt-dlp media-panel engine picker is gone, Download video from page uses the engine's page data (no detected video is an unsupported notice, never a page download through yt-dlp), media batch and single downloads are planned as suhub-hls, suhub-pair, suhub-dash or suhub-direct, legacy suhub-auto rows unwrap onto their Suhub route only and never fall back to yt-dlp, and the service runs Suhub downloads without waiting for the yt-dlp engine to be ready. A browser link the Suhub engine cannot take is reported as unsupported with its reason in the media panel. The app engine (yt-dlp) handles only Home and pasted links. Fixed the "[generic] 'true' is not a valid URL" failure on HLS browser tasks: the yt-dlp HLS downloader preference was passed as a flag plus the literal value "true", which yt-dlp read as a second URL; boolean flags now go alone and engine arguments are built by one tested function. Fixed the empty Format sheet for a YouTube link: single video links are probed in full instead of flat, a link whose preview came back without formats is re-read for its formats, and the sheet now shows the engine's actual error line with a Retry instead of empty Video and Audio lists. Back now closes whichever overlay, sheet, preview, panel or sub-page is open first, then walks the tab history and returns to the Home tab, and only the Home root with nothing open leaves the app (tested Back decision).
- 3.2.3: tapping Download on a found media item now always starts the browser lane: the download service pump restarts when a new browser task arrives, Downloads opens on the Browser lane when a browser download starts, the browser progress bar appears for panel downloads too, and a browser task can never fall through to yt-dlp. Every automatic navigation or redirect waits for his choice in Ask mode, same site included, caught both in shouldOverrideUrlLoading and in onPageStarted for redirects that skip it; programmatic clicks no longer count as taps and meta refreshes are always reported. The Found media panel is redesigned with a leading type icon, title and host in LTR, resolution and duration when known, a filled pill Download button at the end of each row, a compact Download all chip, and a child playlist is merged into its master row. The Formats sheet shows Loading while the full probe runs instead of empty lists, shows the engine's error line with Retry, and single video links are probed with --no-playlist. Performance: image requests skip media detection, hidden browser tabs are paused, and the queue store writes off the main thread.
- 3.2.0: two independent engines. The app engine is yt-dlp, unchanged, for a pasted link or Home. The Suhub browser engine is our own, built like 1DM and SoulBrowser: it reads the page's own player data and the media requests the page makes, parses HLS and DASH manifests, fetches the files itself, and never hands a browser download to yt-dlp unless the engine is set to Auto. A SiteEngine table keyed by domain covers YouTube (every adaptive format with itag, resolution, bitrate, codec and size), TikTok, Instagram, X, Facebook, TopCineema and its player hosts, Shahid4u and VidTube; a page with no matching site engine keeps the generic request detection. Our own HLS engine lists every real variant and separate audio track, refuses webp, jpg, png, storyboard, i-frame and preview renditions with the manifest listing, decrypts AES-128 segments when the key is in the manifest and refuses DRM, downloads segments with the page session and per-segment retries, joins a separate audio playlist and merges to MP4 with ffmpeg when its binary is on the device, otherwise with the platform muxer. Our own DASH engine resolves SegmentTemplate, SegmentTimeline, SegmentList and BaseURL representations. The media panel lists every variant as its own row (site engine, video or audio, format, resolution, bitrate, codec, size, Downloadable or the exact reason) and each download uses the chosen row. The engine for a browser download is pickable as Auto, yt-dlp or Suhub engine, the pick is remembered, and a task carries the engine that made it in its format id so the queue never switches engine silently. Browser chrome: one Media entry in the menu with the detected count, no duplicate Tabs/Close tab entries, and a compact menu sheet with a Go to app row (Home, Downloads, Library, Tools) so leaving the browser is one tap; the browser download bar hides itself a few seconds after the download finishes. Home: the floating 'Download link' button is gone in favour of a chip above the actions, the preview card shows the real title and thumbnail at once for YouTube links and never leaves an empty placeholder, and the Quick stats card shows label over value. VPN: the Wi-Fi-only gate treats a VPN link as connected instead of waiting forever and network errors read as No network with a Retry hint
- 3.2.0: per-site engines and our own HLS engine. A SiteEngine registry keyed by domain (YouTube, TikTok, Instagram, X, Facebook, TopCineema and its player hosts, Shahid4u, VidTube) knows how each site exposes its video: the player config or API it reads (`ytInitialPlayerResponse.streamingData` adaptive formats with every itag, resolution, bitrate, codec and size; TikTok `playAddr` and `bitrateInfo`; Instagram `video_versions`; X `video_info` variants; Facebook `playable_url` and `hd_src`; the master m3u8 on the streaming sites), the stream types it serves and the headers it needs (Referer, User-Agent, cookie). The default HLS engine reads the master m3u8 directly with the page session, lists every real video variant and separate audio track, refuses webp, jpg, png, storyboard, i-frame and preview renditions with the reason and the manifest listing, and reports DRM, login, expired and no-video cases precisely. Downloads for a chosen HLS variant run through our own HLS downloader (never yt-dlp): playlists and segments are fetched with the page session headers and cookies, Range and retry per segment, a separate audio playlist is joined and the tracks are remuxed to MP4 with the platform muxer (falling back to the joined TS when the muxer cannot take the stream). The media panel lists every variant as its own selectable row with engine name, video or audio, format, resolution, bitrate, codec and size when known, Downloadable or the exact reason; the chosen variant is the one downloaded and Download is enabled only when a real variant can be downloaded. YouTube chosen formats are downloaded through yt-dlp with their itag selectors as the fallback only where no engine route can take them; DASH and unmatched pages keep the yt-dlp generic fallback. Unit tests cover engine selection, the parsers, manifest parsing with a webp preview beside real video variants, media playlist parsing, variant listing and the download plan for a chosen variant
- 3.1.1: forced left-to-right layout and text on any phone language across every screen, dialog, browser start page, address bar, tab manager and menu; clean size formatting and label/value rows on Tools cards with the ad-blocker card split into separate metrics; delete confirmation plus an in-app 24-hour trash with one-tap Undo snackbar for Downloads, Library and playlists; completed download rows show the file name once with only type and size below; browser download feedback bar (file name, progress, Downloading/Downloaded, tap opens Downloads) with a Downloads tab badge and octet-stream/no-extension direct links caught as downloads with the page headers; Home shows Quick stats and the last three downloads with Open; screen fade transitions, animated queued confirmation, expressive shapes from the shared tokens; one bottom bar in the browser tab (the app nav hides there and only the browser's own editable pill toolbar shows, defaulting to a calm five-icon bar: back, forward or reload while loading, home, tab count and menu, with a separate address bar at the top and Suhub tabs also in the browser menu, so the page gets the space back; pull-to-refresh on the page with a Chrome-style pull indicator and release to reload); the browser overflow menu grouped under Tabs, Download, Page, Tools and History with inapplicable items hidden and always left-to-right from its button; redesigned single-form launcher icon (solid rounded teal download arrow merging into a tray, dark surface background, matching monochrome layer)
- 3.1.0: newest stable design toolchain (Kotlin 2.2.10 built into AGP 9.5.3, Gradle 9.6.0, compileSdk 37.1, Compose BOM 2026.12.00 with Compose 1.13.1 and Material3 1.5.0, Room 2.8.5) and Material 3 Expressive across the app (MaterialExpressiveTheme with the expressive motion scheme or the calmer standard scheme when Reduce motion or the phone's animation setting is off, expressive shapes, the shape-morphing loading indicator, expressive button shapes and a bottom sheet); editable browser layout (bottom toolbar with 15 choosable buttons, reorderable and hideable overflow menu, address bar top or bottom, tab bar position, start-page search bar show/hide, top or bottom, local search suggestions from history and bookmarks); gesture editing (swipe from the left or right page edge and long press the bottom toolbar, each assignable to Back, Forward, Tabs, Menu, Home, Refresh, New tab or None); in-app PDF viewer built on Android PdfRenderer (page swipe, pinch zoom and pan, page slider and Prev/Next); back and forward use WebView's own history so a live tab returns without reloading from the network, and the honest limit is that a tab evicted past the four live WebViews reloads its URL; HLS and DASH downloads now select a real video track explicitly with format filters that skip webp, jpg, png and other image renditions and require a video codec, prefer the ffmpeg HLS downloader when ffmpeg is ready and the native one otherwise, and when a manifest only offers image formats the row reads No downloadable video variant with the formats the manifest listed instead of Access denied
- 3.0.0: modern Compose and Material 3 baseline (Compose 1.7.6, Material3 1.3.1, Kotlin 2.0.21); SoulBrowser-style tabs (list and simple modes, search, grouping by site, close all and others, undo close, long-press actions, per-tab history, restore, hundreds of tabs with lazy WebViews, tab bar and one-tap new tab); ad-blocking extras (quick shield toggle, block all ads on a site, block scripts on a site, block images everywhere); download tools (2x to 30x fast download, download video from the page, download all detected media in one tap, download options dialog); page tools (page translation, reader font and spacing and read aloud, clean fullscreen mode, images-only grid with save all, scrolling screenshot to Pictures/Suhub, one-handed toolbar)
- 2.9.0: fresher teal palette on deep near-black surfaces with dark, true black, light and wallpaper colour themes; floating rounded bottom navigation pill; redesigned two-tone download-arrow launcher icon; browser restyled with one compact top bar and no counter row; auto-detect media toggle refreshes the page state at once

### Library and player

- Library with Video and Audio sections, file count, search, and sorting by newest, oldest, largest or name
- Row actions: play, open with another app, share, rename and delete
- Built-in player on AndroidX Media3: background audio with media session, play and pause, seek slider, ±10 seconds, playback speed from 0.25x to 4x, multiple audio tracks, external subtitles with delay, sleep timer, A-B repeat, gestures, picture in picture where supported, resume position, next or previous through the played list, and playlists

### Tools

- Engine card with status, yt-dlp version and update
- Storage card with app, cache and temporary sizes and a clear-temp action
- Download options: speed limit, fast download multiplier (2x to 30x), Wi-Fi only, download folder, clear finished, export links and import links
- Filename template card with live example and reset
- Download history card
- Settings: theme (dark, true black, light, wallpaper colour), search engine, embed subtitles, subtitle languages, reduce motion
- More tools: link analyzer, video metadata inspector, file hash generator, archive extractor, batch URL importer, storage analyzer, private file manager, QR scanner, app lock, color/format inspector, error log, privacy wipe
- Room database for queue, history, browser data, session and playlists with one-time import from the old JSON files
- Background work through WorkManager, crash/error log, scheduled queue start, reliable background download option
- Vault encryption at rest for private files, queue links, cookies and headers; clear private data with a decision list
- Share target: shared links and HTML, shared text files (links queued), shared files saved as-is, and tapped links open in the browser
- About card with the app version read from the package, the engine, and Developed by Fares Hablas

## Install

Download the APK from the [Releases](https://github.com/knight172004/suhub/releases/latest) page. Release files are named `suhub.v<version>.apk` for the signed build and `suhub.v<version>.debug.apk` for the debug build.

- Android 8.0 (API 26) or newer
- arm64-v8a devices
- Allow installs from unknown sources when the system asks

## Build

Requires JDK 17, the Android SDK with platform 37.1 and build-tools 36.0.0, and Gradle 9.6.0. The Gradle wrapper is not committed; CI uses Gradle 9.6.0. The app uses AGP 9.5.3 with built-in Kotlin 2.2.10, Kotlin's Compose compiler plugin 2.2.10, KSP 2.2.10-2.0.2 and Java 17 bytecode.

```
gradle testDebugUnitTest
gradle assembleDebug assembleRelease
```

The release build is signed with a keystore decoded in CI from the `SUHUB_KEYSTORE_B64` secret, with the password in `SUHUB_KEYSTORE_PASSWORD` and the key alias in `SUHUB_KEY_ALIAS` (default `suhub`). Without the secrets, `assembleDebug` still produces a debug APK. The workflow in `.github/workflows/build.yml` runs the unit tests, builds both APKs, checks the release signature and publishes a release on pushes to `main`.

## Project structure

```
app/src/main/java/com/suhub/app/
  Engine.kt              yt-dlp and ffmpeg setup, version, updates
  AppInfo.kt             app version and user agent read from the package
  DownloadService.kt     foreground download service, page-first engine route and raw fallback
  DirectDownloader.kt    plain HTTP downloads for direct files
  DownloadHeaders.kt     yt-dlp header and cookie-jar options for the page and raw routes
  DownloadErrors.kt      failure classes and the short engine error line
  Queue.kt, QueueState.kt, QueueStore.kt, QueueCodec.kt
                         central queue, state machine and persistence
  Models.kt, Format.kt, Formats.kt, Playlist.kt, PreviewReader.kt
                         link probe, formats and playlist parsing
  Templates.kt           filename templates
  Prefs.kt               settings storage
  Files.kt               saving to MediaStore, sizes, temp files
  Trash.kt               in-app 24-hour trash with one-tap undo for deleted downloads
  HistoryStore.kt, LinkImport.kt, Library.kt, Net.kt, Positions.kt,
  Renames.kt, SpeedLimit.kt, Thumbs.kt, Urls.kt, Tokens.kt,
  Checksum.kt, Schedule.kt, Transfer.kt, Segments.kt, Duplicates.kt,
  Fragments.kt, Backup.kt, Backups.kt, Privacy.kt, Vault.kt
  browser/
    BrowserController.kt, BrowserClient.kt, BrowserTab.kt, BrowserBridge.kt
    BrowserStore.kt, BrowserUrl.kt, BrowserScripts.kt, BrowserDownloads.kt, DownloadFeed.kt
    Blocker.kt, MediaClassifier.kt, SearchEngine.kt, SniffStore.kt, HeaderScope.kt
    MediaDetect.kt, MediaDetector.kt, MediaAuth.kt, CookieExport.kt, NetscapeCookies.kt
    AdBlocker.kt, AdFilter.kt, AdRules.kt, AdStats.kt
    RedirectGuard.kt, RedirectPromptFlow.kt, GuardRules.kt, ElementPicker.kt
    TabsModel.kt, TranslationUrl.kt, ScrollShot.kt, ScreenshotSaver.kt
  db/                    Room database, entities, daos, repositories, mappers
  ui/
    SuhubRoot.kt, Theme.kt
    HomeScreen.kt, DownloadsScreen.kt, LibraryScreen.kt, PlayerScreen.kt
    BrowserScreen.kt, BrowserStartPage.kt, BrowserStartPageSections.kt
    BrowserListsOverlay.kt, BrowserMediaOverlay.kt, BrowserTabsOverlay.kt, ImagesOverlay.kt
    GuardDialog.kt, FormatSheet.kt, PlaylistPicker.kt
    ToolsScreen.kt, ToolsEngineCard.kt, ToolsStorageCard.kt, ToolsDownloadsCard.kt
    ToolsSettingsCard.kt, ToolsHistoryCard.kt, ToolsAboutCard.kt, ToolsSearchPicker.kt
app/src/main/res/      colors, themes, strings, drawables, adaptive launcher icon
app/src/main/assets/   bundled ad-block host lists (blocklist.1 to blocklist.5)
app/src/test/java/com/suhub/app/
                       JVM unit tests for the queue, formats, templates, playlists,
                       downloads, errors, cookies, library, link import, positions,
                       speed limit, tokens and browser logic
.github/workflows/build.yml
```

## Screenshots

Screenshots will be added in a later update.

## License

Suhub is licensed under the [GNU General Public License v3.0](LICENSE).

Developed by Fares Hablas.
