<p align="center">
  <img src="assets/logo.png" width="110" alt="Galleries Logo" />
</p>

<h1 align="center">Galleries</h1>

<p align="center">
  <strong>A fast, zero-bloat Android photo gallery that decodes every image format — including full-resolution DNG RAWs, animated GIFs/WebPs, HEIC, and AVIF — cleanly and date-wise.</strong>
</p>

<p align="center">
  <a href="https://github.com/arjncx-lang/Galleries/releases">Download Optimized Release APK</a>
</p>

---

## Why I Created This

Stock Android galleries and cloud-heavy apps (like Google Photos) either nag you to sign in/back up, compress `.dng` RAW previews down to blurry embedded thumbnails, or pack hundreds of megabytes of AI bloat.

I built **Galleries** as a clean, offline, power-user-friendly daily gallery:
- **True high-resolution decoding** (`ImageDecoder` up to `3840px`) so `.dng` RAWs and high-res photos look razor-sharp when zoomed.
- **No accounts, no cloud sync, no ads, no tracking**.
- **Built as a companion to [PureLens](https://github.com/arjncx-lang/PureLens)** and registered as a system default photo viewer (`VIEW` / `REVIEW`).

---

## Screenshot

<p align="center">
  <img src="assets/screenshot.png" width="320" alt="Galleries App Screenshot" />
</p>

---

## Features

- **All Raster Formats**: Displays `.dng` (RAW), `.jpg`/`.jpeg`, `.png`, `.webp` (static & animated), `.heic`/`.heif`, `.avif`, `.gif` (auto-playing), and `.bmp` with format badges.
- **Latest-First + Date Sections**: Automatically groups photos under **Today**, **Yesterday**, and date headers, with a live `MediaStore` `ContentObserver` for instant flicker-free updates.
- **Folder & RAW Filter Pills**: One-tap filtering for **All**, **RAW (DNG)**, or any folder on the phone.
- **Smooth Pinch-to-Zoom & Swipe**: Custom `ZoomImageView` + `ViewPager2` with double-tap zoom and panning.
- **Daily Power-User Tools**:
  - **Rotate (Auto-Save)**: Rotates 90° CW and saves losslessly via EXIF orientation.
  - **Built-in Crop & Save New**: Draggable corner handles, rule-of-thirds grid, and aspect presets (`Free`, `1:1`, `4:3`, `16:9`) saved as a new copy so originals stay untouched.
  - **EXIF Info + Open In**: View resolution, size, date, folder, camera model, aperture, shutter speed, ISO, and focal length, or hand off to external editors.
  - **Multi-Select Share & Delete**: Long-press in the grid to batch share or delete via `MediaStore`.

---

## Download & Build

- **Prebuilt APK**: Grab `Galleries-v1.0.0-release.apk` from the [Releases](https://github.com/arjncx-lang/Galleries/releases) page.
- **Build from source**:
  ```bash
  ./gradlew assembleRelease
  ```
  Requires Android SDK 35 (`minSdk 29`), Java 17+.
