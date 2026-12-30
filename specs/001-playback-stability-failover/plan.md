# Implementation Plan: Channel Crash Prevention & Multi-Server Backup Failover

**Branch**: `001-playback-stability-failover` | **Date**: 2026-12-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/001-playback-stability-failover/spec.md`

## Summary

Fix five concrete crash root causes discovered in the existing OpenStream TV codebase (foreground service start timeout on `targetSdk = 34`, OkHttp `IllegalArgumentException` and cross-thread header race, unsupported `rtmp://` and malformed URIs, `PlayerView` surface lifecycle / missing decoder fallback, and Compose UI edge cases) and add multi-server broadcaster grouping with automatic bounded failover and a TV/touch manual server picker—using zero new third-party dependencies or permissions.

## Technical Context

**Language/Version**: Kotlin 2.0.21 (JVM target 17), Gradle 8.9 (JDK 17–21), Android Gradle Plugin 8.5.2

**Primary Dependencies**: Jetpack Compose (BOM 2024.09.03, Material 3), AndroidX Media3 1.4.1 (ExoPlayer, HLS, DASH, RTSP, UI, Session, OkHttp DataSource), OkHttp 4.12.0, Coil Compose 2.7.0, Kotlin Coroutines 1.8.1 (no new dependencies)

**Storage**: On-device `SharedPreferences` and local app cache directory (`m3u_cache`) via `PreferencesStore`

**Testing**: JUnit 4 host-JVM unit tests (`testDebugUnitTest`) + manual Fire TV / Android TV and touch device smoke tests

**Target Platform**: Android API 21–34 (Amazon Fire TV Stick / Fire OS 5+, Android TV, Android phones & tablets) as a single universal APK

**Project Type**: Android TV & mobile application (single `:app` Gradle module)

**Performance Goals**: Immediate failover (<2s) on connection/HTTP errors; 10s bounded timeout on unresponsive streams; <500ms cancellation on zap/Back; 60 fps browse grid and player controls

**Constraints**: Standalone privacy-first client (no backend/telemetry), offline cache-first startup, API 21 compatibility, low Fire TV Stick RAM footprint, cross-platform Windows/macOS/Linux builds

**Scale/Scope**: Hundreds to low thousands of M3U channels across built-in and custom playlists; up to 5 automatic failover attempts per playback cycle; 2 core screens (`BrowseScreen`, `PlayerScreen`)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Principle / Constraint | Pre-Design | Post-Design | Notes |
|------------------------|------------|-------------|-------|
| **I. Universal TV-First & Touch-Adaptive UX** | PASS | PASS | `Server X/Y` pill, `ServerSelectionDialog`, and error card all use `TvFocusableSurface` with full D-pad focus rings, predictable Back behavior, and touch support; UTF-8/RTL preserved. |
| **II. Standalone, Privacy-First & Cache-First Data** | PASS | PASS | Failover servers come exclusively from enabled local/custom M3U playlists; zero backend/telemetry; Favorites/Recents stay on-device with backward-compatible URL matching. |
| **III. Resilient Playback & Pure-Kotlin Parsing** | PASS | PASS | `UrlHeaderSanitizer`, `ChannelGrouper`, and `FailoverController` are pure Kotlin (zero Android dependencies); Media3 `MediaController` properly bridges `PlaybackService`; decoder fallback & live-window recovery enabled. |
| **IV. Test-Verified Core Logic & Reproducible Builds** | PASS | PASS | Host-JVM unit tests planned for `UrlHeaderSanitizer`, `ChannelGrouper`, `FailoverController`, and `M3uParser`; verified via `gradlew.bat` / `gradlew testDebugUnitTest`. |
| **V. Simplicity & Lightweight Fire TV Footprint** | PASS | PASS | Flat existing package structure (`model`, `data`, `player`, `ui`); zero new dependencies, modules, DI frameworks, or permissions; `rtmp://` excluded rather than pulling native RTMP libraries. |
| **Platform, Technical & Security Constraints** | PASS | PASS | API 21–34 compatible, `Build.VERSION` safe, strict `http`/`https`/`rtsp` URI validation, printable ASCII HTTP header sanitization, no secret/keystore changes. |

## Project Structure

### Documentation (this feature)

```text
specs/001-playback-stability-failover/
├── plan.md                                  # This file
├── research.md                              # Phase 0 crash root-cause audit & decisions
├── data-model.md                            # Phase 1 entities, validation & state machine
├── quickstart.md                            # Phase 1 end-to-end validation guide
├── contracts/
│   └── playback-failover-contracts.md       # Phase 1 module & UI contracts
└── checklists/
    └── requirements.md                      # Spec quality validation checklist
```

### Source Code (repository root)

```text
app/src/main/java/com/openstream/tv/
├── model/
│   └── Models.kt                            # Extend Channel with StreamServer list, tvgId & helpers
├── data/
│   ├── UrlHeaderSanitizer.kt                # NEW: pure-Kotlin URL, logo & ASCII header sanitizer + tag extractor
│   ├── ChannelGrouper.kt                    # NEW: pure-Kotlin multi-server grouping, dedup & unique ID builder
│   ├── M3uParser.kt                         # Emit sanitized URLs/headers, tvgId & extract server labels
│   └── ChannelRepository.kt                 # Group cached/refreshed channels via ChannelGrouper
├── player/
│   ├── FailoverController.kt                # NEW: pure-Kotlin failover state machine & session preference map
│   └── PlayerHolder.kt                      # MediaController binding, decoder fallback, @Volatile headers, watchdog & failover orchestration
└── ui/
    ├── MainViewModel.kt                     # Multi-server lookup via containsStreamUrl(), selectServer(), non-disruptive refresh
    ├── BrowseScreen.kt                      # Safe monogram hash, unique channel.id keys, multi-server badge
    └── PlayerScreen.kt                      # PlayerView release guard, safe AudioManager, failover status, Server X/Y picker & dialog

app/src/test/java/com/openstream/tv/
├── M3uParserTest.kt                         # Extend with rtmp/malformed URL, bad header & tvg-id tests
├── UrlHeaderSanitizerTest.kt                # NEW: URL, logo, header ASCII/CRLF & label extraction tests
├── ChannelGrouperTest.kt                    # NEW: grouping, non-merge (IRIB 1 vs 2, UK vs US), dedup & RTL tests
└── FailoverControllerTest.kt                # NEW: auto failover, attempt cap, manual select, session memory & retry tests
```

**Structure Decision**: Reuse the repository's existing single-module `:app` layout and flat package hierarchy (`model`, `data`, `player`, `ui`) to strictly honor Constitution Principle V. Pure-Kotlin logic (`UrlHeaderSanitizer`, `ChannelGrouper`, `FailoverController`) lives alongside its consumers with zero Android imports so host-JVM tests execute fast and deterministically.

## Complexity Tracking

No Constitution violations require justification. All changes stay within the existing package structure, dependencies, permissions, and API 21–34 target range.
