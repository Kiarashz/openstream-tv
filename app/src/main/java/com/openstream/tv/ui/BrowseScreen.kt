package com.openstream.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.openstream.tv.model.Channel
import com.openstream.tv.model.PlaylistSource
import com.openstream.tv.model.VideoQualityPref
import com.openstream.tv.ui.theme.AppColors
import kotlinx.coroutines.delay

@Composable
fun BrowseScreen(
    state: MainUiState,
    isTv: Boolean,
    onSelectTab: (NavTab) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onRefreshPlaylists: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onAddCustomPlaylist: (String, String) -> Unit,
    onDeleteCustomPlaylist: (String) -> Unit,
    onSetVideoQuality: (VideoQualityPref) -> Unit,
    onSetBackgroundAudio: (Boolean) -> Unit,
    onSetAutoPlayLast: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    onReopenPlayer: () -> Unit,
    onStopPlayback: () -> Unit,
    onDismissStatus: () -> Unit
) {
    var showAddPlaylistDialog by remember { mutableStateOf(false) }

    // Auto-dismiss transient toast banner
    LaunchedEffect(state.statusMessage) {
        if (state.statusMessage != null) {
            delay(3500)
            onDismissStatus()
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
    ) {
        val useRail = isTv || maxWidth >= 640.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                SideNavRail(
                    activeTab = state.activeTab,
                    channelCount = state.allChannels.size,
                    favoriteCount = state.favoriteUrls.size,
                    isRefreshing = state.isRefreshing,
                    onSelectTab = onSelectTab,
                    onRefresh = onRefreshPlaylists
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    if (state.activeChannel != null && !state.isPlayerOpen) {
                        NowPlayingMiniBar(
                            channel = state.activeChannel,
                            onReopen = onReopenPlayer,
                            onStop = onStopPlayback
                        )
                    }
                    MainTabContent(
                        state = state,
                        isTv = isTv,
                        onSelectCategory = onSelectCategory,
                        onSearchQueryChange = onSearchQueryChange,
                        onPlayChannel = onPlayChannel,
                        onToggleFavorite = onToggleFavorite,
                        onRefreshPlaylists = onRefreshPlaylists,
                        onTogglePlaylist = onTogglePlaylist,
                        onShowAddPlaylist = { showAddPlaylistDialog = true },
                        onDeleteCustomPlaylist = onDeleteCustomPlaylist,
                        onSetVideoQuality = onSetVideoQuality,
                        onSetBackgroundAudio = onSetBackgroundAudio,
                        onSetAutoPlayLast = onSetAutoPlayLast,
                        onClearCache = onClearCache,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                MobileTopHeader(
                    activeTab = state.activeTab,
                    channelCount = state.allChannels.size,
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefreshPlaylists
                )
                if (state.activeChannel != null && !state.isPlayerOpen) {
                    NowPlayingMiniBar(
                        channel = state.activeChannel,
                        onReopen = onReopenPlayer,
                        onStop = onStopPlayback
                    )
                }
                MainTabContent(
                    state = state,
                    isTv = false,
                    onSelectCategory = onSelectCategory,
                    onSearchQueryChange = onSearchQueryChange,
                    onPlayChannel = onPlayChannel,
                    onToggleFavorite = onToggleFavorite,
                    onRefreshPlaylists = onRefreshPlaylists,
                    onTogglePlaylist = onTogglePlaylist,
                    onShowAddPlaylist = { showAddPlaylistDialog = true },
                    onDeleteCustomPlaylist = onDeleteCustomPlaylist,
                    onSetVideoQuality = onSetVideoQuality,
                    onSetBackgroundAudio = onSetBackgroundAudio,
                    onSetAutoPlayLast = onSetAutoPlayLast,
                    onClearCache = onClearCache,
                    modifier = Modifier.weight(1f)
                )
                MobileBottomNav(
                    activeTab = state.activeTab,
                    onSelectTab = onSelectTab
                )
            }
        }

        // Status toast banner
        state.statusMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (useRail) 24.dp else 76.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(AppColors.CardFocused)
                    .border(1.dp, AppColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(24.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = msg,
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }

    if (showAddPlaylistDialog) {
        AddPlaylistDialog(
            onDismiss = { showAddPlaylistDialog = false },
            onAdd = { name, url ->
                onAddCustomPlaylist(name, url)
                showAddPlaylistDialog = false
            }
        )
    }
}

@Composable
private fun SideNavRail(
    activeTab: NavTab,
    channelCount: Int,
    favoriteCount: Int,
    isRefreshing: Boolean,
    onSelectTab: (NavTab) -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(210.dp)
            .fillMaxHeight()
            .background(AppColors.Surface)
            .padding(horizontal = 12.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Brand Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        Brush.linearGradient(listOf(AppColors.Accent, Color(0xFF0284C7)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LiveTv,
                    contentDescription = null,
                    tint = Color(0xFF042F38),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "OpenStream TV",
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = "$channelCount live channels",
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        NavTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val badge = when (tab) {
                NavTab.FAVORITES -> favoriteCount.takeIf { it > 0 }?.toString()
                else -> null
            }
            TvFocusableSurface(
                onClick = { onSelectTab(tab) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                containerColor = if (selected) AppColors.Accent.copy(alpha = 0.16f) else Color.Transparent,
                focusedContainerColor = if (selected) AppColors.Accent.copy(alpha = 0.28f) else AppColors.CardFocused,
                borderColor = if (selected) AppColors.Accent.copy(alpha = 0.45f) else Color.Transparent,
                focusedScale = 1.02f
            ) { _ ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = tab.icon(),
                        contentDescription = tab.label,
                        tint = if (selected) AppColors.Accent else AppColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = tab.label,
                        color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (badge != null) {
                        Text(
                            text = badge,
                            color = AppColors.Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f))

        TvFocusableSurface(
            onClick = onRefresh,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            containerColor = AppColors.Card,
            focusedScale = 1.02f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = AppColors.Accent,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh",
                        tint = AppColors.Accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (isRefreshing) "Refreshing..." else "Refresh Feeds",
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun MobileTopHeader(
    activeTab: NavTab,
    channelCount: Int,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.Surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.LiveTv,
            contentDescription = null,
            tint = AppColors.Accent,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "OpenStream TV",
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
            Text(
                text = "${activeTab.label} • $channelCount channels",
                color = AppColors.TextSecondary,
                fontSize = 12.sp
            )
        }
        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    color = AppColors.Accent,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    tint = AppColors.Accent
                )
            }
        }
    }
}

@Composable
private fun MobileBottomNav(
    activeTab: NavTab,
    onSelectTab: (NavTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.Surface)
            .border(width = 1.dp, color = AppColors.Divider)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        NavTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = tab.icon(),
                    contentDescription = tab.label,
                    tint = if (selected) AppColors.Accent else AppColors.TextSecondary,
                    modifier = Modifier.size(21.dp)
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    color = if (selected) AppColors.Accent else AppColors.TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun NowPlayingMiniBar(
    channel: Channel,
    onReopen: () -> Unit,
    onStop: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(AppColors.AccentDark.copy(alpha = 0.25f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TvFocusableSurface(
            onClick = onReopen,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(8.dp),
            containerColor = Color.Transparent,
            focusedScale = 1.01f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(AppColors.LiveBadge)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Now Playing: ${channel.name}",
                    color = AppColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Open Player",
                    tint = AppColors.Accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        TvFocusableSurface(
            onClick = onStop,
            shape = RoundedCornerShape(8.dp),
            containerColor = AppColors.Card,
            focusedScale = 1.05f
        ) {
            Icon(
                imageVector = Icons.Rounded.Stop,
                contentDescription = "Stop Playback",
                tint = AppColors.Error,
                modifier = Modifier
                    .padding(6.dp)
                    .size(18.dp)
            )
        }
    }
}

@Composable
private fun MainTabContent(
    state: MainUiState,
    isTv: Boolean,
    onSelectCategory: (String) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onRefreshPlaylists: () -> Unit,
    onTogglePlaylist: (String) -> Unit,
    onShowAddPlaylist: () -> Unit,
    onDeleteCustomPlaylist: (String) -> Unit,
    onSetVideoQuality: (VideoQualityPref) -> Unit,
    onSetBackgroundAudio: (Boolean) -> Unit,
    onSetAutoPlayLast: (Boolean) -> Unit,
    onClearCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state.activeTab) {
            NavTab.CHANNELS -> ChannelsTabContent(
                state = state,
                isTv = isTv,
                onSelectCategory = onSelectCategory,
                onPlayChannel = onPlayChannel,
                onToggleFavorite = onToggleFavorite
            )
            NavTab.FAVORITES -> ChannelGridSection(
                title = "Favorite Channels",
                emptyMessage = "No favorite channels yet.\nTap the star icon on any channel or in the player to add it here.",
                channels = state.displayedChannels,
                favoriteUrls = state.favoriteUrls,
                isTv = isTv,
                onPlayChannel = onPlayChannel,
                onToggleFavorite = onToggleFavorite
            )
            NavTab.RECENT -> ChannelGridSection(
                title = "Recently Watched",
                emptyMessage = "Channels you watch will appear here for quick access.",
                channels = state.displayedChannels,
                favoriteUrls = state.favoriteUrls,
                isTv = isTv,
                onPlayChannel = onPlayChannel,
                onToggleFavorite = onToggleFavorite
            )
            NavTab.SEARCH -> SearchTabContent(
                state = state,
                isTv = isTv,
                onQueryChange = onSearchQueryChange,
                onPlayChannel = onPlayChannel,
                onToggleFavorite = onToggleFavorite
            )
            NavTab.PLAYLISTS -> PlaylistsTabContent(
                playlists = state.playlists,
                isRefreshing = state.isRefreshing,
                onTogglePlaylist = onTogglePlaylist,
                onAddClick = onShowAddPlaylist,
                onDeleteCustom = onDeleteCustomPlaylist,
                onRefreshAll = onRefreshPlaylists
            )
            NavTab.SETTINGS -> SettingsTabContent(
                state = state,
                onSetVideoQuality = onSetVideoQuality,
                onSetBackgroundAudio = onSetBackgroundAudio,
                onSetAutoPlayLast = onSetAutoPlayLast,
                onClearCache = onClearCache
            )
        }
    }
}

@Composable
private fun ChannelsTabContent(
    state: MainUiState,
    isTv: Boolean,
    onSelectCategory: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Category Filter Chips Row
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(state.categories, key = { it }) { cat ->
                val selected = cat == state.selectedCategory
                TvFocusableSurface(
                    onClick = { onSelectCategory(cat) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = if (selected) AppColors.Accent else AppColors.Card,
                    focusedContainerColor = if (selected) AppColors.Accent else AppColors.CardFocused,
                    borderColor = if (selected) AppColors.Accent else AppColors.Divider,
                    focusedScale = 1.05f
                ) {
                    Text(
                        text = cat,
                        color = if (selected) Color(0xFF042F38) else AppColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        if (state.isLoading && state.allChannels.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AppColors.Accent)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Loading live TV playlists...",
                        color = AppColors.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            ChannelGridSection(
                title = null,
                emptyMessage = "No channels found.\nCheck your internet connection or enable playlists in the Playlists tab.",
                channels = state.displayedChannels,
                favoriteUrls = state.favoriteUrls,
                isTv = isTv,
                onPlayChannel = onPlayChannel,
                onToggleFavorite = onToggleFavorite
            )
        }
    }
}

@Composable
private fun SearchTabContent(
    state: MainUiState,
    isTv: Boolean,
    onQueryChange: (String) -> Unit,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text("Search channels, Persian, Kurdish, News...", color = AppColors.TextSecondary)
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null, tint = AppColors.Accent)
                },
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = AppColors.TextSecondary)
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AppColors.Accent,
                    unfocusedBorderColor = AppColors.Divider,
                    focusedTextColor = AppColors.TextPrimary,
                    unfocusedTextColor = AppColors.TextPrimary,
                    focusedContainerColor = AppColors.Card,
                    unfocusedContainerColor = AppColors.Card
                ),
                shape = RoundedCornerShape(12.dp)
            )
        }

        ChannelGridSection(
            title = if (state.searchQuery.isBlank()) "Quick Picks" else "Results (${state.displayedChannels.size})",
            emptyMessage = "No channels match \"${state.searchQuery}\".",
            channels = state.displayedChannels,
            favoriteUrls = state.favoriteUrls,
            isTv = isTv,
            onPlayChannel = onPlayChannel,
            onToggleFavorite = onToggleFavorite
        )
    }
}

@Composable
private fun ChannelGridSection(
    title: String?,
    emptyMessage: String,
    channels: List<Channel>,
    favoriteUrls: Set<String>,
    isTv: Boolean,
    onPlayChannel: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (title != null) {
            Text(
                text = title,
                color = AppColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
            )
        }

        if (channels.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = emptyMessage,
                    color = AppColors.TextSecondary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (isTv) 185.dp else 156.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = channels,
                    key = { it.id }
                ) { channel ->
                    ChannelCard(
                        channel = channel,
                        isFavorite = favoriteUrls.any { channel.containsStreamUrl(it) },
                        isTv = isTv,
                        onPlay = { onPlayChannel(channel) },
                        onToggleFavorite = { onToggleFavorite(channel) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelCard(
    channel: Channel,
    isFavorite: Boolean,
    isTv: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    val avatarColor = remember(channel.name) { channelMonogramColor(channel.name) }

    TvFocusableSurface(
        onClick = onPlay,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        containerColor = AppColors.Card,
        focusedContainerColor = AppColors.CardFocused,
        borderColor = AppColors.Divider.copy(alpha = 0.6f),
        focusedScale = if (isTv) 1.05f else 1.02f
    ) { isFocused ->
        Column(modifier = Modifier.fillMaxWidth()) {
            // 16:9 Logo / Preview stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                avatarColor.copy(alpha = 0.24f),
                                Color(0xFF0E1525)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!channel.logoUrl.isNullOrBlank()) {
                    SubcomposeAsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(channel.logoUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = channel.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(14.dp),
                        error = { ChannelMonogram(channel.name, avatarColor) },
                        loading = { ChannelMonogram(channel.name, avatarColor) }
                    )
                } else {
                    ChannelMonogram(channel.name, avatarColor)
                }

                // LIVE badge top-left
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AppColors.LiveBadge)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "LIVE",
                        color = AppColors.TextPrimary,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Multi-server backup badge bottom-left
                if (channel.hasBackupServers) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black.copy(alpha = 0.65f))
                            .border(0.5.dp, AppColors.Accent.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${channel.serverCount} servers",
                            color = AppColors.Accent,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // Favorite button top-right (tappable on touch devices; status indicator on TV)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(onClick = onToggleFavorite)
                        .padding(5.dp)
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (isFavorite) AppColors.Favorite else AppColors.TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Footer Metadata
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = channel.name,
                    color = if (isFocused) AppColors.Accent else AppColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = channel.group,
                    color = AppColors.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ChannelMonogram(name: String, color: Color) {
    val initials = remember(name) {
        name.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.take(1).uppercase() }
            .ifBlank { "TV" }
    }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.35f))
            .border(1.5.dp, color.copy(alpha = 0.85f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = AppColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PlaylistsTabContent(
    playlists: List<PlaylistSource>,
    isRefreshing: Boolean,
    onTogglePlaylist: (String) -> Unit,
    onAddClick: () -> Unit,
    onDeleteCustom: (String) -> Unit,
    onRefreshAll: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Playlists & M3U Feeds",
                        color = AppColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Toggle built-in public feeds or add your own custom M3U / M3U8 playlist URLs.",
                        color = AppColors.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvFocusableSurface(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(10.dp),
                    containerColor = AppColors.Accent,
                    focusedContainerColor = Color(0xFF67E8F9),
                    focusedScale = 1.03f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            tint = Color(0xFF042F38),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Add M3U URL",
                            color = Color(0xFF042F38),
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
                TvFocusableSurface(
                    onClick = onRefreshAll,
                    shape = RoundedCornerShape(10.dp),
                    containerColor = AppColors.Card,
                    borderColor = AppColors.Divider,
                    focusedScale = 1.03f
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = AppColors.Accent,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = AppColors.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Refresh All",
                            color = AppColors.TextPrimary,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        items(playlists, key = { it.id }) { playlist ->
            PlaylistRowCard(
                playlist = playlist,
                onToggle = { onTogglePlaylist(playlist.id) },
                onDelete = if (!playlist.isBuiltIn) {
                    { onDeleteCustom(playlist.id) }
                } else null
            )
        }
    }
}

@Composable
private fun PlaylistRowCard(
    playlist: PlaylistSource,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        TvFocusableSurface(
            onClick = onToggle,
            modifier = Modifier.weight(1f),
            shape = RoundedCornerShape(12.dp),
            containerColor = AppColors.Card,
            borderColor = if (playlist.isEnabled) AppColors.Accent.copy(alpha = 0.4f) else AppColors.Divider,
            focusedScale = 1.015f
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = playlist.name,
                            color = AppColors.TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (playlist.isBuiltIn) "Built-in" else "Custom",
                            color = if (playlist.isBuiltIn) AppColors.Accent else AppColors.Favorite,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    (if (playlist.isBuiltIn) AppColors.Accent else AppColors.Favorite)
                                        .copy(alpha = 0.14f)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = playlist.url,
                        color = AppColors.TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    val statusText = when {
                        playlist.lastError != null -> "Error: ${playlist.lastError}"
                        playlist.isEnabled && playlist.channelCount > 0 -> "${playlist.channelCount} channels loaded"
                        playlist.isEnabled -> "Enabled (ready to refresh)"
                        else -> "Disabled"
                    }
                    Text(
                        text = statusText,
                        color = if (playlist.lastError != null) AppColors.Error else AppColors.Success,
                        fontSize = 12.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = playlist.isEnabled,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF042F38),
                        checkedTrackColor = AppColors.Accent
                    )
                )
            }
        }

        if (onDelete != null) {
            TvFocusableSurface(
                onClick = onDelete,
                shape = RoundedCornerShape(12.dp),
                containerColor = AppColors.Card,
                borderColor = AppColors.Error.copy(alpha = 0.35f),
                focusedScale = 1.05f
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = "Delete Playlist",
                    tint = AppColors.Error,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsTabContent(
    state: MainUiState,
    onSetVideoQuality: (VideoQualityPref) -> Unit,
    onSetBackgroundAudio: (Boolean) -> Unit,
    onSetAutoPlayLast: (Boolean) -> Unit,
    onClearCache: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = "Settings",
                color = AppColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Global Video Quality
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Global Video Quality",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Default maximum resolution for adaptive HLS/DASH streams (can also be changed per channel in the player).",
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp
                )
                VideoQualityPref.entries.forEach { pref ->
                    val selected = state.settings.videoQuality == pref
                    TvFocusableSurface(
                        onClick = { onSetVideoQuality(pref) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        containerColor = if (selected) AppColors.Accent.copy(alpha = 0.16f) else AppColors.Card,
                        borderColor = if (selected) AppColors.Accent else AppColors.Divider,
                        focusedScale = 1.015f
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pref.label,
                                    color = if (selected) AppColors.Accent else AppColors.TextPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    text = pref.description,
                                    color = AppColors.TextSecondary,
                                    fontSize = 12.sp
                                )
                            }
                            if (selected) {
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
        }

        // Playback Toggles
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Playback",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )

                SettingsToggleRow(
                    title = "Background Audio Playback",
                    subtitle = "Keep listening to live stream audio when screen is locked or app is minimized.",
                    checked = state.settings.backgroundAudioEnabled,
                    onToggle = { onSetBackgroundAudio(!state.settings.backgroundAudioEnabled) }
                )

                SettingsToggleRow(
                    title = "Auto-Play Last Channel on Launch",
                    subtitle = "Immediately resume your last watched channel when opening the app.",
                    checked = state.settings.autoPlayLastChannel,
                    onToggle = { onSetAutoPlayLast(!state.settings.autoPlayLastChannel) }
                )
            }
        }

        // Controls Guide & Cache
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.Surface)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Controls & Shortcuts",
                    color = AppColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "• Fire TV / Android TV Remote: Press Up / Down to zap channels, Left or Menu for the quick channel drawer, OK/Select for player controls.\n" +
                        "• Phone / Tablet Gestures: Swipe up/down on the left side for brightness, right side for volume, double-tap to play/pause.",
                    color = AppColors.TextSecondary,
                    fontSize = 13.sp,
                    lineHeight = 20.sp
                )
                HorizontalDivider(color = AppColors.Divider)
                TvFocusableSurface(
                    onClick = onClearCache,
                    shape = RoundedCornerShape(10.dp),
                    containerColor = AppColors.Card,
                    borderColor = AppColors.Divider,
                    focusedScale = 1.02f
                ) {
                    Text(
                        text = "Clear Playlist Cache & Refresh",
                        color = AppColors.Accent,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    TvFocusableSurface(
        onClick = onToggle,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        containerColor = AppColors.Card,
        borderColor = AppColors.Divider,
        focusedScale = 1.015f
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = AppColors.TextPrimary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp
                )
                Text(
                    text = subtitle,
                    color = AppColors.TextSecondary,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF042F38),
                    checkedTrackColor = AppColors.Accent
                )
            )
        }
    }
}

@Composable
private fun AddPlaylistDialog(
    onDismiss: () -> Unit,
    onAdd: (String, String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.Surface,
        title = {
            Text(
                text = "Add Custom M3U Playlist",
                color = AppColors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Enter a name and direct URL to any public .m3u or .m3u8 playlist.",
                    color = AppColors.TextSecondary,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist Name") },
                    placeholder = { Text("e.g. My Persian Channels") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Accent,
                        unfocusedBorderColor = AppColors.Divider,
                        focusedTextColor = AppColors.TextPrimary,
                        unfocusedTextColor = AppColors.TextPrimary
                    )
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("M3U Playlist URL") },
                    placeholder = { Text("https://example.com/playlist.m3u") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AppColors.Accent,
                        unfocusedBorderColor = AppColors.Divider,
                        focusedTextColor = AppColors.TextPrimary,
                        unfocusedTextColor = AppColors.TextPrimary
                    )
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name, url) },
                enabled = url.trim().isNotEmpty()
            ) {
                Text("Add Playlist", color = AppColors.Accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AppColors.TextSecondary)
            }
        }
    )
}

private fun NavTab.icon(): ImageVector = when (this) {
    NavTab.CHANNELS -> Icons.Rounded.LiveTv
    NavTab.FAVORITES -> Icons.Rounded.Favorite
    NavTab.RECENT -> Icons.Rounded.History
    NavTab.SEARCH -> Icons.Rounded.Search
    NavTab.PLAYLISTS -> Icons.AutoMirrored.Rounded.PlaylistPlay
    NavTab.SETTINGS -> Icons.Rounded.Settings
}

private val monogramPalette = listOf(
    Color(0xFF06B6D4),
    Color(0xFF3B82F6),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899),
    Color(0xFFF59E0B),
    Color(0xFF10B981),
    Color(0xFFEF4444)
)

private fun channelMonogramColor(name: String): Color {
    val idx = (name.hashCode() and Int.MAX_VALUE) % monogramPalette.size
    return monogramPalette[idx]
}
