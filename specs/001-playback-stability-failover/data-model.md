# Data Model: Channel Crash Prevention & Multi-Server Backup Failover

**Feature**: `001-playback-stability-failover` | **Date**: 2026-12-30

## Entities

### 1. `StreamServer`

Represents a single playable broadcast endpoint (primary or backup) for a `Channel`.

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `url` | `String` | Yes | Sanitized, playable stream URL (`http`, `https`, or `rtsp`). |
| `userAgent` | `String?` | No | Per-server HTTP `User-Agent` (sanitized printable ASCII, `null` if absent/invalid). |
| `referrer` | `String?` | No | Per-server HTTP `Referer` (sanitized printable ASCII, `null` if absent/invalid). |
| `playlistId` | `String` | Yes | ID of the playlist source that provided this server. |
| `playlistName` | `String` | Yes | Display name of the playlist source for attribution in the server picker. |
| `label` | `String?` | No | Optional human-friendly label extracted from tags (e.g., `"720p"`, `"HD"`, `"Backup"`, `"Geo-blocked"`). |

### 2. `Channel`

Represents a single logical broadcast channel shown once in the catalog, backed by one or more `StreamServer` entries.

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `id` | `String` | Yes | Guaranteed-unique canonical identifier across the catalog (used as Compose lazy key & session map key). |
| `tvgId` | `String?` | No | Optional raw broadcast identifier from `#EXTINF` `tvg-id`. |
| `name` | `String` | Yes | Primary UTF-8 display name (supports Persian/Farsi, Kurdish, Arabic, Latin). |
| `streamUrl` | `String` | Yes | Primary server URL (matches `servers.first().url` for backward compatibility). |
| `logoUrl` | `String?` | No | Sanitized `http`/`https` artwork URL, or `null` if absent/invalid. |
| `group` | `String` | Yes | Display category (defaults to playlist name or `"General"`). |
| `language` | `String?` | No | Optional language metadata from `#EXTINF` `tvg-language`. |
| `playlistId` | `String` | Yes | Primary playlist ID. |
| `playlistName` | `String` | Yes | Primary playlist display name. |
| `userAgent` | `String?` | No | Primary server `User-Agent` (mirrors `servers.first().userAgent`). |
| `referrer` | `String?` | No | Primary server `Referer` (mirrors `servers.first().referrer`). |
| `servers` | `List<StreamServer>` | Yes | Ordered, URL-deduplicated list of servers (`index 0` = primary; `index >= 1` = backups). Must be non-empty. |

**Computed Helpers**:
- `serverCount: Int` → `servers.size.coerceAtLeast(1)`
- `hasBackupServers: Boolean` → `servers.size > 1`
- `containsStreamUrl(url: String): Boolean` → `servers.any { it.url == url } || streamUrl == url`

### 3. `HttpHeaderConfig`

Immutable, thread-safe snapshot of request headers read atomically by `OkHttpDataSource.Factory`.

| Field | Type | Description |
|-------|------|-------------|
| `userAgent` | `String` | Sanitized `User-Agent` header value (defaults to `DEFAULT_USER_AGENT`). |
| `headers` | `Map<String, String>` | Additional validated headers (e.g., `"Referer"` -> sanitized value). |

### 4. `FailoverState`

Ephemeral state tracked per active playback cycle by `FailoverController`.

| Field | Type | Description |
|-------|------|-------------|
| `channelId` | `String` | Canonical ID of the channel being played. |
| `servers` | `List<StreamServer>` | Ordered servers for the active channel. |
| `activeServerIndex` | `Int` | Zero-based index of the currently active server. |
| `attemptedIndices` | `Set<Int>` | Indices already tried in the current playback cycle. |
| `attemptCount` | `Int` | Number of server attempts started in the current cycle (capped at `maxAutoAttempts`). |
| `isFailingOver` | `Boolean` | `true` while advancing automatically to a backup server. |
| `failoverMessage` | `String?` | Concise status text (e.g., `"Trying backup server 2 of 3..."`). |
| `exhausted` | `Boolean` | `true` once all untried servers (or the auto-attempt cap) have failed. |
| `lastErrorReason` | `String?` | User-friendly summary of the most recent failure. |

### 5. `FailoverDecision` (Sealed Hierarchy)

Output returned by `FailoverController` transitions so `PlayerHolder` executes side effects cleanly:

- `TryServer(server: StreamServer, serverIndex: Int, totalServers: Int, isFailover: Boolean, statusMessage: String?)`
- `AllFailed(message: String, totalAttempted: Int, totalServers: Int)`

### 6. `PlayerPlaybackState` (Extended)

Existing state flow emitted by `PlayerHolder`, extended with server visibility fields:

| Field | Type | Default | Description |
|-------|------|---------|-------------|
| `isPlaying` | `Boolean` | `false` | Whether media is actively playing. |
| `isBuffering` | `Boolean` | `false` | Whether player is connecting/buffering. |
| `errorMessage` | `String?` | `null` | User-facing error when playback fails / all servers exhausted. |
| `videoTracks` | `List<VideoTrackOption>` | `emptyList()` | Available adaptive/manual video quality options. |
| `selectedQualityLabel` | `String` | `"Auto"` | Active video quality label. |
| `activeServerIndex` | `Int` | `0` | Zero-based index of the current server. |
| `totalServers` | `Int` | `1` | Total distinct servers available for the active channel. |
| `activeServerLabel` | `String?` | `null` | Optional display label for the active server (e.g., `"720p"`, `"Backup"`). |
| `isFailingOver` | `Boolean` | `false` | `true` while automatically trying a backup server. |
| `failoverMessage` | `String?` | `null` | Transient status string displayed on the buffering overlay. |

## Validation Rules

1. **Stream URLs (`UrlHeaderSanitizer.sanitizeStreamUrl`)**:
   - Trimmed non-blank string; strip Kodi pipe suffix (`|...`) before parsing.
   - Scheme MUST be `http`, `https`, or `rtsp` (case-insensitive). `rtmp://` and all other schemes are rejected.
   - Must parse cleanly via `java.net.URI` with a non-blank `host` and contain no whitespace or ASCII control characters (`< 0x20` or `0x7F`).
2. **HTTP Headers (`UrlHeaderSanitizer.sanitizeHeaderValue`)**:
   - Reject `null`, blank, or values containing CR (`\r`), LF (`\n`), NUL (`\u0000`), or any character outside printable ASCII (`0x20..0x7E`).
   - Invalid custom `User-Agent` falls back to `DEFAULT_USER_AGENT`; invalid `Referer` is dropped (`null`).
3. **Logo Artwork URLs (`UrlHeaderSanitizer.sanitizeLogoUrl`)**:
   - Must use `http` or `https` and parse with a valid non-blank host; otherwise set to `null` (UI renders channel monogram safely).
4. **Channel Grouping Key Rules (`ChannelGrouper`)**:
   - **Rule A (preferred)**: If `tvg-id` is non-blank, key is `"id:" + normalizedTvgId`, where `@SD`, `@HD`, `@FHD`, `@UHD`, `@4K`, `@1080p`, `@720p`, `@480p`, `@360p` suffixes are stripped and lowercased.
   - **Rule B (fallback)**: If `tvg-id` is blank, key is `"name:" + normalizedName`, where bracketed/parenthesized metadata (`[Geo-blocked]`, `[Not 24/7]`, `(720p)`, `(Backup)`, `(Server 1)`) and trailing quality/mirror words (`HD`, `FHD`, `UHD`, `SD`, `4K`, `1080p`, `720p`, `480p`, `Server <n>`, `Backup`, `Alt`, `Mirror`) are removed, whitespace collapsed, and lowercased.
   - **Non-merge guarantee**: Distinct digits forming channel identity (`IRIB 1` vs `IRIB 2`) and regional/language codes (`UK`, `US`, `Farsi`, `Kurdish`) remain intact in the normalized key.
5. **Backward Compatibility for Persisted User Data (`PreferencesStore`)**:
   - Favorites (`Set<String>`), Recent URLs (`List<String>`), and `lastChannelUrl` (`String?`) continue to be stored as URL strings with zero schema migration risk.
   - Lookup against the consolidated catalog matches a `Channel` whenever `channel.containsStreamUrl(savedUrl)` is `true`.

## Failover State Transitions

```mermaid
stateDiagram-v2
    [*] --> Connecting: playChannel() / retry() / selectServer()
    Connecting --> Playing: STATE_READY & playback active (records session preferred server)
    Connecting --> FailingOver: Player error or 10s watchdog timeout (untried server & attempts < cap)
    Connecting --> Exhausted: Player error or 10s watchdog timeout (all tried or cap reached)
    Playing --> Connecting: BEHIND_LIVE_WINDOW (single seekToDefaultPosition recovery)
    Playing --> FailingOver: Mid-stream error or unrecoverable stall (untried server & attempts < cap)
    Playing --> Exhausted: Mid-stream error or stall (all tried or cap reached)
    FailingOver --> Connecting: TryServer(nextIndex)
    Exhausted --> Connecting: User clicks Retry (resets attemptedIndices)
    Playing --> Connecting: User manually picks different server
    Connecting --> [*]: Zap / Back / stop() (increments generation, cancels watchdog)
    Playing --> [*]: Zap / Back / stop() (increments generation, cancels watchdog)
    FailingOver --> [*]: Zap / Back / stop() (increments generation, cancels watchdog)
    Exhausted --> [*]: Zap / Back / stop() (increments generation, cancels watchdog)
```
