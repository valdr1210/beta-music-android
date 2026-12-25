<p align="center">
  <img src="assets/banner.svg" alt="βeta Music Android" width="100%" />
</p>

An Android YouTube Music client written in Kotlin with Jetpack Compose, Material Design 3, and Media3. Built with R8 minification enabled, keeping the release APK around `2.6 MB`.

## Features

- **Your Mix with native shader** — renders the same domain-warping liquid wave from the desktop app via AGSL `RuntimeShader` on Android 13+ (with a smooth Canvas fallback on Android 8–12).
- **Discovery-first mix queue** — weaves two unheard tracks for every familiar track, interleaves artists so they do not repeat back-to-back, and fetches fresh related tracks in the background via InnerTube Automix (`next` / `RDAMVM`).
- **Calm Home** — shows the four core shelves by default and tucks the rest behind a button at the bottom. Video filtering is on by default.
- **Full navigation** — Home, Search (artists first), Artist pages (top songs, albums, singles, videos, related artists), Album pages, and Library with synced likes.
- **Now Playing & lyrics** — high-resolution artwork, animated synced lyrics with selectable provider (`Auto`, `LRCLIB`, `YouTube Music`, `Lyrics.ovh`), sleep timer, and SponsorBlock category toggles.
- **System media controls** — lock-screen and notification bar playback with Play/Pause, Previous, Next, seekbar, and a custom Like button (including when playing through WebView fallback).
- **Theming** — MD3, AMOLED, Gruvbox, light/dark modes, Material You dynamic colors, preset palettes, and a custom HSV/HEX accent picker.
- **Audio cache & fast networking** — shared OkHttp connection pool, LRU memory caches, and a 100 MB ExoPlayer disk cache.
- **8 languages** — English (US), Russian, Chinese, German, French, Spanish, Portuguese (Brazil), Japanese.

## Build

Requires Android SDK 36 and JDK 17.

```bash
./gradlew assembleRelease
```

Package ID: `com.mmsalww.dev.bettermusic` (min SDK 26, target SDK 36).

## Disclaimer

This is an unofficial, independent client and is not affiliated with, endorsed by, or connected to Google or YouTube.

---

<div align="center">
  <img src="https://raw.githubusercontent.com/valdr1210/beta-bd/main/.github/assets/gemini-banner.png" alt="Gemini" width="480">
</div>
