# Third-party notices

Suhub is licensed under the GNU General Public License v3.0 (see `LICENSE`). It builds on, bundles
or adapts the work below. Each entry keeps its own license and its own terms.

## Engines bundled in the APK

| Component | Use in Suhub | License |
|---|---|---|
| [yt-dlp](https://github.com/yt-dlp/yt-dlp) | site extraction engine, runs on device | Unlicense |
| [FFmpeg](https://ffmpeg.org) | merging, remuxing, audio conversion | LGPL-2.1-or-later (as built by youtubedl-android) |
| [youtubedl-android](https://github.com/yausername/youtubedl-android) | Android packaging of the Python engine and FFmpeg | GPL-3.0 |

## Code adapted into Suhub

| Project | Author | License | What Suhub takes from it |
|---|---|---|---|
| [super-video-downloader](https://github.com/alexch33/super-video-downloader) | alexch33 and contributors | GPL-3.0 | the design of the live HLS playlist capture loop and its segment window handling, adapted to Suhub's own download queue |
| [Kestrel](https://github.com/littlefisheats/KesTrel) | Kestrel Contributors | MIT | the media sniffer's header and magic-byte checks, and the separate-audio muxing approach used by Suhub's own engine |

super-video-downloader is GPL-3.0, the same license Suhub already carries, so its code is used here
under GPL-3.0 and Suhub's complete corresponding source stays in this repository.

Kestrel is MIT and its notice is reproduced in full:

```
MIT License

Copyright (c) 2026 Kestrel Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Libraries

| Component | License |
|---|---|
| AndroidX Core, Activity Compose, Lifecycle, WorkManager, Room, Media3, SplashScreen, SwipeRefreshLayout | Apache-2.0 |
| Jetpack Compose, Material 3, Compose Compiler plugin | Apache-2.0 |
| Kotlin standard library, kotlinx-coroutines | Apache-2.0 |
| ZXing core | Apache-2.0 |

## Filter lists

The bundled ad-block host lists in `app/src/main/assets/` and the lists Suhub can download at
runtime come from the EasyList and EasyPrivacy projects, used under their own terms
(https://easylist.to). Suhub keeps only the compiled rules on the device and sends nothing about
browsing anywhere.
