# Research & Root-Cause Findings: Channel Crash Prevention & Multi-Server Backup Failover

**Feature**: `001-playback-stability-failover` | **Date**: 2026-12-30

This document captures the concrete root-cause crash findings discovered in the existing OpenStream TV codebase and the architectural decisions for crash prevention, multi-server channel grouping, and automatic/manual backup server failover.

## Crash Root-Cause Audit & Decisions

### 1. Foreground Service Crash (`ForegroundServiceDidNotStartInTimeException`)

- **Finding**: `PlayerHolder.startPlaybackService()` calls `Context.startForegroundService(PlaybackService)` before `ExoPlayer` begins playing (`targetSdk = 34`), while `MainActivity` never binds a `MediaController`. On Android 8–14, if a channel fails, hangs, or closes before `MediaSessionService` promotes itself to foreground within the 5-second system deadline, Android kills the app with `ForegroundServiceDidNotStartInTimeException`.
- **Decision**: Replace direct `startForegroundService(PlaybackService)` calls with lazy `MediaController.Builder(appContext, SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))).buildAsync()` binding (wrapped in `runCatching` on the main looper) when background audio is enabled. Let Media3's `MediaSessionService` promote/demote the foreground notification automatically when playback actually starts/stops, and release/disconnect the controller in `PlayerHolder.stop()`.
- **Rationale**: Follows the official AndroidX Media3 lifecycle contract; eliminates `ForegroundServiceDidNotStartInTimeException` on dead or slow channels across API 21–34 while preserving lock-screen and background audio controls.
- **Alternatives considered**:
  - Calling `startForeground()` unconditionally inside `PlaybackService.onStartCommand()` — rejected because it adds manual notification channel boilerplate and leaves stale notifications displayed when channels fail to start.

### 2. OkHttp Header `IllegalArgumentException` & Cross-Thread Race

- **Finding**: `PlayerHolder.dynamicHttpFactory` passes raw `activeUserAgent` and `Referer` values directly to `Request.Builder.header(name, value)`. OkHttp throws `IllegalArgumentException` if M3U entries contain non-ASCII characters, control characters, or CR/LF sequences. Additionally, `activeUserAgent` and `activeHeaders` are plain non-`@Volatile` mutable variables read on OkHttp loader threads and written on the main thread during channel switches.
- **Decision**: Introduce a pure-Kotlin `UrlHeaderSanitizer` utility that validates/strips HTTP header values to printable ASCII (`0x20..0x7E`), rejects CR/LF and control characters, and falls back to `DEFAULT_USER_AGENT` when a custom `User-Agent` is invalid. Store active headers in an immutable `@Volatile` `HttpHeaderConfig` snapshot swapped atomically per server attempt, and wrap header application inside `OkHttpDataSource.Factory` with `runCatching`.
- **Rationale**: Guarantees OkHttp never throws on dirty real-world M3U headers and eliminates thread-visibility races during rapid channel zapping.
- **Alternatives considered**:
  - Using OkHttp `addUnsafeNonAscii()` — rejected because it still crashes on control characters/CR/LF and frequently triggers HTTP 400 rejections from upstream streaming servers.

### 3. Unsupported `rtmp://` Scheme & Malformed Stream URIs

- **Finding**: `M3uParser.isValidStreamUrl()` accepts `rtmp://` even though `app/build.gradle.kts` does not include `media3-datasource-rtmp`. It also accepts malformed strings like `http://` or URLs containing spaces or invalid URI brackets.
- **Decision**: Restrict supported stream schemes in `UrlHeaderSanitizer.sanitizeStreamUrl()` to `http`, `https`, and `rtsp`. Parse and validate via `java.net.URI` (requiring a non-blank host and rejecting whitespace/control characters). Wrap `ExoPlayer` calls (`setMediaItem`, `prepare`, `play`) in defensive `try/catch` blocks that route exceptions cleanly into failover/error state instead of crashing.
- **Rationale**: Honors Constitution Principle V by keeping the APK lean without adding legacy RTMP native/Java dependencies, while preventing runtime crashes on unsupported schemes or corrupted playlist entries.
- **Alternatives considered**:
  - Adding `media3-datasource-rtmp` — rejected because it enlarges APK size and dependency surface for legacy RTMP streams while still not protecting against malformed URLs.

### 4. `PlayerView` Surface Lifecycle & Hardware `MediaCodec` Fallbacks on Fire TV

- **Finding**: In `PlayerScreen.kt`, `AndroidView` attaches the singleton `ExoPlayer` inside `factory` and reassigns `view.player` on every recomposition in `update`, without detaching (`view.player = null`) in `onRelease`. `ExoPlayer.Builder` also uses default renderer settings without enabling decoder fallback, making constrained Fire TV sticks vulnerable to codec exceptions on unusual IPTV video/audio profiles.
- **Decision**:
  - Guard `AndroidView` `update` so `view.player` is assigned only when `view.player !== player`.
  - Add `onRelease = { view -> view.player = null }` to release surface bindings cleanly when leaving playback.
  - Configure `DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)` when constructing `ExoPlayer`.
  - Handle `PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW` with a single `seekToDefaultPosition()` + `prepare()` recovery attempt before advancing failover.
- **Rationale**: Eliminates stale/released-surface crashes across screen transitions and allows secondary/software decoder fallback for quirky IPTV encodings on Fire OS / Android TV hardware.
- **Alternatives considered**:
  - Creating a fresh `ExoPlayer` instance inside `PlayerScreen` — rejected because it breaks seamless background audio playback bridged with `PlaybackService`.

### 5. UI & Compose Runtime Edge-Case Crashes

- **Finding**:
  1. `channelMonogramColor()` in `BrowseScreen.kt` computes `abs(name.hashCode()) % monogramPalette.size`, which evaluates to a negative index when `hashCode() == Int.MIN_VALUE`, crashing with `IndexOutOfBoundsException`.
  2. `LazyVerticalGrid` and `QuickChannelDrawer` use `"${it.playlistId}_${it.streamUrl}"` as item keys, which can throw `IllegalArgumentException` on duplicate keys if any duplicate slips into the displayed list.
  3. `PlayerScreen.kt` casts `context.getSystemService(Context.AUDIO_SERVICE) as AudioManager` unsafely and calls `audioManager.setStreamVolume(...)` without catching `SecurityException` (thrown on Android 7+ when Do Not Disturb restricts volume changes).
- **Decision**:
  - Replace `abs(name.hashCode())` with `(name.hashCode() and Int.MAX_VALUE) % monogramPalette.size`.
  - Use guaranteed-unique canonical `Channel.id` values as Compose lazy-list/grid keys across `BrowseScreen` and `QuickChannelDrawer`.
  - Safe-cast `AudioManager` (`as? AudioManager`) and wrap volume/brightness updates in `runCatching`.
- **Rationale**: Fixes concrete runtime crash paths with minimal, zero-overhead changes.
- **Alternatives considered**:
  - Global `Thread.setDefaultUncaughtExceptionHandler` suppression — rejected because it cannot cleanly recover a broken Compose UI tree or prevent stuck playback state.

## Multi-Server Grouping & Failover Architecture Decisions

### 6. Pure-Kotlin Multi-Server Channel Grouping (`ChannelGrouper`)

- **Decision**: Introduce a pure-Kotlin `ChannelGrouper` in `com.openstream.tv.data` that consolidates entries representing the same broadcaster into a single `Channel` with an ordered `servers: List<StreamServer>` list:
  1. **Primary match key**: Normalized explicit `tvg-id` (lowercased, trimmed, stripping `iptv-org` quality suffixes such as `@SD`, `@HD`, `@FHD`, `@UHD`, `@4K`, `@1080p`, `@720p`, `@480p`, `@360p`).
  2. **Fallback match key** (when `tvg-id` is blank): Normalized channel name (lowercased, collapsed whitespace, stripping bracketed/parenthesized qualifiers like `[Geo-blocked]`, `[Not 24/7]`, `(720p)`, `(Backup)`, `(Server 1)` and trailing quality/mirror words like `HD`, `FHD`, `UHD`, `SD`, `4K`, `1080p`, `720p`, `480p`, `Server 1`, `Backup`, `Alt`, `Mirror`), while preserving numeric channel identifiers (e.g., `IRIB 1` vs. `IRIB 2`) and regional suffixes (e.g., `UK`, `US`, `Farsi`, `Kurdish`).
  3. **URL deduplication**: Identical normalized stream URLs within a channel group appear only once (keeping the richer metadata / header entry).
  4. **Metadata & header preservation**: Keep the richest available display metadata (non-null logo, non-default group, language) on `Channel`, while storing each server's own `userAgent`, `referrer`, `playlistId`, `playlistName`, and optional display `label` independently on `StreamServer`.
  5. **Unique IDs**: Assign guaranteed-unique canonical `Channel.id` values across the returned catalog list.
- **Rationale**: Directly matches real-world `iptv-org` Persian, Iran, and Kurdish M3U playlists with high precision and zero false merges between numbered/regional channels. Keeping `ChannelGrouper` pure Kotlin preserves fast JVM unit testing (Constitution Principle III & IV).
- **Alternatives considered**:
  - Grouping solely by exact `name` — rejected because mirrors frequently append `(720p)`, `HD`, or `[Geo-blocked]`.
  - Fuzzy edit-distance (Levenshtein) matching — rejected because it risks merging distinct channels such as `IRIB 1` and `IRIB 2`.

### 7. Deterministic Failover State Machine & Watchdog (`FailoverController`)

- **Decision**: Implement a pure-Kotlin `FailoverController` state machine in `com.openstream.tv.player`, driven by `PlayerHolder` exclusively on the main thread (`Dispatchers.Main.immediate`, matching ExoPlayer's main looper):
  - **Generation token**: Monotonic `playbackGeneration: Long` incremented on every `playChannel()`, `selectServer()`, `retry()`, `close/stop()`, or channel zap. Any delayed callback or watchdog firing whose captured generation does not match is discarded immediately.
  - **Unresponsive watchdog**: Cancellable 10-second coroutine job (`DEFAULT_UNRESPONSIVE_TIMEOUT_MS = 10_000L`) started when playback enters connecting/buffering and cancelled when `Player.STATE_READY` with playback active (or on error/stop/pause).
  - **Bounded automatic attempts**: Cap automatic failover at `MAX_AUTO_FAILOVER_ATTEMPTS = 5` distinct servers per playback cycle. Attempt order starts at the session's preferred server if remembered, otherwise index `0` (primary), then advances circularly through untried servers. When exhausted, stop retrying and emit an actionable error message with a Retry action that resets the attempt list.
  - **Session preference memory**: Maintain an in-memory `preferredServerUrlByChannelId` map so successfully started backup servers are selected first when re-opening that channel during the current app session; a fresh app launch naturally starts back at the primary server order.
  - **Live-window recovery**: Allow a single `seekToDefaultPosition()` + `prepare()` retry for `ERROR_CODE_BEHIND_LIVE_WINDOW` before failing over to the next server.
- **Rationale**: Separating failover logic from Android/ExoPlayer enables deterministic JVM unit tests without mocking Android framework classes, satisfies SC-003 (10–12s timeout failover) and SC-004 (<500ms zap cancellation), and works seamlessly in both foreground UI and background audio playback.
- **Alternatives considered**:
  - Driving failover inside `PlayerScreen` via Compose `LaunchedEffect` — rejected because it stops working when the player UI is closed during background audio playback and couples business logic directly to UI composables.

### 8. Zero New Dependencies & Permissions

- **Decision**: All crash fixes, header/URL sanitization, multi-server grouping, coroutine watchdog timing, Media3 `MediaController` binding, and server-picker UI use libraries already present in `app/build.gradle.kts` (`media3-session`, `media3-exoplayer`, `kotlinx-coroutines-android`, `okhttp3`, Compose Material 3).
- **Rationale**: Satisfies Constitution Principle V (lean Fire TV Stick footprint and minimal permissions).
- **Alternatives considered**: None required.
