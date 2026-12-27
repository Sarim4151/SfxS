# SfxVault

Android (Kotlin + Jetpack Compose) sound effects search, instant preview, and direct downloader app built for GitHub Actions CI.

## Features
- **Zero-config audio search:** Works immediately out of the box with **Wikimedia Commons** and **Internet Archive** audio libraries.
- **Freesound API v2 support (600,000+ SFX):** Paste your free API token inside **URL & Setup** to unlock Freesound with CC0 and duration filtering.
- **Direct Audio URL Downloader:** Paste any direct `.mp3`, `.wav`, `.ogg`, or `.m4a` link to download straight into `Downloads/SFX/<Category>/`.
- **Instant Media3 (ExoPlayer) Preview:** Tap any sound to stream-play immediately with a scrubbable mini-player.
- **Direct MediaStore Saving:** Saves directly to `Downloads/SFX/<Category>/` so CapCut, Alight Motion, KineMaster, and file pickers see your files immediately on Android 10–15.

## Build on GitHub Actions
1. Create a new repository on GitHub (e.g. `SfxVault`).
2. Extract this ZIP and push all files to `main`.
3. Open the **Actions** tab → **Build SfxVault APK** → download the `SfxVault-debug-apk` artifact and install `app-debug.apk`.
