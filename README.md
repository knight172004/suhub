# Suhub

Android video and audio downloader built on yt-dlp and ffmpeg, written in Kotlin with Jetpack Compose.

Stage 1: download engine, central queue, and the four-tab app shell (Home, Downloads, Browser, Tools).
Stage 2: the Browser tab on Android WebView: tabs, start page, history and bookmarks, ad blocker, media sniffing and direct file downloads.

## Build

Requires JDK 17 and the Android SDK (compileSdk 34). The Gradle wrapper is not committed; CI uses Gradle 8.7.

```
gradle testDebugUnitTest
gradle assembleDebug assembleRelease
```

The release build is signed with a keystore decoded in CI from the `SUHUB_KEYSTORE_B64` secret with the password in `SUHUB_KEYSTORE_PASSWORD`.
