# Contributing to Suhub

Suhub is a Kotlin and Jetpack Compose Android app. Everything runs on the device: the yt-dlp engine,
the browser, the download queue, the media library and the player.

## Before you start

- Read `ARCHITECTURE.md` for the layer map and where a change belongs.
- Keep to the app's own rules: Material 3, one set of dimensions and radii from `ui/Tokens.kt`, no
gradients, no glass, no gold, no fake controls and no button that pretends to work.
- A feature that cannot be done honestly is not added, and the reason is written in the pull request.

## Build and test

Requirements: JDK 17, Gradle 9.6.0, and the Android SDK with platform 37.1 (minor API level 1) and
build-tools 36.0.0. Android Studio builds the project as it stands, or use a terminal:

```
gradle testDebugUnitTest        # unit tests, no device needed
gradle assembleDebug            # debug APK
gradle assembleRelease          # unsigned release APK without the keystore secrets
```

The release APK is signed in CI with a keystore decoded from the `SUHUB_KEYSTORE_B64` secret, with
`SUHUB_KEYSTORE_PASSWORD` and an optional `SUHUB_KEY_ALIAS` (default `suhub`). Without those
secrets the release build is unsigned, which is expected for local work.

## What CI does

`.github/workflows/build.yml` runs on every push and pull request: unit tests, a signed debug and
release build, a signature check, then on `main` a GitHub release tagged `v<versionName>` with
`suhub.v<version>.apk` and `suhub.v<version>.debug.apk`. The workflow only builds and publishes; it
never edits the sources.

## Code rules

- Kotlin only, coroutines for background work, no blocking calls on the main thread.
- No `!!`. A missing value gets a null check with a sensible answer.
- User-facing text lives in string resources. English is the default in `values/`, Arabic in
`values-ar/`; a screen must read correctly in both directions.
- Public building blocks carry a short KDoc line saying what they take and what they give back.
- Keep a unit test next to any logic that parses, decides, or formats.

## Versioning

`versionName` and `versionCode` in `app/build.gradle.kts` decide the release tag. Bump both in the
same commit as the change that ships, `versionCode` always going up by one.
