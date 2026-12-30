# Quickstart Validation Guide: Channel Crash Prevention & Multi-Server Backup Failover

**Feature**: `001-playback-stability-failover` | **Date**: 2026-12-30

Use this guide after implementation to validate crash prevention, multi-server grouping, automatic backup failover, manual server switching, and backward compatibility end-to-end.

## Prerequisites

- **JDK 17–25** with `JAVA_HOME` configured (Gradle 9.9.4 + AGP 9.5.3 natively support Java 17 through Java 25, including Android Studio's bundled JBR 25).
- **Android SDK** configured via `local.properties` or `ANDROID_HOME`.
- **Devices / Emulators** (for manual smoke tests):
  - TV target: Amazon Fire TV Stick or Android TV emulator (API 21–34).
  - Touch target: Android phone or tablet (API 21–34).

## 1. Automated Host-JVM Verification

Run all unit tests (including sanitizer, grouper, failover state machine, and M3U parser suites):

- **Windows (PowerShell)**:
  ```powershell
  .\gradlew.bat testDebugUnitTest
  ```
- **macOS / Linux**:
  ```bash
  ./gradlew testDebugUnitTest
  ```

Expected outcome: `BUILD SUCCESSFUL` with zero test failures or errors across `M3uParserTest`, `UrlHeaderSanitizerTest`, `ChannelGrouperTest`, and `FailoverControllerTest`.

## 2. Build Release Sideloadable APK

- **Windows (PowerShell)**:
  ```powershell
  .\gradlew.bat assembleRelease
  ```
- **macOS / Linux**:
  ```bash
  ./gradlew assembleRelease
  ```

Expected outcome: Signed APK generated at `app/build/outputs/apk/release/app-release.apk`. Install onto device via `adb install -r app/build/outputs/apk/release/app-release.apk`.

## 3. End-to-End Manual Validation Scenarios

Create a small local test `.m3u` playlist hosted on your LAN (e.g., `py -m http.server 8080` on Windows or `python3 -m http.server 8080` on macOS/Linux) and add it via **Playlists → Add M3U URL**. Refer to [data-model.md](data-model.md) and [contracts/playback-failover-contracts.md](contracts/playback-failover-contracts.md) for exact behavioral rules.

### Scenario A — Crash Resistance & Rapid Zapping (US1 / SC-001, SC-004)
1. Include entries with:
   - Malformed URL (`http://` with no host, spaces in URL)
   - Unsupported scheme (`rtmp://example.com/live`)
   - Non-ASCII / CR-LF custom `User-Agent` and `Referer` headers
   - Invalid `tvg-logo` URL
   - HTTP 404 / 500 stream URL
   - Persian/Kurdish RTL channel name
2. Open each entry from **Channels**, **Search**, and the in-player **Quick Channel Drawer**.
3. Rapidly press TV remote **Up/Down** (or tap Next/Prev) 10+ times across failing entries.
4. **Expected**: Zero crashes, zero ANRs, zero overlapping audio, clean user-facing error card with **Retry** and **Next Channel**, and immediate cancellation (<500 ms) on Back/zap.

### Scenario B — Automatic Multi-Server Failover (US2 / SC-002, SC-003, SC-005)
1. Add one channel with matching `tvg-id` (or normalized name such as `Test News (720p)` and `Test News HD`) across 3 entries:
   - Server 1: non-responsive hanging endpoint (simulates stalled primary)
   - Server 2: HTTP 404 endpoint (immediate failure)
   - Server 3: working live HLS stream
2. Verify **Channels** shows **1 consolidated card** with a `3 servers` badge.
3. Open the channel and wait without pressing any buttons.
4. **Expected**:
   - After ~10 seconds, app displays `"Trying backup server 2 of 3..."` and moves off Server 1.
   - Within ~2 seconds of Server 2 failing, app displays `"Trying backup server 3 of 3..."` and starts Server 3 playback.
   - Re-opening the same channel in the same app session starts directly on working Server 3.
5. Repeat with all 3 servers offline/failing:
   - **Expected**: App stops retrying after all servers fail (no infinite loop), shows an all-servers-failed error card with **Retry**, and tapping **Retry** restarts from Server 1.

### Scenario C — Manual Server Selection on TV & Touch (US3 / SC-006)
1. Open a multi-server channel and bring up player controls (OK/Select on TV remote or tap on touch).
2. Confirm a **`Server X/Y`** button is visible for multi-server channels and **hidden** for single-server channels.
3. Select the **`Server X/Y`** button using D-pad / touch and choose a different server from the dialog.
4. **Expected**: Active server switches immediately, focus rings remain clearly visible on TV, and `Back` dismisses the dialog without exiting playback.

### Scenario D — Background Audio & Saved User Data Compatibility (FR-013, RC#1)
1. With **Background Audio Playback** enabled in **Settings**, play a failing/slow channel and press Home or lock the screen for >10 seconds.
2. **Expected**: No `ForegroundServiceDidNotStartInTimeException` crash; working backup streams continue audio playback cleanly.
3. Favorite a consolidated multi-server channel, verify it appears in **Favorites** and **Recent**, and confirm previously saved single-URL favorites still resolve to the consolidated channel entry.
