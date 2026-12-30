---
description: "Dependency-ordered implementation tasks for Channel Crash Prevention & Multi-Server Backup Failover"
---

# Tasks: Channel Crash Prevention & Multi-Server Backup Failover

**Input**: Design documents from `/specs/001-playback-stability-failover/`
**Prerequisites**: `plan.md`, `spec.md`, `research.md`, `data-model.md`, `contracts/playback-failover-contracts.md`, `quickstart.md`

**Tests**: Host-JVM JUnit 4 unit tests are included per Constitution Principle IV ("Test-Verified Core Logic & Reproducible Builds") for all pure-Kotlin parsing, sanitization, channel grouping, and failover logic.

**Organization**: Tasks are grouped by user story (P1 → P2 → P3) so each story can be implemented, tested, and verified as an independent increment.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: User story label (`[US1]`, `[US2]`, `[US3]`) — used only in User Story phases
- All file paths are relative to the repository root (`openstream-tv/`)

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Confirm clean baseline build and test execution before modifying code

- [X] T001 Verify baseline host-JVM test suite passes via `.\gradlew.bat testDebugUnitTest` (JDK 17–21) in `app/build.gradle.kts`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Shared multi-server domain model and pure-Kotlin sanitization primitives required by all user stories

**⚠️ CRITICAL**: Complete this phase before beginning any user story phase.

- [X] T002 [P] Add `StreamServer` (`url`, `userAgent`, `referrer`, `playlistId`, `playlistName`, `label`) and extend `Channel` with optional `tvgId: String? = null`, non-empty `servers: List<StreamServer>` default wrapping `streamUrl`, and helpers `serverCount`, `hasBackupServers`, `containsStreamUrl(url)` in `app/src/main/java/com/openstream/tv/model/Models.kt`
- [X] T003 [P] Create pure-Kotlin `UrlHeaderSanitizer` (zero Android imports) implementing `sanitizeStreamUrl()` (trimmed non-blank, scheme in `{http, https, rtsp}` only, rejecting `rtmp://`, valid `java.net.URI` with non-blank host, no whitespace or ASCII control chars `< 0x20` or `0x7F`), `sanitizeLogoUrl()` (`{http, https}` with valid non-blank host), `sanitizeHeaderValue()` (printable ASCII `0x20..0x7E`, rejecting CR/LF/NUL/blank), and `extractServerLabel()` in `app/src/main/java/com/openstream/tv/data/UrlHeaderSanitizer.kt`
- [X] T004 Update `M3uParser` to sanitize stream URLs, logo URLs, and `User-Agent`/`Referer` headers via `UrlHeaderSanitizer`, preserve explicit `tvgId` on `Channel`, and populate the primary `StreamServer` with `extractServerLabel()` (depends on T002, T003) in `app/src/main/java/com/openstream/tv/data/M3uParser.kt`

**Checkpoint**: Shared models, URL/header sanitization, and sanitized M3U parsing are ready — user story phases can begin.

---

## Phase 3: User Story 1 - Crash-Free Channel Playback & Safe Recovery (Priority: P1) 🎯 MVP

**Goal**: Eliminate all five identified channel playback and UI crash root causes so malformed streams, invalid headers, unsupported schemes, codec/surface faults, background service timeouts, and rapid zapping never crash or freeze the app.

**Independent Test**: Run `UrlHeaderSanitizerTest` and `M3uParserTest` via `.\gradlew.bat testDebugUnitTest`, then smoke-test a playlist containing malformed URLs, `rtmp://`, non-ASCII headers, broken logos, HTTP 404/500 streams, and rapid TV remote Up/Down zapping—confirming zero crashes and continuous responsive navigation.

### Tests for User Story 1

> **NOTE**: Write these tests FIRST and verify they fail before completing implementation fixes.

- [X] T005 [P] [US1] Create `UrlHeaderSanitizerTest` covering `{http, https, rtsp}` acceptance, `rtmp://` and malformed/empty-host/whitespace URL rejection, printable ASCII `0x20..0x7E` header sanitization (rejecting CR/LF/NUL/non-ASCII), logo URL validation, and tag label extraction in `app/src/test/java/com/openstream/tv/UrlHeaderSanitizerTest.kt`
- [X] T006 [P] [US1] Extend `M3uParserTest` to verify `rtmp://` and malformed URLs are skipped, non-ASCII/CR-LF headers sanitize to `null`, explicit `tvgId` is preserved on `Channel`, and UTF-8/RTL Persian and Kurdish channel metadata parses intact in `app/src/test/java/com/openstream/tv/M3uParserTest.kt`

### Implementation for User Story 1

- [X] T007 [P] [US1] Harden `PlaybackService` with defensive `runCatching` guards around `MediaSession` creation/release and safe `onTaskRemoved` cleanup in `app/src/main/java/com/openstream/tv/player/PlaybackService.kt`
- [X] T008 [US1] Fix playback crashes in `PlayerHolder`: replace direct `startForegroundService(PlaybackService)` calls with lazy `MediaController.Builder(appContext, SessionToken(...)).buildAsync()` binding (released on `stop()`), add atomic `@Volatile HttpHeaderConfig` snapshot with `runCatching` inside `OkHttpDataSource.Factory`, enable `DefaultRenderersFactory(appContext).setEnableDecoderFallback(true)`, recover once from `PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW` via `seekToDefaultPosition() + prepare()`, enforce main-looper confinement (`Dispatchers.Main.immediate`) with monotonic `playbackGeneration: Long` cancellation on rapid zapping, and wrap all `ExoPlayer` calls in `runCatching` in `app/src/main/java/com/openstream/tv/player/PlayerHolder.kt`
- [X] T009 [P] [US1] Fix Compose UI crash paths in `BrowseScreen`: replace `abs(name.hashCode()) % monogramPalette.size` with `(name.hashCode() and Int.MAX_VALUE) % monogramPalette.size` in `channelMonogramColor()` and switch `LazyVerticalGrid` keys to guaranteed-unique `it.id` in `app/src/main/java/com/openstream/tv/ui/BrowseScreen.kt`
- [X] T010 [P] [US1] Fix `PlayerView` surface lifecycle and system-service crash paths in `PlayerScreen`: assign `view.player` in `update` only when `view.player !== player`, add `onRelease = { view -> view.player = null }`, safe-cast `AudioManager` (`as? AudioManager`), wrap `setStreamVolume()` and `window.attributes` brightness mutations in `runCatching`, switch `QuickChannelDrawer` keys to `it.id`, and safely request TV focus on the error-card Retry button (`runCatching`) in `app/src/main/java/com/openstream/tv/ui/PlayerScreen.kt`
- [X] T011 [US1] Verify US1 host-JVM unit tests pass via `.\gradlew.bat testDebugUnitTest` (depends on T005–T010) in `app/build.gradle.kts`

**Checkpoint**: User Story 1 (MVP) is independently functional — channel selection, playback errors, rapid zapping, and background audio never crash.

---

## Phase 4: User Story 2 - Automatic Failover to Backup Broadcast Servers (Priority: P2)

**Goal**: Consolidate multiple backup server URLs for the same broadcaster into one catalog channel entry and automatically fail over on connection/HTTP/decoding errors or a 10-second unresponsive timeout, capped at 5 automatic attempts per cycle, with session preference memory and backward-compatible Favorites/Recents.

**Independent Test**: Run `ChannelGrouperTest` and `FailoverControllerTest` via `.\gradlew.bat testDebugUnitTest`, then load a multi-server test playlist (Server 1 hanging, Server 2 HTTP error, Server 3 valid HLS stream) and confirm catalog deduplication, automatic progression through Server 1 → 2 → 3 with status text, session preference reuse, and clean all-servers-failed error + Retry.

### Tests for User Story 2

> **NOTE**: Write these tests FIRST and verify they fail before completing implementation.

- [X] T012 [P] [US2] Create `ChannelGrouperTest` covering grouping by normalized `tvgId` (stripping `@SD`/`@HD`/`@FHD`/`@UHD`/`@4K`/`@1080p`/`@720p`/`@480p`/`@360p`), fallback normalized name grouping (stripping `[Geo-blocked]`, `[Not 24/7]`, `(720p)`, `(Backup)`, `(Server 1)`, `HD`, `FHD`, `SD`, `4K`, `Server <n>`, `Backup`, `Alt`, `Mirror`), non-merge of distinct channels (`IRIB 1` vs `IRIB 2`, `Channel A UK` vs `Channel A US`), identical URL deduplication, independent per-server header retention, richest display metadata selection, guaranteed-unique `Channel.id` assignment, and UTF-8/RTL Persian and Kurdish channel names in `app/src/test/java/com/openstream/tv/ChannelGrouperTest.kt`
- [X] T013 [P] [US2] Create `FailoverControllerTest` covering `startChannel()` (primary index `0` or remembered session preference), sequential circular failover on error/timeout via `onServerFailed()`, `MAX_AUTO_FAILOVER_ATTEMPTS = 5` cap, `AllFailed` exhaustion without infinite looping, `retryFromStart()` reset to index `0`, `onPlaybackSucceeded()` session preferred-server memory (`preferredServerUrlByChannelId`), and `clear()` cancellation in `app/src/test/java/com/openstream/tv/FailoverControllerTest.kt`

### Implementation for User Story 2

- [X] T014 [P] [US2] Create pure-Kotlin `ChannelGrouper` (zero Android imports) implementing `groupChannels(rawChannels: List<Channel>): List<Channel>` with explicit `tvgId` normalization, fallback normalized name matching, identical stream URL deduplication, independent per-server `StreamServer` headers/labels, richest channel metadata merge, and guaranteed-unique canonical `Channel.id` in `app/src/main/java/com/openstream/tv/data/ChannelGrouper.kt`
- [X] T015 [P] [US2] Create pure-Kotlin `FailoverController` (zero Android imports) with `FailoverState`, sealed `FailoverDecision` (`TryServer`, `AllFailed`), `DEFAULT_UNRESPONSIVE_TIMEOUT_MS = 10_000L`, `MAX_AUTO_FAILOVER_ATTEMPTS = 5`, `startChannel()`, `selectManualServer()`, `onServerFailed()`, `onPlaybackSucceeded()`, `retryFromStart()`, `clear()`, and in-memory `preferredServerUrlByChannelId` map in `app/src/main/java/com/openstream/tv/player/FailoverController.kt`
- [X] T016 [US2] Replace `deduplicateChannels` with `ChannelGrouper.groupChannels(...)` in both `loadCached()` and `refreshPlaylists()` (depends on T014) in `app/src/main/java/com/openstream/tv/data/ChannelRepository.kt`
- [X] T017 [US2] Integrate `FailoverController` and a cancellable 10-second coroutine watchdog timer into `PlayerHolder`: extend `PlayerPlaybackState` with `activeServerIndex: Int = 0`, `totalServers: Int = 1`, `activeServerLabel: String? = null`, `isFailingOver: Boolean = false`, `failoverMessage: String? = null`; advance failover on playback errors and 10s unresponsive/buffering timeouts (guarded by `playbackGeneration`); cancel watchdog on `STATE_READY`/`isPlaying == true`/`stop()`/`pause()`; emit clear all-servers-failed error when exhausted; wire `retry()` to `retryFromStart()` (depends on T008, T015) in `app/src/main/java/com/openstream/tv/player/PlayerHolder.kt`
- [X] T018 [US2] Update `MainViewModel` so Favorites, Recent, `toggleFavorite()`, and `maybeAutoPlayLastChannel()` resolve consolidated channels via `Channel.containsStreamUrl(url)` (preserving legacy single-URL saved data), and ensure background `refreshPlaylists()` updates `allChannels` without disrupting active channel playback (depends on T016, T017) in `app/src/main/java/com/openstream/tv/ui/MainViewModel.kt`
- [X] T019 [US2] Update `PlayerScreen` buffering overlay to display `playbackState.failoverMessage` (e.g., `"Trying backup server 2 of 3..."`) when `isFailingOver` is `true` while keeping TV remote keys (`Back`, `Up`/`Down`, `ChannelUp`/`ChannelDown`, `Left`/`Menu`) immediately responsive (depends on T017) in `app/src/main/java/com/openstream/tv/ui/PlayerScreen.kt`
- [X] T020 [US2] Verify US1 + US2 host-JVM unit tests pass via `.\gradlew.bat testDebugUnitTest` (depends on T012–T019) in `app/build.gradle.kts`

**Checkpoint**: User Stories 1 and 2 are both independently functional — multi-server channels deduplicate cleanly and automatically fail over on error or 10-second stall.

---

## Phase 5: User Story 3 - Backup Server Visibility & Manual Server Selection (Priority: P3)

**Goal**: Show viewers which server is active (`Server X/Y`), display a multi-server badge in the catalog, and let TV remote and touch users manually pick any server from player controls or the error card without cluttering single-server channels.

**Independent Test**: Open a multi-server channel, verify `Server X/Y` appears in controls (and is hidden on single-server channels), open the server picker via TV D-pad or touch, switch to another server, confirm immediate switch + updated active indicator, and verify `Back` closes the dialog cleanly.

### Tests for User Story 3

- [X] T021 [P] [US3] Extend `FailoverControllerTest` to verify `selectManualServer(serverIndex)` switches immediately to the selected index, resets `attemptedIndices` to `{serverIndex}` and `attemptCount` to `1`, and continues automatic failover through remaining untried servers if the manually chosen server fails in `app/src/test/java/com/openstream/tv/FailoverControllerTest.kt`

### Implementation for User Story 3

- [X] T022 [US3] Add `selectServer(context, serverIndex, qualityPref, enableBackgroundService)` to `PlayerHolder` delegating to `FailoverController.selectManualServer(serverIndex)` with generation increment, watchdog reset, and per-server header swap (depends on T017) in `app/src/main/java/com/openstream/tv/player/PlayerHolder.kt`
- [X] T023 [US3] Add `selectServer(serverIndex: Int)` in `MainViewModel` (`app/src/main/java/com/openstream/tv/ui/MainViewModel.kt`) and pass `onSelectServer = viewModel::selectServer` from `MainActivity` (`app/src/main/java/com/openstream/tv/MainActivity.kt`) into `PlayerScreen` (depends on T022)
- [X] T024 [P] [US3] Add multi-server visibility and `ServerSelectionDialog` in `PlayerScreen`: show focusable `Server ${activeServerIndex + 1}/${totalServers}` `PlayerPillButton` in bottom controls only when `playbackState.totalServers > 1`, show server count in top bar subtitle, add a `"Switch Server"` action on the error card when `totalServers > 1`, implement `ServerSelectionDialog` with `TvFocusableSurface` D-pad focus rings, playlist/label attribution, `ACTIVE` badge, and `Back` dismissal, and match the active channel in `QuickChannelDrawer` by `channel.id` (depends on T023) in `app/src/main/java/com/openstream/tv/ui/PlayerScreen.kt`
- [X] T025 [P] [US3] Add a subtle multi-server badge (e.g., `"2 servers"` / `"3 servers"`) on `ChannelCard` when `channel.hasBackupServers` is `true` in `app/src/main/java/com/openstream/tv/ui/BrowseScreen.kt`

**Checkpoint**: All three user stories (crash prevention, automatic backup failover, and manual server selection) are complete and independently testable.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Full build/test gate and constitution/quickstart alignment across all stories

- [X] T026 Run full host-JVM test suite (`.\gradlew.bat testDebugUnitTest`) and release APK build (`.\gradlew.bat assembleRelease`) to verify compilation, unit tests, and packaging in `app/build.gradle.kts`
- [X] T027 Audit modified files against `.specify/memory/constitution.md` (zero new dependencies/permissions, pure-Kotlin `UrlHeaderSanitizer`/`ChannelGrouper`/`FailoverController`, API 21 compatibility, UTF-8/RTL support) and verify `specs/001-playback-stability-failover/quickstart.md` validation steps align with implemented behavior

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: Starts immediately — confirms clean baseline build.
- **Foundational (Phase 2)**: Depends on Phase 1 — **BLOCKS** all user stories (`Models.kt`, `UrlHeaderSanitizer.kt`, `M3uParser.kt`).
- **User Story 1 (Phase 3 - P1 MVP)**: Depends on Phase 2 — delivers crash-free playback independently.
- **User Story 2 (Phase 4 - P2)**: Depends on Phase 2 (and `T008` in `PlayerHolder.kt` for clean integration) — delivers multi-server grouping and automatic failover.
- **User Story 3 (Phase 5 - P3)**: Depends on Phase 4 (`T017` failover state in `PlayerHolder.kt`) — delivers server visibility and manual server selection.
- **Polish (Phase 6)**: Depends on Phases 3–5 completion.

### Parallel Opportunities

- **Phase 2**: `T002` (`Models.kt`) and `T003` (`UrlHeaderSanitizer.kt`) run in parallel before `T004` (`M3uParser.kt`).
- **Phase 3 (US1)**: `T005`, `T006` (tests) and `T007` (`PlaybackService.kt`), `T009` (`BrowseScreen.kt`), `T010` (`PlayerScreen.kt`) touch separate files and can run in parallel alongside `T008` (`PlayerHolder.kt`).
- **Phase 4 (US2)**: `T012`, `T013` (tests) and `T014` (`ChannelGrouper.kt`), `T015` (`FailoverController.kt`) all touch distinct files and run in parallel before `T016` (`ChannelRepository.kt`) and `T017` (`PlayerHolder.kt`).
- **Phase 5 (US3)**: `T021` (test) can run in parallel with `T022`; `T024` (`PlayerScreen.kt`) and `T025` (`BrowseScreen.kt`) run in parallel after `T023`.

---

## Parallel Example: User Story 2

```text
# Launch US2 pure-Kotlin unit tests & core modules in parallel (distinct files):
T012 [P] [US2] Create ChannelGrouperTest in app/src/test/java/com/openstream/tv/ChannelGrouperTest.kt
T013 [P] [US2] Create FailoverControllerTest in app/src/test/java/com/openstream/tv/FailoverControllerTest.kt
T014 [P] [US2] Create ChannelGrouper in app/src/main/java/com/openstream/tv/data/ChannelGrouper.kt
T015 [P] [US2] Create FailoverController in app/src/main/java/com/openstream/tv/player/FailoverController.kt

# Then integrate sequentially:
T016 [US2] Update ChannelRepository -> T017 [US2] Update PlayerHolder -> T018 [US2] Update MainViewModel & T019 [US2] Update PlayerScreen
```

---

## Implementation Strategy

### MVP First (User Story 1 Only)

1. Complete Phase 1 (Setup) + Phase 2 (Foundational).
2. Complete Phase 3 (User Story 1 — Crash Prevention).
3. **STOP and VALIDATE**: Run `.\gradlew.bat testDebugUnitTest` and verify crash-free playback on Fire TV / phone.

### Incremental Delivery

1. Setup + Foundational → shared models & sanitizer ready.
2. Add User Story 1 (P1) → eliminates all 5 channel crash root causes (MVP).
3. Add User Story 2 (P2) → consolidates broadcaster backup servers + automatic 10s failover.
4. Add User Story 3 (P3) → exposes `Server X/Y` indicator, catalog badge, and TV/touch manual server selector.
5. Run Phase 6 (Polish) → full `testDebugUnitTest` + `assembleRelease` gate and Constitution audit.

---

## Notes

- All tasks follow strict format `- [ ] TXXX [P?] [USx?] Description with exact file path`.
- No new Gradle dependencies or Android permissions are introduced (Constitution Principle V).
- Pure-Kotlin modules (`UrlHeaderSanitizer`, `ChannelGrouper`, `FailoverController`, `M3uParser`) must keep zero Android imports so JVM unit tests remain fast and deterministic on Windows, macOS, and Linux.
