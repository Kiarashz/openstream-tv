package com.openstream.tv.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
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
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.openstream.tv.model.Channel
import com.openstream.tv.model.VideoQualityPref
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

data class PlayerPlaybackState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val errorMessage: String? = null,
    val videoTracks: List<VideoTrackOption> = emptyList(),
    val selectedQualityLabel: String = "Auto"
)

/**
 * Shared singleton ExoPlayer holder bridged with [PlaybackService] so live audio
 * can keep playing seamlessly in the background when screen is locked.
 */
@OptIn(UnstableApi::class)
object PlayerHolder {

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    private var currentQualityPref: VideoQualityPref = VideoQualityPref.AUTO
    private var activeHeaders: Map<String, String> = emptyMap()
    private var activeUserAgent: String = DEFAULT_USER_AGENT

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
            val builder = request.newBuilder()
                .header("User-Agent", activeUserAgent)
            for ((k, v) in activeHeaders) {
                builder.header(k, v)
            }
            okHttpClient.newCall(builder.build())
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val p = exoPlayer ?: return
            _playbackState.value = _playbackState.value.copy(
                isPlaying = p.isPlaying,
                isBuffering = state == Player.STATE_BUFFERING,
                errorMessage = if (state == Player.STATE_READY) null else _playbackState.value.errorMessage
            )
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
        }

        override fun onPlayerError(error: PlaybackException) {
            val friendly = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                    "Connection timed out. Stream may be offline."
                PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                    "Stream server rejected request (may be geo-blocked or offline)."
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                    "Unsupported or malformed stream format."
                else -> error.localizedMessage ?: "Unable to play this stream."
            }
            _playbackState.value = _playbackState.value.copy(
                isPlaying = false,
                isBuffering = false,
                errorMessage = friendly
            )
        }

        override fun onTracksChanged(tracks: Tracks) {
            updateVideoTracks(tracks)
        }
    }

    @Synchronized
    fun getOrCreate(context: Context): ExoPlayer {
        exoPlayer?.let { return it }
        val appContext = context.applicationContext

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .build()

        val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
            .setDataSourceFactory(dynamicHttpFactory)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(appContext)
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

    fun playChannel(context: Context, channel: Channel, qualityPref: VideoQualityPref, enableBackgroundService: Boolean) {
        currentQualityPref = qualityPref
        activeUserAgent = channel.userAgent ?: DEFAULT_USER_AGENT
        activeHeaders = buildMap {
            channel.referrer?.let { put("Referer", it) }
        }

        val player = getOrCreate(context)
        if (enableBackgroundService) {
            startPlaybackService(context)
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setArtist(channel.group)
            .apply {
                channel.logoUrl?.let { runCatching { setArtworkUri(Uri.parse(it)) } }
            }
            .build()

        val mediaItem = MediaItem.Builder()
            .setUri(channel.streamUrl)
            .setMediaMetadata(metadata)
            .build()

        _playbackState.value = PlayerPlaybackState(
            isPlaying = false,
            isBuffering = true,
            errorMessage = null,
            selectedQualityLabel = qualityPref.label
        )

        applyGlobalQuality(qualityPref)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.playWhenReady = true
    }

    fun retry(context: Context, channel: Channel, qualityPref: VideoQualityPref, enableBackgroundService: Boolean) {
        playChannel(context, channel, qualityPref, enableBackgroundService)
    }

    fun togglePlayPause() {
        val p = exoPlayer ?: return
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                p.prepare()
            }
            p.play()
        }
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun stop(context: Context) {
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        _playbackState.value = PlayerPlaybackState()
        runCatching {
            context.applicationContext.stopService(Intent(context.applicationContext, PlaybackService::class.java))
        }
    }

    fun applyGlobalQuality(pref: VideoQualityPref) {
        currentQualityPref = pref
        val p = exoPlayer ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .setMaxVideoSize(Int.MAX_VALUE, pref.maxHeight)
            .setMaxVideoBitrate(pref.maxBitrate)
            .build()
        _playbackState.value = _playbackState.value.copy(selectedQualityLabel = pref.label)
    }

    fun selectVideoTrack(option: VideoTrackOption) {
        val p = exoPlayer ?: return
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
    }

    private fun updateVideoTracks(tracks: Tracks) {
        val hasExplicitOverride = exoPlayer?.trackSelectionParameters?.overrides?.values?.any {
            it.type == C.TRACK_TYPE_VIDEO
        } == true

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

    private fun startPlaybackService(context: Context) {
        val intent = Intent(context.applicationContext, PlaybackService::class.java)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.applicationContext.startForegroundService(intent)
            } else {
                context.applicationContext.startService(intent)
            }
        }
    }

    @Synchronized
    fun release() {
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
        _playbackState.value = PlayerPlaybackState()
    }

    private const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 12; AFTMM) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
}
