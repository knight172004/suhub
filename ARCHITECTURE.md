# Suhub architecture

Suhub is one Android app module (`:app`), Kotlin with Jetpack Compose and Material 3. There is no
backend: the yt-dlp engine, the browser engine, the queue, the database and the player all run on the
device.

## Layers

| Layer | Package | What lives there |
|---|---|---|
| App shell | `com.suhub.app.ui` | `SuhubRoot` (screens and the floating bottom bar), `Theme`, `Tokens`, screens, sheets and overlays. Composables only: no network, no file work, no parsing. |
| Browser | `com.suhub.app.browser` | `BrowserController` owns tabs and WebViews; `BrowserClient` intercepts requests; `MediaDetector` / `MediaDetect` / `MediaClassifier` classify media; `SiteEngines` holds the per-site tables; `AdFilter` + `AdBlocker` + `AdRules` are the filter engine and its per-site rules; `RedirectGuard` + `GuardRules` are the redirect and pop-up guard; `BrowserStore`/`BrowserSession`/`TabsModel` persist tabs; `CookieExport`/`NetscapeCookies` hand the page session to downloads. |
| Download | `com.suhub.app` (`Queue*`, `DownloadService`, `DownloadPlanner`, `DirectDownloader`, `HlsDownloader`, `HlsEngine`, `Segments`, `Fragments`, `MediaRemux`, `SpeedLimit`, `Checksum`, `DownloadErrors`, `DownloadHeaders`) | Two lanes that never mix: the App lane (yt-dlp, for Home and pasted links) and the Browser lane (Suhub's own engine). `Queue` is the state machine, `QueueStore`/`QueueCodec` persist it, `DownloadService` is the foreground worker. |
| Engine | `com.suhub.app` (`Engine`, `Formats`, `FormatSelect`, `PreviewReader`, `Playlist`, `Templates`, `Format`) | yt-dlp setup, probing, format selection and filename templates. |
| Data | `com.suhub.app.db` | Room database, entities, DAOs, mappers, repositories, the legacy JSON migration and `FieldCrypto` for sensitive columns. `Vault` seals secrets with the Android Keystore. |
| Files and storage | `com.suhub.app` (`Files`, `FileOps`, `Trash`, `FileDuplicates`, `StorageAnalyzer`, `Backup`, `Backups`, `Transfer`, `Library`) | MediaStore and SAF writing, the 24-hour trash, duplicates, backups and export. |
| Background | `com.suhub.app` (`BootReceiver`, `BootLogic`, `BackgroundWork`, `Schedule`, `WifiWait`, `BatteryOpt`, `Net`, `ErrorLog`) | WorkManager jobs, boot re-arm, the Wi-Fi gate, network checks and the error log ring buffer. |
| Playback | `com.suhub.app` (`Playback`, `PlaybackService`, `PlaybackModel`, `Playlists`) | Media3 session, equalizer, subtitles and playlists. |
| Tools | `com.suhub.app` (`LinkAnalyzer`, `MediaInspect`, `Hashing`, `ArchiveExtractor`, `ArchiveSafe`, `ui/QrScannerUi`) | The Tools centre and its utilities. |

Rules that keep it honest:

- A screen calls a controller or a repository. It never parses, downloads or touches the disk itself.
- The browser lane never falls back to yt-dlp; the App lane is the engine's own. `RouteCodec` decides
  and every task carries its lane.
- Anything that can fail returns a plain typed result or a short error line from `DownloadErrors`,
  never a silent failure and never a fake success.

## Adding a site engine

1. Add an entry in `browser/SiteEngines.kt`: id, name, matching domains, the stream types it serves,
   how to read the player data and which headers it needs.
2. Keep the fallback path untouched: interception only, then the generic yt-dlp route on the App lane.
3. Add a unit test with a saved page or manifest fixture in `app/src/test/`.

## Tests

`app/src/test/java/com/suhub/app/` holds JVM tests: queue codecs, format selection, templates, media
classification, redirect guard, ad filter parser and matcher, HLS parsing, header scoping, cookie
export, backup codec, trash and privacy wipes. `gradle testDebugUnitTest` runs all of them without a
device.

## Persistence

One Room database `suhub.db` holds the queue, download history, browser history, bookmarks, tab
session and playlists. Migrations live in `db/SuhubDatabase.kt`; a database that fails to open is
renamed aside instead of deleted. Settings live in `Prefs` over `SharedPreferences`. Secrets
(cookies, auth headers, the SAF folder URI) are sealed by `FieldCrypto` / `Vault`.
