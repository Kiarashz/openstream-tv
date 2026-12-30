package com.openstream.tv.ui

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.openstream.tv.model.AspectRatioMode
import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer
import com.openstream.tv.player.PlayerHolder
import com.openstream.tv.player.VideoTrackOption
import com.openstream.tv.ui.theme.AppColors
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    channel: Channel,
    channels: List<Channel>,
    isFavorite: Boolean,
    backgroundAudioEnabled: Boolean,
    isTv: Boolean,
    onSelectChannel: (Channel) -> Unit,
    onSelectServer: (Int) -> Unit,
    onNextChannel: () -> Unit,
    onPrevChannel: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val playbackState by PlayerHolder.playbackState.collectAsState()

    var showControls by remember { mutableStateOf(true) }
    var showChannelDrawer by remember { mutableStateOf(false) }
    var showQualityDialog by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var aspectMode by remember { mutableStateOf(AspectRatioMode.FIT) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Mobile gesture HUD state
    var gestureHudLabel by remember { mutableStateOf<String?>(null) }
    var gestureHudProgress by remember { mutableFloatStateOf(0f) }
    var gestureHudIsBrightness by remember { mutableStateOf(true) }
    var lastGestureMs by remember { mutableLongStateOf(0L) }

    val rootFocusRequester = remember { FocusRequester() }
    val playPauseFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }

    // Request focus when entering player or changing channel so TV remote keys work immediately
    LaunchedEffect(channel.id, showControls, showChannelDrawer, showQualityDialog, showServerDialog, playbackState.errorMessage) {
        if (!showChannelDrawer && !showQualityDialog && !showServerDialog) {
            when {
                playbackState.errorMessage != null && isTv -> {
                    try {
                        retryFocusRequester.requestFocus()
                    } catch (_: Throwable) {
                    }
                }
                showControls && isTv -> {
                    try {
                        playPauseFocusRequester.requestFocus()
                    } catch (_: Throwable) {
                    }
                }
                else -> {
                    try {
                        rootFocusRequester.requestFocus()
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    // Auto-hide controls after 4.5s of inactivity while playing
    LaunchedEffect(showControls, lastInteractionMs, playbackState.errorMessage, showChannelDrawer, showQualityDialog, showServerDialog) {
        if (showControls && playbackState.errorMessage == null && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
            delay(4500)
            showControls = false
        }
    }

    // Auto-hide gesture HUD
    LaunchedEffect(lastGestureMs) {
        if (gestureHudLabel != null) {
            delay(1000)
            gestureHudLabel = null
        }
    }

    fun bumpControls(keepOpen: Boolean = true) {
        lastInteractionMs = System.currentTimeMillis()
        if (keepOpen) showControls = true
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    val activity = context as? Activity

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Back, Key.Escape -> {
                        when {
                            showServerDialog -> {
                                showServerDialog = false
                                true
                            }
                            showQualityDialog -> {
                                showQualityDialog = false
                                true
                            }
                            showChannelDrawer -> {
                                showChannelDrawer = false
                                true
                            }
                            showControls && playbackState.errorMessage == null -> {
                                showControls = false
                                true
                            }
                            else -> {
                                onClose()
                                true
                            }
                        }
                    }
                    Key.ChannelUp, Key.PageUp -> {
                        onNextChannel()
                        bumpControls(true)
                        true
                    }
                    Key.ChannelDown, Key.PageDown -> {
                        onPrevChannel()
                        bumpControls(true)
                        true
                    }
                    Key.MediaPlayPause -> {
                        PlayerHolder.togglePlayPause()
                        bumpControls(true)
                        true
                    }
                    Key.MediaNext -> {
                        onNextChannel()
                        bumpControls(true)
                        true
                    }
                    Key.MediaPrevious -> {
                        onPrevChannel()
                        bumpControls(true)
                        true
                    }
                    Key.Menu -> {
                        showChannelDrawer = !showChannelDrawer
                        if (showChannelDrawer) showControls = false
                        true
                    }
                    Key.DirectionUp -> {
                        if (!showControls && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
                            onNextChannel()
                            bumpControls(true)
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }
                    Key.DirectionDown -> {
                        if (!showControls && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
                            onPrevChannel()
                            bumpControls(true)
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }
                    Key.DirectionLeft -> {
                        if (!showControls && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
                            showChannelDrawer = true
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionRight -> {
                        if (!showControls && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
                            bumpControls(true)
                            true
                        } else {
                            lastInteractionMs = System.currentTimeMillis()
                            false
                        }
                    }
                    else -> {
                        lastInteractionMs = System.currentTimeMillis()
                        false
                    }
                }
            }
    ) {
        // Video Surface (Media3 PlayerView)
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    player = PlayerHolder.getOrCreate(ctx)
                }
            },
            update = { view ->
                val currentPlayer = PlayerHolder.getOrCreate(context)
                if (view.player !== currentPlayer) {
                    view.player = currentPlayer
                }
                view.resizeMode = when (aspectMode) {
                    AspectRatioMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectRatioMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectRatioMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
            },
            onRelease = { view ->
                view.player = null
            },
            modifier = Modifier.fillMaxSize()
        )

        // Touch Gesture Layer (Phone / Tablet: Tap for overlay, Double-tap play/pause, Vertical swipe for brightness/volume)
        if (!isTv && !showChannelDrawer && !showQualityDialog && !showServerDialog) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                if (showControls) {
                                    showControls = false
                                } else {
                                    bumpControls(true)
                                }
                            },
                            onDoubleTap = {
                                PlayerHolder.togglePlayPause()
                                bumpControls(true)
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        var isLeftSide = true
                        var accumulated = 0f
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isLeftSide = offset.x < size.width / 2f
                                accumulated = 0f
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                accumulated -= dragAmount
                                val sensitivity = size.height * 0.65f
                                if (sensitivity <= 0f) return@detectVerticalDragGestures

                                if (isLeftSide) {
                                    // Brightness control
                                    val win = activity?.window ?: return@detectVerticalDragGestures
                                    try {
                                        val lp = win.attributes
                                        val current = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                        val next = (current - dragAmount / sensitivity).coerceIn(0.05f, 1.0f)
                                        lp.screenBrightness = next
                                        win.attributes = lp
                                        gestureHudIsBrightness = true
                                        gestureHudProgress = next
                                        gestureHudLabel = "Brightness ${(next * 100).toInt()}%"
                                        lastGestureMs = System.currentTimeMillis()
                                    } catch (_: Throwable) {
                                    }
                                } else {
                                    // Volume control
                                    val am = audioManager ?: return@detectVerticalDragGestures
                                    try {
                                        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val stepPx = sensitivity / maxVol
                                        if (kotlin.math.abs(accumulated) >= stepPx) {
                                            val delta = (accumulated / stepPx).toInt()
                                            accumulated -= delta * stepPx
                                            val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                                            val target = (curVol + delta).coerceIn(0, maxVol)
                                            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
                                            val pct = target.toFloat() / maxVol.toFloat()
                                            gestureHudIsBrightness = false
                                            gestureHudProgress = pct
                                            gestureHudLabel = "Volume ${(pct * 100).toInt()}%"
                                            lastGestureMs = System.currentTimeMillis()
                                        }
                                    } catch (_: Throwable) {
                                    }
                                }
                            }
                        )
                    }
            )
        }

        // Buffering Indicator
        if (playbackState.isBuffering && playbackState.errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AppColors.Accent)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = playbackState.failoverMessage ?: "Connecting to ${channel.name}...",
                        color = if (playbackState.isFailingOver) AppColors.Accent else AppColors.TextPrimary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (playbackState.totalServers > 1 && !playbackState.isFailingOver) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Server ${playbackState.activeServerIndex + 1} of ${playbackState.totalServers}",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Error Card
        playbackState.errorMessage?.let { err ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(AppColors.Surface.copy(alpha = 0.95f))
                    .border(1.dp, AppColors.Error.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(24.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = channel.name,
                        color = AppColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = err,
                        color = AppColors.Error,
                        fontSize = 14.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvFocusableSurface(
                            onClick = onRetry,
                            modifier = Modifier.focusRequester(retryFocusRequester),
                            shape = RoundedCornerShape(10.dp),
                            containerColor = AppColors.Accent,
                            focusedContainerColor = Color(0xFF67E8F9)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Refresh, null, tint = Color(0xFF042F38), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Retry", color = Color(0xFF042F38), fontWeight = FontWeight.Bold)
                            }
                        }
                        if (playbackState.totalServers > 1 || channel.hasBackupServers) {
                            TvFocusableSurface(
                                onClick = { showServerDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                containerColor = AppColors.Card,
                                borderColor = AppColors.Accent.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Dns, null, tint = AppColors.Accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Switch Server", color = AppColors.TextPrimary, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                        TvFocusableSurface(
                            onClick = onNextChannel,
                            shape = RoundedCornerShape(10.dp),
                            containerColor = AppColors.Card,
                            borderColor = AppColors.Divider
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.SkipNext, null, tint = AppColors.TextPrimary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Next Channel", color = AppColors.TextPrimary, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        // Brightness / Volume Gesture HUD
        AnimatedVisibility(
            visible = gestureHudLabel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Column(
                modifier = Modifier
                    .width(180.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.78f))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (gestureHudIsBrightness) Icons.Rounded.Brightness6 else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = null,
                    tint = AppColors.Accent,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = gestureHudLabel.orEmpty(),
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
                LinearProgressIndicator(
                    progress = { gestureHudProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = AppColors.Accent,
                    trackColor = AppColors.Divider
                )
            }
        }

        // Player Controls Overlay
        AnimatedVisibility(
            visible = showControls && !showChannelDrawer,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                            )
                        )
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        label = "Back",
                        onClick = onClose
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.LiveBadge)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = channel.name,
                                color = AppColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val subtitle = if (playbackState.totalServers > 1) {
                            "${channel.group} • Server ${playbackState.activeServerIndex + 1}/${playbackState.totalServers} • ${playbackState.selectedQualityLabel}"
                        } else {
                            "${channel.group} • ${playbackState.selectedQualityLabel}"
                        }
                        Text(
                            text = subtitle,
                            color = AppColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (backgroundAudioEnabled) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(AppColors.Accent.copy(alpha = 0.18f))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = AppColors.Accent,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "BG Audio",
                                color = AppColors.Accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                    }
                    PlayerIconButton(
                        icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = "Favorite",
                        tint = if (isFavorite) AppColors.Favorite else AppColors.TextPrimary,
                        onClick = {
                            onToggleFavorite()
                            bumpControls(true)
                        }
                    )
                }

                // Bottom Control Bar
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))
                            )
                        )
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PlayerIconButton(
                            icon = Icons.Rounded.SkipPrevious,
                            label = "Previous",
                            onClick = {
                                onPrevChannel()
                                bumpControls(true)
                            }
                        )
                        PlayerIconButton(
                            icon = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            label = if (playbackState.isPlaying) "Pause" else "Play",
                            highlighted = true,
                            modifier = Modifier.focusRequester(playPauseFocusRequester),
                            onClick = {
                                PlayerHolder.togglePlayPause()
                                bumpControls(true)
                            }
                        )
                        PlayerIconButton(
                            icon = Icons.Rounded.SkipNext,
                            label = "Next",
                            onClick = {
                                onNextChannel()
                                bumpControls(true)
                            }
                        )

                        Spacer(Modifier.weight(1f))

                        if (playbackState.totalServers > 1) {
                            PlayerPillButton(
                                icon = Icons.Rounded.Dns,
                                text = "Server ${playbackState.activeServerIndex + 1}/${playbackState.totalServers}",
                                onClick = {
                                    showServerDialog = true
                                }
                            )
                        }
                        PlayerPillButton(
                            icon = Icons.AutoMirrored.Rounded.List,
                            text = "Channels",
                            onClick = {
                                showControls = false
                                showChannelDrawer = true
                            }
                        )
                        PlayerPillButton(
                            icon = Icons.Rounded.HighQuality,
                            text = playbackState.selectedQualityLabel.substringBefore(" "),
                            onClick = {
                                showQualityDialog = true
                            }
                        )
                        PlayerPillButton(
                            icon = Icons.Rounded.AspectRatio,
                            text = aspectMode.label,
                            onClick = {
                                val entries = AspectRatioMode.entries
                                aspectMode = entries[(entries.indexOf(aspectMode) + 1) % entries.size]
                                bumpControls(true)
                            }
                        )
                    }
                    if (isTv) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tip: Press Up/Down to switch channels • Left or Menu for channel list",
                            color = AppColors.TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Quick Channel Switcher Drawer
        AnimatedVisibility(
            visible = showChannelDrawer,
            enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart)
        ) {
            QuickChannelDrawer(
                channels = channels,
                activeChannelId = channel.id,
                onSelect = { ch ->
                    onSelectChannel(ch)
                    showChannelDrawer = false
                },
                onDismiss = { showChannelDrawer = false }
            )
        }
    }

    if (showServerDialog && channel.hasBackupServers) {
        ServerSelectionDialog(
            channelName = channel.name,
            servers = channel.servers,
            activeServerIndex = playbackState.activeServerIndex,
            onSelect = { idx ->
                onSelectServer(idx)
                showServerDialog = false
                bumpControls(true)
            },
            onDismiss = { showServerDialog = false }
        )
    }

    if (showQualityDialog) {
        VideoQualityDialog(
            tracks = playbackState.videoTracks,
            onSelect = { option ->
                PlayerHolder.selectVideoTrack(option)
                showQualityDialog = false
                bumpControls(true)
            },
            onDismiss = { showQualityDialog = false }
        )
    }
}

@Composable
private fun PlayerIconButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    tint: Color = AppColors.TextPrimary,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    TvFocusableSurface(
        onClick = onClick,
        modifier = modifier,
        shape = CircleShape,
        containerColor = if (highlighted) AppColors.Accent else Color.Black.copy(alpha = 0.55f),
        focusedContainerColor = if (highlighted) Color(0xFF67E8F9) else AppColors.CardFocused,
        borderColor = if (highlighted) AppColors.Accent else Color.White.copy(alpha = 0.25f),
        focusedScale = 1.1f
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (highlighted) Color(0xFF042F38) else tint,
            modifier = Modifier
                .padding(11.dp)
                .size(22.dp)
        )
    }
}

@Composable
private fun PlayerPillButton(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit
) {
    TvFocusableSurface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        containerColor = Color.Black.copy(alpha = 0.55f),
        focusedContainerColor = AppColors.CardFocused,
        borderColor = Color.White.copy(alpha = 0.22f),
        focusedScale = 1.06f
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = text, tint = AppColors.Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = text,
                color = AppColors.TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun QuickChannelDrawer(
    channels: List<Channel>,
    activeChannelId: String,
    onSelect: (Channel) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(300.dp)
            .fillMaxHeight()
            .background(AppColors.Surface.copy(alpha = 0.94f))
            .border(1.dp, AppColors.Divider)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Channels (${channels.size})",
                color = AppColors.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold
            )
            TvFocusableSurface(
                onClick = onDismiss,
                shape = CircleShape,
                containerColor = AppColors.Card
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Close",
                    tint = AppColors.TextSecondary,
                    modifier = Modifier
                        .padding(6.dp)
                        .size(18.dp)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(channels, key = { it.id }) { ch ->
                val isActive = ch.id == activeChannelId
                TvFocusableSurface(
                    onClick = { onSelect(ch) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    containerColor = if (isActive) AppColors.Accent.copy(alpha = 0.2f) else AppColors.Card,
                    borderColor = if (isActive) AppColors.Accent else Color.Transparent,
                    focusedScale = 1.02f
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(AppColors.LiveBadge)
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.name,
                                color = if (isActive) AppColors.Accent else AppColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = ch.group,
                                color = AppColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoQualityDialog(
    tracks: List<VideoTrackOption>,
    onSelect: (VideoTrackOption) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = {
            Text(
                text = "Video Quality",
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (tracks.isEmpty()) {
                Text(
                    text = "Only a single stream quality is available for this channel.",
                    color = AppColors.TextSecondary,
                    fontSize = 14.sp
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tracks.forEach { option ->
                        TvFocusableSurface(
                            onClick = { onSelect(option) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            containerColor = if (option.isSelected) AppColors.Accent.copy(alpha = 0.18f) else AppColors.Card,
                            borderColor = if (option.isSelected) AppColors.Accent else AppColors.Divider,
                            focusedScale = 1.02f
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = option.label,
                                    color = if (option.isSelected) AppColors.Accent else AppColors.TextPrimary,
                                    fontWeight = if (option.isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 14.sp
                                )
                                if (option.isSelected) {
                                    Text(
                                        text = "SELECTED",
                                        color = AppColors.Accent,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AppColors.Accent)
            }
        }
    )
}

@Composable
private fun ServerSelectionDialog(
    channelName: String,
    servers: List<StreamServer>,
    activeServerIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = {
            Column {
                Text(
                    text = "Select Server",
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = channelName,
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(servers.size, key = { it }) { idx ->
                    val server = servers[idx]
                    val isActive = idx == activeServerIndex
                    TvFocusableSurface(
                        onClick = { onSelect(idx) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        containerColor = if (isActive) AppColors.Accent.copy(alpha = 0.18f) else AppColors.Card,
                        borderColor = if (isActive) AppColors.Accent else AppColors.Divider,
                        focusedScale = 1.02f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                val title = buildString {
                                    append("Server ${idx + 1}")
                                    if (!server.label.isNullOrBlank()) {
                                        append(" • ${server.label}")
                                    }
                                }
                                Text(
                                    text = title,
                                    color = if (isActive) AppColors.Accent else AppColors.TextPrimary,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (server.playlistName.isNotBlank()) {
                                    Text(
                                        text = server.playlistName,
                                        color = AppColors.TextSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (isActive) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "ACTIVE",
                                    color = AppColors.Accent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = AppColors.Accent)
            }
        }
    )
}
