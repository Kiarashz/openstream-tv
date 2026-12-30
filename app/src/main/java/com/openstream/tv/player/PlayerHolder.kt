package com.openstream.tv.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.openstream.tv.data.UrlHeaderSanitizer
import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer
import com.openstream.tv.model.VideoQualityPref
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

data class VideoTrackOption(
    val label: String,
    val height: Int,
    val bitrate: Int,
    val trackGroup: TrackGroup?,
    val trackIndex: Int,
    val isSelected: Boolean
)

data class HttpHeaderConfig(
    val userAgent: String,
    val headers: Map<String, String> = emptyMap()
)

data class PlayerPlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val errorMessage: String? = null,
    val videoTracks: List<VideoTrackOption> = emptyList(),
    val selectedQualityLabel: String = "Auto",
    val activeServerIndex: Int = 0,
    val totalServers: Int = 1,
    val activeServerLabel: String? = null,
    val isFailingOver: Boolean = false,
    val failoverMessage: String? = null
)

/**
 * Shared singleton ExoPlayer holder bridged with [PlaybackService] via lazy Media3
 * [MediaController] binding, coordinating crash-safe playback and automatic multi-server
 * failover with a cancellable 10-second unresponsive watchdog.
 */
@OptIn(UnstableApi::class)
object PlayerHolder {

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @Volatile
    private var activeHttpConfig = HttpHeaderConfig(DEFAULT_USER_AGENT)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val failoverController = FailoverController()

    private var watchdogJob: Job? = null
    private var currentQualityPref: VideoQualityPref = VideoQualityPref.AUTO
    private var currentEnableBackgroundService: Boolean = true
    private var currentAppContext: Context? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null

    @Volatile
    private var playbackGeneration: Long = 0L
    private var behindLiveRecoveryAttempted: Boolean = false
    private var uaFallbackAttemptedForCurrentServer: Boolean = false
    private var activeServerRef: StreamServer? = null
    private var activeChannel: Channel? = null

    private val _playbackState = MutableStateFlow(PlayerPlaybackState())
    val playbackState: StateFlow<PlayerPlaybackState> = _playbackState.asStateFlow()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val dynamicHttpFactory: OkHttpDataSource.Factory by lazy {
        OkHttpDataSource.Factory { request ->
            val cfg = activeHttpConfig
            val builder = request.newBuilder()
            try {
                builder.header("User-Agent", cfg.userAgent)
            } catch (_: Throwable) {
            }
            for ((k, v) in cfg.headers) {
                try {
                    builder.header(k, v)
                } catch (_: Throwable) {
                }
            }
            okHttpClient.newCall(builder.build())
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val p = exoPlayer ?: return
            when (state) {
                Player.STATE_READY -> {
                    cancelWatchdog()
                    behindLiveRecoveryAttempted = false
                    failoverController.onPlaybackSucceeded()
                    val serverIdx = (failoverController.currentState()?.activeServerIndex ?: 0) + 1
                    Log.i(TAG, "Playing [${activeChannel?.name}] server $serverIdx (${activeServerRef?.label ?: "primary"})")
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = p.isPlaying,
                        isBuffering = false,
                        errorMessage = null,
                        isFailingOver = false,
                        failoverMessage = null
                    )
                }
                Player.STATE_BUFFERING -> {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = p.isPlaying,
                        isBuffering = true
                    )
                    if (activeChannel != null && _playbackState.value.errorMessage == null) {
                        scheduleWatchdog(playbackGeneration)
                    }
                }
                Player.STATE_ENDED -> {
                    cancelWatchdog()
                    if (activeChannel != null && p.playWhenReady) {
                        handleServerFailure("Stream ended unexpectedly.", playbackGeneration)
                    } else {
                        _playbackState.value = _playbackState.value.copy(
                            isPlaying = false,
                            isBuffering = false
                        )
                    }
                }
                else -> {
                    _playbackState.value = _playbackState.value.copy(
                        isPlaying = p.isPlaying,
                        isBuffering = false
                    )
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                cancelWatchdog()
                failoverController.onPlaybackSucceeded()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    isBuffering = false,
                    errorMessage = null,
                    isFailingOver = false,
                    failoverMessage = null
                )
            } else {
                _playbackState.value = _playbackState.value.copy(isPlaying = false)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            cancelWatchdog()
            val httpCode = extractHttpStatusCode(error)
            Log.w(
                TAG,
                "Playback error on [${activeChannel?.name}] server=${activeServerRef?.url} code=${error.errorCodeName} http=$httpCode msg=${error.message}",
                error
            )

            if ((httpCode == 403 || httpCode == 401) &&
                !uaFallbackAttemptedForCurrentServer &&
                activeServerRef?.userAgent == null
            ) {
                uaFallbackAttemptedForCurrentServer = true
                Log.i(TAG, "Retrying [${activeChannel?.name}] with fallback User-Agent after HTTP $httpCode")
                activeHttpConfig = activeHttpConfig.copy(userAgent = FALLBACK_USER_AGENT)
                val retried = runCatching {
                    val p = exoPlayer ?: return@runCatching false
                    p.prepare()
                    p.playWhenReady = true
                    true
                }.getOrDefault(false)
                if (retried) {
                    scheduleWatchdog(playbackGeneration)
                    return
                }
            }

            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
                !behindLiveRecoveryAttempted
            ) {
                behindLiveRecoveryAttempted = true
                val recovered = runCatching {
                    val p = exoPlayer ?: return@runCatching false
                    p.seekToDefaultPosition()
                    p.prepare()
                    p.playWhenReady = true
                    true
                }.getOrDefault(false)
                if (recovered) {
                    scheduleWatchdog(playbackGeneration)
                    return
                }
            }

            val friendly = when {
                httpCode == 403 || httpCode == 451 ->
                    "Access denied (HTTP $httpCode) — stream may be geo-blocked or restricted."
                httpCode == 404 || httpCode == 410 ->
                    "Stream unavailable (HTTP $httpCode) — broadcast may be offline."
                httpCode == 401 ->
                    "Stream requires authentication (HTTP 401)."
                httpCode != null && httpCode in 500..599 ->
                    "Stream server error (HTTP $httpCode). Please try again."
                httpCode != null ->
                    "Stream server rejected request (HTTP $httpCode)."
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Connection timed out. Stream may be offline."
                error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Stream server rejected request (may be geo-blocked or offline)."
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                    "Unsupported or malformed stream format."
                else -> error.localizedMessage ?: "Unable to play this stream."
            }
            handleServerFailure(friendly, playbackGeneration)
        }

        override fun onTracksChanged(tracks: Tracks) {
            updateVideoTracks(tracks)
        }
    }

    @Synchronized
    fun getOrCreate(context: Context): ExoPlayer {
        exoPlayer?.let { return it }
        val appContext = context.applicationContext
        currentAppContext = appContext

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .build()

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)

        val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
            .setDataSourceFactory(dynamicHttpFactory)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(playerListener)
        exoPlayer = player
        applyGlobalQuality(currentQualityPref)
        return player
    }

    fun playChannel(
        context: Context,
        channel: Channel,
        qualityPref: VideoQualityPref,
        enableBackgroundService: Boolean
    ) {
        val appContext = context.applicationContext
        runOnMain {
            currentAppContext = appContext
            playbackGeneration += 1L
            val gen = playbackGeneration
            cancelWatchdog()

            activeChannel = channel
            currentQualityPref = qualityPref
            currentEnableBackgroundService = enableBackgroundService
            behindLiveRecoveryAttempted = false

            val decision = failoverController.startChannel(channel)
            applyDecision(appContext, channel, decision, qualityPref, enableBackgroundService, gen)
        }
    }

    fun retry(
        context: Context,
        channel: Channel,
        qualityPref: VideoQualityPref,
        enableBackgroundService: Boolean
    ) {
        val appContext = context.applicationContext
        runOnMain {
            currentAppContext = appContext
            playbackGeneration += 1L
            val gen = playbackGeneration
            cancelWatchdog()

            activeChannel = channel
            currentQualityPref = qualityPref
            currentEnableBackgroundService = enableBackgroundService
            behindLiveRecoveryAttempted = false

            val decision = failoverController.retryFromStart()
                ?: failoverController.startChannel(channel, preferredIndex = 0)
            applyDecision(appContext, channel, decision, qualityPref, enableBackgroundService, gen)
        }
    }

    fun selectServer(
        context: Context,
        serverIndex: Int,
        qualityPref: VideoQualityPref,
        enableBackgroundService: Boolean
    ) {
        val appContext = context.applicationContext
        runOnMain {
            val channel = activeChannel ?: return@runOnMain
            currentAppContext = appContext
            playbackGeneration += 1L
            val gen = playbackGeneration
            cancelWatchdog()

            currentQualityPref = qualityPref
            currentEnableBackgroundService = enableBackgroundService
            behindLiveRecoveryAttempted = false

            val decision = failoverController.selectManualServer(serverIndex)
                ?: failoverController.startChannel(channel, preferredIndex = serverIndex)
            applyDecision(appContext, channel, decision, qualityPref, enableBackgroundService, gen)
        }
    }

    fun togglePlayPause() {
        runOnMain {
            runCatching {
                val p = exoPlayer ?: return@runCatching
                if (p.isPlaying) {
                    cancelWatchdog()
                    p.pause()
                } else {
                    if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                        p.prepare()
                    }
                    p.play()
                    if (activeChannel != null) {
                        scheduleWatchdog(playbackGeneration)
                    }
                }
            }.onFailure { err ->
                cancelWatchdog()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = err.localizedMessage ?: "Unable to resume playback."
                )
            }
        }
    }

    fun pause() {
        runOnMain {
            cancelWatchdog()
            try {
                exoPlayer?.pause()
            } catch (_: Throwable) {
            }
        }
    }

    fun stop(context: Context) {
        runOnMain {
            playbackGeneration += 1L
            cancelWatchdog()
            activeChannel = null
            behindLiveRecoveryAttempted = false
            failoverController.clear()
            try {
                exoPlayer?.stop()
                exoPlayer?.clearMediaItems()
            } catch (_: Throwable) {
            }
            _playbackState.value = PlayerPlaybackState()
            releasePlaybackServiceController()
        }
    }

    fun applyGlobalQuality(pref: VideoQualityPref) {
        currentQualityPref = pref
        runOnMain {
            val p = exoPlayer ?: return@runOnMain
            try {
                p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .setMaxVideoSize(Int.MAX_VALUE, pref.maxHeight)
                    .setMaxVideoBitrate(pref.maxBitrate)
                    .build()
                _playbackState.value = _playbackState.value.copy(selectedQualityLabel = pref.label)
            } catch (_: Throwable) {
            }
        }
    }

    fun selectVideoTrack(option: VideoTrackOption) {
        runOnMain {
            val p = exoPlayer ?: return@runOnMain
            try {
                if (option.trackGroup == null || option.trackIndex < 0) {
                    applyGlobalQuality(currentQualityPref)
                } else {
                    p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                        .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                        .setMaxVideoBitrate(Int.MAX_VALUE)
                        .setOverrideForType(TrackSelectionOverride(option.trackGroup, option.trackIndex))
                        .build()
                    _playbackState.value = _playbackState.value.copy(selectedQualityLabel = option.label)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun handleServerFailure(reason: String, generation: Long) {
        if (generation != playbackGeneration) return
        val channel = activeChannel ?: return
        val appContext = currentAppContext ?: return

        playbackGeneration += 1L
        val nextGen = playbackGeneration
        cancelWatchdog()
        behindLiveRecoveryAttempted = false

        val decision = failoverController.onServerFailed(reason)
        applyDecision(
            appContext = appContext,
            channel = channel,
            decision = decision,
            qualityPref = currentQualityPref,
            enableBackgroundService = currentEnableBackgroundService,
            generation = nextGen
        )
    }

    private fun applyDecision(
        appContext: Context,
        channel: Channel,
        decision: FailoverDecision,
        qualityPref: VideoQualityPref,
        enableBackgroundService: Boolean,
        generation: Long
    ) {
        when (decision) {
            is FailoverDecision.TryServer -> {
                loadServer(
                    appContext = appContext,
                    channel = channel,
                    server = decision.server,
                    serverIndex = decision.serverIndex,
                    totalServers = decision.totalServers,
                    isFailover = decision.isFailover,
                    failoverMessage = decision.statusMessage,
                    qualityPref = qualityPref,
                    enableBackgroundService = enableBackgroundService,
                    generation = generation
                )
            }
            is FailoverDecision.AllFailed -> {
                cancelWatchdog()
                try {
                    exoPlayer?.stop()
                    exoPlayer?.clearMediaItems()
                } catch (_: Throwable) {
                }
                val current = failoverController.currentState()
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = decision.message,
                    activeServerIndex = current?.activeServerIndex ?: 0,
                    totalServers = decision.totalServers,
                    activeServerLabel = current?.servers?.getOrNull(current.activeServerIndex)?.label,
                    isFailingOver = false,
                    failoverMessage = null
                )
            }
        }
    }

    private fun loadServer(
        appContext: Context,
        channel: Channel,
        server: StreamServer,
        serverIndex: Int,
        totalServers: Int,
        isFailover: Boolean,
        failoverMessage: String?,
        qualityPref: VideoQualityPref,
        enableBackgroundService: Boolean,
        generation: Long
    ) {
        if (generation != playbackGeneration) return

        val sanitizedUrl = UrlHeaderSanitizer.sanitizeStreamUrl(server.url)
        if (sanitizedUrl == null) {
            handleServerFailure("Invalid or unsupported stream address.", generation)
            return
        }

        val safeUa = UrlHeaderSanitizer.sanitizeHeaderValue(server.userAgent) ?: DEFAULT_USER_AGENT
        val safeHeaders = buildMap {
            val safeRef = UrlHeaderSanitizer.sanitizeHeaderValue(server.referrer)
            if (safeRef != null) {
                put("Referer", safeRef)
                UrlHeaderSanitizer.deriveOriginFromReferrer(safeRef)?.let { put("Origin", it) }
            }
        }
        activeHttpConfig = HttpHeaderConfig(userAgent = safeUa, headers = safeHeaders)
        activeServerRef = server
        uaFallbackAttemptedForCurrentServer = false
        Log.i(TAG, "Loading [${channel.name}] server ${serverIndex + 1}/$totalServers (${server.label ?: "primary"}): $sanitizedUrl")

        val player = runCatching { getOrCreate(appContext) }.getOrElse { err ->
            cancelWatchdog()
            _playbackState.value = PlayerPlaybackState(
                isPlaying = false,
                isBuffering = false,
                errorMessage = err.localizedMessage ?: "Unable to initialize video player.",
                selectedQualityLabel = qualityPref.label,
                activeServerIndex = serverIndex,
                totalServers = totalServers,
                activeServerLabel = server.label
            )
            return
        }

        if (enableBackgroundService) {
            ensurePlaybackServiceBound(appContext)
        } else {
            releasePlaybackServiceController()
        }

        val safeLogo = UrlHeaderSanitizer.sanitizeLogoUrl(channel.logoUrl)
        val metadata = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setArtist(channel.group)
            .apply {
                safeLogo?.let {
                    try {
                        setArtworkUri(Uri.parse(it))
                    } catch (_: Throwable) {
                    }
                }
            }
            .build()

        val mediaItem = runCatching {
            MediaItem.Builder()
                .setUri(Uri.parse(sanitizedUrl))
                .setMediaMetadata(metadata)
                .build()
        }.getOrElse {
            handleServerFailure("Invalid stream URL format.", generation)
            return
        }

        _playbackState.value = PlayerPlaybackState(
            isPlaying = false,
            isBuffering = true,
            errorMessage = null,
            selectedQualityLabel = qualityPref.label,
            activeServerIndex = serverIndex,
            totalServers = totalServers,
            activeServerLabel = server.label,
            isFailingOver = isFailover,
            failoverMessage = failoverMessage
        )

        applyGlobalQuality(qualityPref)
        scheduleWatchdog(generation)

        val started = runCatching {
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true
            true
        }.getOrElse { err ->
            handleServerFailure(err.localizedMessage ?: "Unable to start this stream.", generation)
            false
        }
        if (!started) {
            cancelWatchdog()
        }
    }

    private fun scheduleWatchdog(generation: Long) {
        cancelWatchdog()
        watchdogJob = scope.launch {
            delay(FailoverController.DEFAULT_UNRESPONSIVE_TIMEOUT_MS)
            if (generation != playbackGeneration) return@launch
            val p = exoPlayer
            if (p != null && p.playbackState == Player.STATE_READY && p.isPlaying) {
                return@launch
            }
            handleServerFailure("Server did not respond in time.", generation)
        }
    }

    private fun cancelWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = null
    }

    private fun ensurePlaybackServiceBound(appContext: Context) {
        if (controllerFuture != null) return
        try {
            val token = SessionToken(
                appContext,
                ComponentName(appContext, PlaybackService::class.java)
            )
            controllerFuture = MediaController.Builder(appContext, token).buildAsync()
        } catch (_: Throwable) {
        }
    }

    private fun releasePlaybackServiceController() {
        val future = controllerFuture ?: return
        controllerFuture = null
        try {
            MediaController.releaseFuture(future)
        } catch (_: Throwable) {
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun updateVideoTracks(tracks: Tracks) {
        val hasExplicitOverride = runCatching {
            exoPlayer?.trackSelectionParameters?.overrides?.values?.any {
                it.type == C.TRACK_TYPE_VIDEO
            } == true
        }.getOrDefault(false)

        val options = mutableListOf<VideoTrackOption>()
        options.add(
            VideoTrackOption(
                label = "Auto (${currentQualityPref.label})",
                height = Int.MAX_VALUE,
                bitrate = Int.MAX_VALUE,
                trackGroup = null,
                trackIndex = -1,
                isSelected = !hasExplicitOverride
            )
        )

        val seenLabels = HashSet<String>()
        for (group in tracks.groups) {
            if (group.type != C.TRACK_TYPE_VIDEO) continue
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val h = format.height
                val br = format.bitrate
                val label = when {
                    h > 0 && br > 0 -> "${h}p (${br / 1000} kbps)"
                    h > 0 -> "${h}p"
                    br > 0 -> "${br / 1000} kbps"
                    else -> "Track ${i + 1}"
                }
                if (seenLabels.add(label)) {
                    options.add(
                        VideoTrackOption(
                            label = label,
                            height = h,
                            bitrate = br,
                            trackGroup = group.mediaTrackGroup,
                            trackIndex = i,
                            isSelected = hasExplicitOverride && group.isTrackSelected(i)
                        )
                    )
                }
            }
        }

        val sorted = listOf(options.first()) + options.drop(1)
            .sortedWith(compareByDescending<VideoTrackOption> { it.height }.thenByDescending { it.bitrate })

        val activeLabel = sorted.firstOrNull { it.isSelected }?.label ?: currentQualityPref.label
        _playbackState.value = _playbackState.value.copy(
            videoTracks = sorted,
            selectedQualityLabel = activeLabel
        )
    }

    @Synchronized
    fun release() {
        playbackGeneration += 1L
        cancelWatchdog()
        activeChannel = null
        failoverController.clear()
        releasePlaybackServiceController()
        try {
            exoPlayer?.removeListener(playerListener)
            exoPlayer?.release()
        } catch (_: Throwable) {
        }
        exoPlayer = null
        _playbackState.value = PlayerPlaybackState()
    }

    private fun extractHttpStatusCode(error: PlaybackException): Int? {
        var cause: Throwable? = error.cause
        while (cause != null) {
            if (cause is HttpDataSource.InvalidResponseCodeException) {
                return cause.responseCode
            }
            cause = cause.cause
        }
        return null
    }

    private const val TAG = "OpenStreamPlayer"
    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 12; AFTMM) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
    private const val FALLBACK_USER_AGENT = "VLC/3.0.20 LibVLC/3.0.20"
}
