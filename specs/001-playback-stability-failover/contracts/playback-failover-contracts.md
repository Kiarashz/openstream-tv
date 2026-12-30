# Interface Contracts: Channel Crash Prevention & Multi-Server Backup Failover

**Feature**: `001-playback-stability-failover` | **Date**: 2026-12-30

This document defines the internal module contracts and UI interaction contracts governing crash prevention, multi-server grouping, and backup failover.

## 1. `UrlHeaderSanitizer` (`com.openstream.tv.data`)

Pure-Kotlin object with zero Android framework dependencies.

- `sanitizeStreamUrl(rawUrl: String): String?`
  - Trims whitespace, requires scheme in `{http, https, rtsp}` (case-insensitive), validates via `java.net.URI` with non-blank host, rejects control chars and whitespace.
  - Returns normalized URL string or `null` if unsafe/unplayable.
- `sanitizeLogoUrl(rawUrl: String?): String?`
  - Same as above, restricted to `{http, https}`. Returns `null` if absent or invalid.
- `sanitizeHeaderValue(rawValue: String?): String?`
  - Returns trimmed value if non-blank and every character is printable ASCII (`0x20..0x7E`); otherwise returns `null`.
- `extractServerLabel(rawName: String, groupTitle: String? = null): String?`
  - Extracts concise tag metadata (e.g., `720p`, `1080p`, `HD`, `SD`, `Backup`, `Geo-blocked`) for display in the manual server picker. Returns `null` if none found.

## 2. `ChannelGrouper` (`com.openstream.tv.data`)

Pure-Kotlin object consolidating raw parsed playlist entries into unique `Channel` records with ordered backup `StreamServer` lists.

- `groupChannels(rawChannels: List<Channel>): List<Channel>`
  - **Preserves input order** for primary channel appearance and primary server selection (`servers[0]`).
  - **Deduplicates identical stream URLs** within each group so failover never retries the same URL twice.
  - **Isolates per-server headers**: Each `StreamServer` keeps its own sanitized `userAgent`, `referrer`, `playlistId`, `playlistName`, and optional `label`.
  - **Merges richest display metadata**: Keeps the first non-null `logoUrl`, non-blank `language`, and meaningful `group`.
  - **Prevents false merges**: Numbered channels (`IRIB 1` vs. `IRIB 2`) and regional/language variants (`UK` vs. `US`) remain distinct entries.
  - **Guarantees unique `Channel.id`**: Collisions are disambiguated deterministically so Compose lazy keys never crash.

## 3. `FailoverController` (`com.openstream.tv.player`)

Pure-Kotlin, deterministic state machine with zero Android/coroutine dependencies.

- Constants:
  - `DEFAULT_UNRESPONSIVE_TIMEOUT_MS = 10_000L`
  - `MAX_AUTO_FAILOVER_ATTEMPTS = 5`
- Operations:
  - `startChannel(channel: Channel, preferredIndex: Int? = null): FailoverDecision`
    - Initializes a fresh `FailoverState`. Uses `preferredIndex` if valid, otherwise the remembered session server URL for `channel.id` if present, otherwise `0`.
  - `selectManualServer(serverIndex: Int): FailoverDecision`
    - Switches immediately to `serverIndex`, resets `attemptedIndices` to `{serverIndex}` and `attemptCount` to `1` so subsequent failures still auto-fail over through remaining untried servers.
  - `onServerFailed(reason: String): FailoverDecision`
    - Selects the next untried server index in circular order if `attemptCount < min(servers.size, maxAutoAttempts)`.
    - Returns `TryServer(..., isFailover = true, statusMessage = "Trying backup server X of Y...")` or `AllFailed(...)` when exhausted.
  - `onPlaybackSucceeded()`
    - Clears `isFailingOver` and `failoverMessage`, records the active server's URL in `preferredServerUrlByChannelId[channelId]` for the current session.
  - `retryFromStart(): FailoverDecision`
    - Clears `attemptedIndices` and restarts cleanly from index `0` (or preferred start if retrying a fresh cycle—uses `0` so primary server is re-tested when user explicitly taps Retry).
  - `clear()`
    - Clears active ephemeral state when playback stops (retains session preferred-server map).
  - `currentState(): FailoverState?`
    - Snapshot of current failover state.

## 4. `PlayerHolder` (`com.openstream.tv.player`)

Singleton Media3 ExoPlayer & MediaSession coordinator confined to the main looper (`Dispatchers.Main.immediate`).

- **Lifecycle & Safety Guarantees**:
  - Uses `DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)`.
  - Uses lazy `MediaController.Builder(...).buildAsync()` binding for `PlaybackService` instead of calling `startForegroundService()` directly; disconnects controller on `stop()`.
  - Atomic `@Volatile HttpHeaderConfig` snapshot passed into `OkHttpDataSource.Factory` with `runCatching` header writes.
  - Every `playChannel()`, `selectServer()`, `retry()`, and `stop()` increments `playbackGeneration: Long` and cancels the active watchdog coroutine job immediately (`< 500 ms` cancellation guarantee).
  - All `ExoPlayer` calls (`setMediaItem`, `prepare`, `play`, `seekToDefaultPosition`) are wrapped in `runCatching`; exceptions route directly to failover/error state rather than crashing.
  - On `PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW`, attempts a single `seekToDefaultPosition() + prepare()` recovery per server before advancing failover.
- **Public API**:
  - `playChannel(context, channel, qualityPref, enableBackgroundService)`
  - `selectServer(context, serverIndex, qualityPref, enableBackgroundService)`
  - `retry(context, channel, qualityPref, enableBackgroundService)`
  - `stop(context)`
  - `pause()`
  - `togglePlayPause()`
  - `applyGlobalQuality(pref)`
  - `selectVideoTrack(option)`
  - `playbackState: StateFlow<PlayerPlaybackState>`

## 5. UI Interaction Contracts (`PlayerScreen`, `BrowseScreen`, `MainViewModel`)

### `PlayerScreen`
- **PlayerView lifecycle**: Assign `view.player` only when `view.player !== player`; clear `view.player = null` in `onRelease`.
- **Safe system services**: Safe-cast `AudioManager` (`as? AudioManager`); guard `setStreamVolume` and `window.attributes.screenBrightness` with `runCatching`.
- **Buffering / Failover Overlay**:
  - When `playbackState.isBuffering && playbackState.errorMessage == null`, show spinner plus `playbackState.failoverMessage` when `isFailingOver == true` (e.g., `"Trying backup server 2 of 3..."`), otherwise `"Connecting to ${channel.name}..."`.
  - Keep TV remote keys (`Back`, `Up`/`Down`, `ChannelUp`/`ChannelDown`, `Menu`/`Left`) active during failover.
- **Error Card**:
  - Shown when `playbackState.errorMessage != null` (after single server or all servers fail).
  - Displays channel name, plain-language error message, and focusable **Retry** and **Next Channel** actions (plus **Switch Server** button when `playbackState.totalServers > 1`).
- **Server Selector Control (US3)**:
  - **Hidden** when `playbackState.totalServers <= 1`.
  - **Shown** in bottom controls overlay as a focusable `PlayerPillButton` reading `Server ${activeServerIndex + 1}/${totalServers}` when `playbackState.totalServers > 1`.
  - Clicking opens `ServerSelectionDialog`, listing each `StreamServer` with index (`Server 1`, `Server 2`, ...), source playlist name, optional label (e.g., `720p`, `Backup`), and `ACTIVE` badge on the current server.
  - Full D-pad navigation with visible focus rings and `Back` closes the dialog cleanly.

### `BrowseScreen` & `MainViewModel`
- Channel cards, Favorites, Recent, Search, and `QuickChannelDrawer` use guaranteed-unique `channel.id` as Compose `key`.
- `channelMonogramColor()` uses `(name.hashCode() and Int.MAX_VALUE) % monogramPalette.size`.
- Multi-server channel cards display a subtle badge (e.g., `2 servers` / `3 servers`) when `channel.hasBackupServers` is `true`.
- Favorites, Recent, and Auto-Play Last Channel match channels via `channel.containsStreamUrl(url)`.
- Background playlist refresh updates `allChannels` without restarting or interrupting the currently active channel playback.
- UTF-8 and RTL channel names (Persian/Farsi, Kurdish, Arabic) render cleanly with ellipsis truncation and zero garbling.
