<p align="center">
  <img src="assets/logo.png" width="110" alt="Galleries Logo" />
</p>

<h1 align="center">Galleries</h1>

<p align="center">
  <strong>No cloud nags. No blurry RAW thumbnails. No bloat.</strong><br/>
  A fast, offline Android gallery that decodes every image format at full sharpness and keeps your phone organized by date.
</p>

<p align="center">
  <a href="https://github.com/arjncx-lang/Galleries/releases">Download Optimized APK</a>
</p>

---

## Why This Exists

Stock galleries and Google Photos constantly push cloud backups, hide or compress `.dng` RAW files into low-res embedded previews, and eat hundreds of megabytes in cache and background services.

**Galleries** fixes that in one lightweight, R8-minified APK:
- **Real high-res decoding**: Uses Android `ImageDecoder` (up to `3840px`) so `.dng` RAWs and high-res photos stay razor-sharp when zoomed.
- **Every raster format**: `.dng`, `.jpg`/`.jpeg`, `.png`, `.webp` (static & animated), `.heic`/`.heif`, `.avif`, `.gif` (auto-playing), and `.bmp`.
- **Instant updates**: Live `MediaStore` observer updates the grid the moment a new photo is taken, cropped, or deleted.

---

## Screenshot

<p align="center">
  <img src="assets/screenshot.png?v=2" width="320" alt="Galleries Screenshot" />
</p>

---

## What It Does

- **Date-Wise Grid**: Sorts latest-first under **Today**, **Yesterday**, and date headers with format badges (`DNG`, `JPG`, `PNG`, `WEBP`, `HEIC`, `GIF`, etc.).
- **One-Tap Filter Pills**: Jump straight to **All**, **RAW (DNG)**, or any folder (`SimpleCamera`, `Camera`, `Screenshots`, `Downloads`, etc.).
- **Built-in Daily Tools**:
  - **Rotate (Auto-Save)**: Rotates 90° CW and saves losslessly via EXIF orientation.
  - **Crop & Save New**: Draggable corners, rule-of-thirds grid, and aspect presets (`Free`, `1:1`, `4:3`, `16:9`) saved as a new copy so originals stay untouched.
  - **EXIF Info + Open In**: Inspect resolution, size, date, folder, camera model, aperture, shutter, ISO, and focal length, or send to external editors.
  - **Multi-Select**: Long-press in the grid to batch share or delete.
- **System Viewer**: Registered for `VIEW` and `REVIEW` intents so you can set it as your default photo viewer and pair it with [PureLens](https://github.com/arjncx-lang/PureLens).

---

## Download & Build

- **APK**: Grab `Galleries-v1.0.0-release.apk` from [Releases](https://github.com/arjncx-lang/Galleries/releases).
- **Source Build**:
  ```bash
  ./gradlew assembleRelease
  ```
  Requires Android SDK 35 (`minSdk 29`), Java 17+.


---

## FAQ

- **Is Galleries an offline Android photo gallery without ads or cloud backups?**
  Yes. Galleries runs 100% offline with zero ads, zero tracking, and zero cloud sync prompts.
- **Which image formats does Galleries support?**
  Galleries decodes `.dng` RAW, `.jpg`/`.jpeg`, `.png`, `.webp` (static and animated), `.heic`/`.heif`, `.avif`, `.gif` (auto-playing), and `.bmp` at full sharpness using Android `ImageDecoder` up to `3840px`.
