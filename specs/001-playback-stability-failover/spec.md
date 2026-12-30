# Feature Specification: Channel Crash Prevention & Multi-Server Backup Failover

**Feature Branch**: `001-playback-stability-failover`

**Created**: 2026-12-30

**Status**: Draft

**Input**: User description: "the app keeps crashing on some channels that we want to be fixed and also some broadcaster may have a channel on multiple backup servers which should be chosen if the primary server does not respond."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Crash-Free Channel Playback & Safe Recovery (Priority: P1)

A viewer browses the channel catalog on a TV or mobile device and opens any channel—including
channels with malformed stream links, unusual broadcast metadata, invalid custom headers,
broken artwork, incompatible media encodings, or servers that fail abruptly. Regardless of
how broken a channel or stream is, the application never crashes, freezes, or closes
unexpectedly. Instead, it catches the failure cleanly, explains what happened in plain
language, keeps TV remote and touch navigation responsive, and lets the viewer retry or
immediately switch to another channel.

**Why this priority**: Crashing on channel selection completely interrupts viewing, forces a
full app relaunch on Fire TV / Android TV remotes, and makes the app feel unreliable. Fixing
crashes is the foundational prerequisite before automatic server failover can run reliably.

**Independent Test**: Can be fully tested by opening a curated test playlist containing
malformed URLs, empty or corrupted stream payloads, unsupported media formats, invalid
header values, broken logos, and rapidly zapping across failing channels on both TV remote
and touch controls—confirming zero crashes and continuous responsive navigation.

**Acceptance Scenarios**:

1. **Given** a channel whose stream address, headers, artwork, or media stream is malformed
   or incompatible, **When** the viewer selects that channel from any tab (Channels,
   Favorites, Recent, Search, or the in-player channel drawer), **Then** the application
   remains running without crashing and displays a clear, non-technical error message with
   Retry and channel-navigation options.
2. **Given** a channel is actively playing and the stream encounters an unexpected decoding,
   format, or server error mid-broadcast, **When** the failure occurs, **Then** the
   application catches the error gracefully without closing or freezing, preserves player
   navigation (Back, channel up/down, quick channel drawer), and allows immediate recovery.
3. **Given** a viewer rapidly zaps across multiple channels (including broken or
   unresponsive channels) using TV remote Up/Down keys or touch controls, **When** channel
   switches happen in quick succession, **Then** prior playback attempts are cleanly
   cancelled without race-condition crashes, audio overlap, or stuck loading indicators.

---

### User Story 2 - Automatic Failover to Backup Broadcast Servers (Priority: P2)

A viewer selects a broadcaster channel that is available from multiple stream servers
(a primary server and one or more backup servers across the same playlist or multiple enabled
playlists). The application starts with the primary server. If that server fails to connect,
rejects the request, returns an unplayable stream, or does not respond within a bounded
timeout, the application automatically switches to the next backup server in sequence until
playback starts or all available servers for that channel have been tried.

**Why this priority**: Public live TV streams frequently go offline or become congested on a
single host while the same broadcaster's mirror server works normally. Automatic failover
dramatically increases playback success without forcing the viewer to manually hunt through
duplicate channel listings.

**Independent Test**: Can be fully tested with a test playlist where a single channel has
three servers (Server 1 unreachable/timing out, Server 2 returning an error, Server 3
serving a valid stream) and verifying that selecting the channel automatically advances from
Server 1 to Server 2 to Server 3 and begins playing without user intervention.

**Acceptance Scenarios**:

1. **Given** a channel with a primary server and at least one working backup server,
   **When** the viewer selects the channel and the primary server fails immediately (network
   error, server rejection, or unplayable format), **Then** the application automatically
   tries the next backup server, displays brief status feedback indicating failover is in
   progress (e.g., trying Server 2 of 3), and starts playback seamlessly once a working
   server responds.
2. **Given** a channel whose primary server hangs without responding or delivering playable
   media, **When** the unresponsive timeout elapses without playback starting, **Then** the
   application cancels the stalled attempt and automatically fails over to the next backup
   server.
3. **Given** a channel is playing on one server and that stream drops or stalls
   unrecoverably mid-playback, **When** the interruption occurs, **Then** the application
   automatically attempts the remaining untried backup servers for that channel before
   declaring playback failed.
4. **Given** a channel where every configured server (primary and all backups) fails or does
   not respond, **When** the last backup server fails, **Then** the application stops
   retrying automatically (no infinite loop), remains responsive, and displays a clear error
   message stating that all available servers failed, with a Retry action that restarts the
   failover sequence from the beginning.
5. **Given** a channel with multiple servers is consolidated into a single channel entry in
   the catalog, **When** the viewer adds that channel to Favorites or re-opens it from Recent
   or Auto-Play Last Channel, **Then** the channel retains all of its backup servers so
   failover continues to work consistently from every entry point.

---

### User Story 3 - Backup Server Visibility & Manual Server Selection (Priority: P3)

When watching a channel that has multiple available servers, a viewer can see which server
is currently active (for example, `Server 2 / 3`) and can manually pick a different server
from the player controls using either a TV remote or touch screen—helpful when the active
server has poor video quality, buffering, or audio sync issues even though it has not
completely failed.

**Why this priority**: Automatic failover handles dead or unresponsive servers, while manual
server switching gives viewers control when a live mirror is technically reachable but
degraded. It builds naturally on the grouped multi-server channel model from User Story 2.

**Independent Test**: Can be fully tested by opening a channel with multiple working servers,
opening the player controls via TV remote OK/Select or touch tap, selecting a different
server from the server selector, and confirming playback switches to the chosen server and
updates the active server indicator.

**Acceptance Scenarios**:

1. **Given** the viewer is watching a channel that has two or more servers, **When** the
   viewer opens the player controls overlay, **Then** a Server option displays the active
   server index and total count (e.g., `Server 1/3`) and is navigable by both TV remote
   D-pad and touch.
2. **Given** the viewer opens the server selector for a multi-server channel, **When** the
   viewer chooses a specific backup server, **Then** playback switches immediately to the
   selected server; if that chosen server fails, automatic failover continues through the
   remaining untried servers.
3. **Given** the viewer is watching a channel with only one server, **When** the viewer opens
   the player controls overlay, **Then** no unnecessary server-switching control clutters
   the interface.

---

### Edge Cases

- **Duplicate stream URLs for the same channel**: If multiple playlists list the exact same
  stream URL for a channel, that URL MUST appear only once in the channel's server list so
  failover never wastes time retrying an identical failing URL.
- **Similar but distinct channels**: Channels with distinct identities (e.g., "News 1" vs.
  "News 2", or regional variants like "Channel A UK" vs. "Channel A US") MUST NOT be
  incorrectly merged into a single channel's backup list.
- **User switches channel or exits player during failover**: If the viewer presses Back,
  zaps to another channel, or stops playback while a failover timeout or server switch is in
  progress, the pending failover MUST be cancelled immediately so a previous channel never
  hijacks the screen or plays audio in the background.
- **Playlist refresh while watching**: If playlists are refreshed in the background while a
  multi-server channel is playing, ongoing playback MUST NOT crash or restart unexpectedly.
- **Background audio mode**: When a viewer locks the screen or leaves the app with
  background audio enabled, a sudden stream error MUST still avoid crashing; if a backup
  server is available, failover should proceed cleanly without requiring foreground UI.
- **All network connectivity lost**: When the device has no network connection, failover
  MUST fail cleanly without crashing or hanging, and clearly inform the viewer that the
  stream could not be reached.
- **Very large number of backup servers**: If a popular channel has many duplicate entries
  (e.g., 10+ URLs across playlists), failover MUST cap automatic attempts per playback
  session or remain cancellable at any moment so the viewer is never trapped waiting.
- **Unicode / RTL channel names**: Channels with Persian (Farsi), Kurdish, Arabic, or mixed
  Latin/RTL names MUST group accurately without garbling characters or breaking display.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The application MUST handle all channel loading, metadata parsing, artwork
  loading, stream initialization, and playback errors gracefully so that selecting, playing,
  or switching away from any channel never crashes or freezes the application.
- **FR-002**: The application MUST validate and sanitize channel stream URLs, custom
  request headers, artwork links, and display metadata before passing them to playback or
  rendering components, rejecting or safely ignoring invalid values without throwing
  unhandled errors.
- **FR-003**: Rapid channel zapping (TV remote Up/Down, Channel Up/Down, quick channel
  drawer, or touch controls) MUST cancel any in-flight playback startup or failover timers
  from the previous channel before starting the newly selected channel.
- **FR-004**: When loading channels from one or more enabled playlists, the system MUST
  group multiple distinct stream URLs belonging to the same broadcaster channel into a
  single channel entry with an ordered list of stream servers (primary first, followed by
  backup servers), while eliminating duplicate identical stream URLs.
- **FR-005**: Channel grouping MUST match entries belonging to the same broadcaster using
  their shared broadcast identifier when available, or a normalized channel name (case- and
  whitespace-insensitive, ignoring trailing quality/server tags such as HD, FHD, SD, 1080p,
  720p, or Server/Backup labels) without merging distinct numbered or regional channels.
- **FR-006**: When grouping entries for a channel, the system MUST preserve the richest
  available display metadata (such as channel logo, category, and language) and retain each
  individual server's specific request headers (such as custom User-Agent or Referrer)
  independently per server.
- **FR-007**: When playback of a channel's active server fails due to a connection error,
  server rejection, malformed/unsupported media, or decoding error, the system MUST
  automatically advance to the next untried backup server in that channel's server list.
- **FR-008**: When a channel's active server fails to deliver playable playback within a
  bounded startup/stall timeout (default: 10 seconds), the system MUST treat the server as
  unresponsive and automatically fail over to the next untried backup server.
- **FR-009**: During automatic failover, the player MUST display concise, non-intrusive
  progress feedback indicating which server is being attempted (e.g., "Trying backup server
  2 of 3...") while keeping all TV remote and touch controls (Back, channel zap, channel
  drawer) immediately responsive.
- **FR-010**: Within a single playback attempt, the system MUST try each backup server at
  most once (up to a bounded automatic failover limit) and MUST stop retrying automatically
  once all servers have failed, presenting a clear error message with a Retry action that
  resets the attempt list and tries again.
- **FR-011**: When a backup server successfully starts playback for a channel, the system
  MUST remember that working server as the preferred starting server for that channel during
  the current app session so re-opening the channel starts faster.
- **FR-012**: For channels with two or more servers, the player controls MUST display an
  indicator of the active server and allow the viewer to manually choose any server for that
  channel using either TV remote D-pad navigation (with clear focus styling) or touch input.
- **FR-013**: Favorites, Recent history, and Auto-Play Last Channel MUST continue to work
  transparently for both single-server and multi-server channels—including migrating or
  matching previously saved single-URL favorites and recents so existing user data is never
  lost.
- **FR-014**: Every new or modified user control (error overlay, failover status, server
  selector) MUST support full TV remote D-pad navigation with visible focus rings as well as
  touch interaction, and MUST display RTL and UTF-8 channel names accurately.

### Key Entities *(include if feature involves data)*

- **Stream Server (Backup Source)**: A single playable endpoint for a channel, consisting of
  its stream URL, optional per-server HTTP request headers (User-Agent, Referrer), source
  playlist attribution, and optional label (such as quality or server tag extracted from the
  playlist entry).
- **Channel**: A logical broadcast channel shown once in the catalog, containing display
  identity (canonical identifier, display name, logo, category, language) and an ordered
  collection of one or more **Stream Servers** (index 0 as primary, subsequent entries as
  backups).
- **Failover Session**: The ephemeral playback-recovery state for the currently active
  channel, tracking the active server index, the set of servers already attempted in the
  current cycle, whether failover is in progress, and the last working server remembered for
  the session.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: **Zero playback crashes**: 100% of test cases involving malformed stream URLs,
  corrupted or unsupported streams, invalid headers, broken artwork, mid-stream drops, and
  rapid channel zapping complete without any application crash or unresponsiveness.
- **SC-002**: **Automatic backup recovery**: When a channel's primary server is unreachable
  or returns an error and a working backup server exists, playback automatically switches to
  a working backup server and starts without user action in 100% of tested failover
  scenarios.
- **SC-003**: **Bounded failover responsiveness**: An unresponsive (hanging) primary server
  triggers automatic failover to the next backup server within 10–12 seconds, and immediate
  connection/HTTP failures trigger failover in under 2 seconds.
- **SC-004**: **Immediate user cancellation**: Pressing Back or zapping to a different
  channel during an active failover cancels the pending switch and responds within 500 ms
  with no stray audio or unexpected screen hijack.
- **SC-005**: **Catalog deduplication clarity**: Broadcaster channels appearing on multiple
  backup servers across enabled playlists appear as a single consolidated entry in the
  channel catalog while retaining all distinct backup server endpoints, reducing duplicate
  channel clutter by 100% for matched multi-server entries.
- **SC-006**: **Full TV & touch accessibility**: Viewers on both Fire TV / Android TV
  remotes and touch devices can view server status, switch servers manually, retry failed
  channels, and zap away from failing channels in 3 button presses/taps or fewer.

## Assumptions

- **Backup server discovery**: Broadcaster backup servers come from existing M3U/M3U8
  playlists (either multiple entries for the same channel within one playlist or matching
  channel entries across multiple enabled built-in and custom playlists). No external
  server-discovery backend is required, preserving the app's standalone privacy-first model.
- **Channel grouping defaults**: Matching prioritizes an explicit broadcast identifier when
  present, falling back to normalized channel names (stripping common quality/mirror
  suffixes like `HD`, `FHD`, `SD`, `4K`, `1080p`, `720p`, `[Geo-blocked]`, `(720p)`, or
  `Server 1`/`Backup`). Entries whose numbers distinguish separate channels (e.g., `IRIB 1`
  vs. `IRIB 2`) remain distinct channels.
- **Unresponsive timeout default**: A 10-second timeout per server for initial playback
  startup (or unrecoverable buffering stall) provides a practical balance between tolerating
  slow live HLS segment startup and avoiding long viewer wait times.
- **Failover attempt cap**: Automatic failover cycles through up to 5 distinct servers per
  channel per playback attempt (while all distinct servers remain accessible via manual
  server selection) so channels with many broken mirrors do not keep the viewer waiting
  indefinitely.
- **Session preference persistence**: Remembering the last working server for a channel is
  scoped to the current app session so that when a primary server recovers later, a fresh
  launch naturally returns to the playlist's primary server order.
- **Backward compatibility with saved user data**: Existing saved favorites, recent history,
  and last-played channel URLs continue to match their consolidated multi-server channel if
  any of the channel's server URLs matches the saved URL.
