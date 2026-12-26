# Third-party software

Majra is licensed under **GPL-3.0** (see `LICENSE`). It is built on:

| Component | License | Source |
|---|---|---|
| yt-dlp | Unlicense | https://github.com/yt-dlp/yt-dlp |
| youtubedl-android (JunkFood02 fork) | GPL-3.0 | https://github.com/JunkFood02/youtubedl-android |
| FFmpeg (the build bundled by youtubedl-android) | LGPL-2.1+ or GPL, depending on the build | https://ffmpeg.org/legal.html |
| aria2 | GPL-2.0-or-later | https://github.com/aria2/aria2 |
| AndroidX, Jetpack Compose, Room | Apache-2.0 | https://developer.android.com/jetpack |
| Kotlin, kotlinx.coroutines | Apache-2.0 | https://github.com/JetBrains/kotlin |

**TODO before a public release:** confirm the exact FFmpeg/aria2c license terms of the binaries inside the
youtubedl-android version you ship, and keep this table in sync with the in-app "Open-source licenses" screen.

Majra downloads media only for personal and educational use. It does not circumvent DRM.
