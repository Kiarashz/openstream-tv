# OpenStream TV Constitution

## Core Principles

### I. Universal TV-First & Touch-Adaptive UX

OpenStream TV MUST ship as a single universal APK supporting Amazon Fire TV Stick
(Fire OS 5+ / API 21+), Android TV, and Android phones and tablets.

- `android.software.leanback` and `android.hardware.touchscreen` MUST remain optional
  (`android:required="false"`) in `AndroidManifest.xml`, and the launcher activity MUST
  declare both `LAUNCHER` and `LEANBACK_LAUNCHER` categories.
- Every interactive UI control MUST be fully navigable via TV D-pad/remote with a visible
  focus indicator (using `TvFocusableSurface` or equivalent explicit focus styling) and
  predictable `Back` behavior; no user flow may require touch input on TV devices.
- Player controls MUST preserve remote channel-zapping ergonomics (Up/Down channel switch,
  Left/Menu quick channel drawer, OK/Select controls overlay) alongside touch gestures on
  phones and tablets.
- All UI layouts, channel titles, and search filters MUST render UTF-8 and right-to-left
  scripts (including Persian/Farsi and Kurdish) cleanly without truncation bugs or encoding
  loss.

*Rationale*: Fire TV and Android TV users rely exclusively on remote controls from across
the room, while phone and tablet users expect responsive touch controls from the same APK.

### II. Standalone, Privacy-First & Cache-First Data

OpenStream TV MUST operate as a fully standalone client with no required accounts, no
proprietary backend, and no telemetry, analytics, or advertising SDKs.

- All user state (playlist sources, favorites, recent channels, playback settings) MUST be
  persisted locally on-device (`PreferencesStore`) and MUST NOT be transmitted to third
  parties.
- Startup MUST load cached playlists from local disk immediately before refreshing enabled
  playlists concurrently over the network (`ChannelRepository`).
- Network failures, HTTP errors, or malformed remote playlists MUST fall back to cached
  playlist data when available and surface concise, non-crashing status feedback to the
  user.
- Built-in playlist upgrades MUST preserve user enable/disable toggles and custom M3U
  playlists without data loss.

*Rationale*: Public IPTV feeds are frequently intermittent; cache-first startup and graceful
degradation guarantee instant launch and resilience on unreliable living-room Wi-Fi.

### III. Resilient Media Playback & Standards-Compliant M3U Parsing

Live stream playback and playlist parsing MUST tolerate real-world IPTV stream quirks
without crashing or leaking system resources.

- Playback MUST use AndroidX Media3 (ExoPlayer) bridged with a foreground
  `MediaSessionService` (`PlaybackService`) so HLS, DASH, RTSP, and progressive streams
  work reliably and background audio obeys the user's Background Audio setting.
- Stream requests MUST honor per-channel `User-Agent` and `Referer` headers parsed from
  `#EXTINF` attributes, `#EXTVLCOPT` directives, and Kodi pipe URL syntax, and MUST map
  playback failures to actionable user-facing error messages with a one-click retry path.
- Users MUST retain control over global quality caps (`Auto`, `1080p`, `720p`, `480p`),
  live per-stream track selection, and aspect ratio modes.
- `M3uParser` MUST remain pure Kotlin with zero Android framework dependencies, tolerate
  malformed entries and commas inside quoted attributes, and reject non-stream URL schemes
  outside `http`, `https`, `rtsp`, and `rtmp`.

*Rationale*: IPTV playlists vary widely in formatting and server requirements; isolating
parsing from Android APIs keeps it deterministic, fast, and trivially unit-testable.

### IV. Test-Verified Core Logic & Reproducible Builds

Core non-UI logic MUST be verified by automated host-JVM unit tests, and builds MUST remain
reproducible across Windows, macOS, and Linux.

- Changes to M3U parsing, playlist/channel data transformations, URL validation, or state
  reducers MUST include or update unit tests under `app/src/test` covering both normal and
  malformed/edge-case inputs (including UTF-8/RTL metadata).
- Every change MUST compile and pass `testDebugUnitTest` through the committed Gradle
  wrapper (`.\gradlew.bat` on Windows, `./gradlew` on macOS/Linux) prior to merge.
- Repository files MUST remain cross-platform compatible: `gradlew` MUST preserve LF line
  endings and executable mode (`100755`), `gradlew.bat` MUST preserve CRLF line endings,
  and machine-local files (`local.properties`, `.idea/`, `.gradle/`, build outputs, APKs,
  and keystores) MUST never be committed.

*Rationale*: Fast JVM tests and clean cross-platform Gradle hygiene prevent regressions
regardless of developer OS or IDE configuration.

### V. Simplicity & Lightweight Fire TV Footprint

Architecture and dependencies MUST stay lean to maintain snappy performance and low memory
usage on constrained Fire TV Stick hardware.

- The codebase MUST maintain a clear, flat package separation (`model`, `data`, `player`,
  `ui`) without speculative abstraction layers, DI frameworks, or multi-module overhead
  unless complexity concretely demands it.
- Adding a new third-party dependency, Android permission, or background service MUST be
  justified in the feature plan against APK size, RAM usage, and API 21 (Fire OS 5+)
  compatibility.
- Any deviation from these principles MUST be documented with explicit rationale and
  rejected alternatives in the feature's `plan.md` Complexity Tracking section.

*Rationale*: Budget streaming sticks have tight RAM and storage ceilings; avoiding bloat
directly preserves startup speed, zapping latency, and long-term maintainability.

## Platform, Technical & Security Constraints

- **Target Platforms & SDKs**: `minSdk = 21` (Fire OS 5+ / Android 5.0+), `compileSdk = 34`,
  `targetSdk = 34`. All new API usage above API 21 MUST be guarded with `Build.VERSION.SDK_INT`
  checks or AndroidX compatibility wrappers.
- **Core Toolchain**: Kotlin 2.x with Jetpack Compose (Material 3), AndroidX Media3
  (ExoPlayer + MediaSession), OkHttp, Coil, and Kotlin Coroutines. Builds target JVM 17
  bytecode using Gradle 8.9 on JDK 17–21.
- **Network & Cleartext Policy**: `android:usesCleartextTraffic="true"` is permitted strictly
  to support public `http://` IPTV streams and user-supplied M3U playlists. Custom playlist
  URLs MUST be validated to `http://` or `https://`, and cached playlist filenames MUST be
  sanitized against path traversal.
- **Permissions Minimization**: Only permissions required for streaming, wake locking,
  foreground media playback, and playback notifications (`INTERNET`, `ACCESS_NETWORK_STATE`,
  `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`,
  `POST_NOTIFICATIONS`) may be declared unless explicitly justified and approved.
- **Signing & Secrets**: Release sideload builds may default to debug signing locally, but
  production signing keystores and credentials (`*.jks`, `*.keystore`, `keystore.properties`)
  MUST never be committed to version control.

## Development Workflow & Quality Gates

- **Specification-First Planning**: Non-trivial features SHOULD follow the Spec Kit flow
  (`specify` -> `plan` -> `tasks` -> `implement`) so platform impacts (Fire TV remote,
  phone touch, API 21 compatibility, playback lifecycle) are evaluated before coding.
- **Constitution Check Gate**: Every `plan.md` MUST verify compliance against Principles I–V
  and the Platform, Technical & Security Constraints before implementation begins.
- **Verification Gate**: Before a task or PR is marked complete, the contributor MUST run
  `testDebugUnitTest` (and `assembleRelease` when changing manifest, Gradle, ProGuard, or
  packaging config) and verify zero regressions.
- **Manual Device Smoke Checks**: UI, focus, or playback changes SHOULD be smoke-tested on
  both a TV/D-pad target (Fire TV / Android TV emulator or device) and a touch device to
  confirm focus rings, remote keybindings, and background audio behavior.

## Governance

This constitution is the authoritative source of architectural, platform, and quality rules
for OpenStream TV and supersedes ad-hoc conventions when conflicts arise.

- **Amendment Procedure**: Proposed amendments MUST update `.specify/memory/constitution.md`,
  include a Sync Impact Report during review (removed prior to final commit), state the
  rationale for the change, and note any impacted Spec Kit artifacts or active feature plans.
- **Versioning Policy**: Constitution versions follow Semantic Versioning (`MAJOR.MINOR.PATCH`):
  - **MAJOR**: Backward-incompatible removal or redefinition of a core principle or
    mandatory constraint.
  - **MINOR**: Addition of a new principle/section or material expansion of binding guidance.
  - **PATCH**: Clarifications, wording improvements, or non-semantic fixes.
- **Compliance Review**: All feature plans, task lists, and code reviews MUST check
  compliance with the active constitution. Intentional exceptions require explicit written
  justification in the relevant `plan.md` and maintainer approval.

**Version**: 1.0.0 | **Ratified**: 2026-12-30 | **Last Amended**: 2026-12-30
