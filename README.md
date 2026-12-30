# OpenStream TV

A fast, standalone Live TV & M3U IPTV streaming app built for **Amazon Fire TV Stick**, **Android TV**, and **Android Phones & Tablets** (API 21 / Fire OS 5+ through Android 14).

## Features
- **Built-in Public Live TV Feeds** (powered by `iptv-org` public M3U playlists):
  - **Persian (Farsi)**, **Iran Channels**, and **Kurdish** enabled out of the box
  - Optional toggles for **International News**, **Sports**, **Movies**, and **Music**
- **Custom M3U / M3U8 Playlists**: Add, enable/disable, refresh, or remove your own M3U playlist URLs (supports `#EXTINF` logos/categories, `#EXTVLCOPT` headers, and Kodi pipe `User-Agent`/`Referer` parameters).
- **Fire TV / Android TV Remote Support**:
  - High-visibility D-pad focus rings & adaptive TV navigation rail
  - **Up / Down** (or Channel Up/Down) to zap channels during playback
  - **Left / Menu** to open the quick channel switcher drawer without leaving playback
  - **OK / Select** to show player controls (Quality, Aspect Ratio, Favorite, Play/Pause)
- **Phone & Tablet Touch Gestures**:
  - Vertical swipe on **left half** → Screen brightness
  - Vertical swipe on **right half** → Media volume
  - Single tap → Toggle controls; Double tap → Play/Pause
- **Video Quality & Background Audio**:
  - Global quality preference (`Auto`, `1080p`, `720p`, `480p`) plus live per-stream track picker
  - Background audio playback via `MediaSessionService` so live audio continues when the screen is locked

## Sideloading onto Amazon Fire TV Stick

### Option 1: Via ADB (from your PC over Wi-Fi)
1. On Fire TV Stick: **Settings → My Fire TV → About** → click your Fire TV name 7 times to enable Developer Options.
2. Go to **Settings → My Fire TV → Developer Options** → enable **ADB Debugging**.
3. Find your Fire TV IP under **Settings → My Fire TV → About → Network**.
4. Run (on Windows, if `adb` is not on your `PATH`, use `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe`):
   ```powershell
   adb connect <FIRE_TV_IP>:5555
   adb install -r app\build\outputs\apk\release\app-release.apk
   ```
   (Or replace the path with `OpenStreamTV-v1.0.0.apk` if installing a prebuilt release APK.)

### Option 2: Via Downloader app on Fire TV Stick
1. Host `OpenStreamTV-v1.0.0.apk` on your local Wi-Fi from this folder:
   - **Windows (PowerShell / CMD):**
     ```powershell
     py -m http.server 8080
     ```
     (Or `python -m http.server 8080`)
   - **macOS / Linux:**
     ```bash
     python3 -m http.server 8080
     ```
2. Open **Downloader by AFTVnews** on your Fire TV Stick and enter `http://<YOUR_PC_IP>:8080/OpenStreamTV-v1.0.0.apk`.
3. Click **Install** when prompted.

## Building from Source

### Prerequisites
- **JDK 17–21** with `JAVA_HOME` configured (Gradle 8.9 does not support Java 25; for example, point `JAVA_HOME` to a JetBrains Runtime 21 installed under `%USERPROFILE%\.jdks\` via Android Studio's Gradle JDK settings).
- **Android SDK** configured via `ANDROID_HOME` or an auto-generated `local.properties` file created by Android Studio.

### Build & Test Commands
- **Windows (PowerShell / CMD):**
  ```powershell
  .\gradlew.bat testDebugUnitTest assembleRelease
  ```
- **macOS / Linux:**
  ```bash
  ./gradlew testDebugUnitTest assembleRelease
  ```

The signed sideloadable APK is written to:
- **Windows:** `app\build\outputs\apk\release\app-release.apk`
- **macOS / Linux:** `app/build/outputs/apk/release/app-release.apk`
