package com.openstream.tv.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openstream.tv.data.ChannelRepository
import com.openstream.tv.data.PreferencesStore
import com.openstream.tv.model.AppSettings
import com.openstream.tv.model.Channel
import com.openstream.tv.model.PlaylistSource
import com.openstream.tv.model.VideoQualityPref
import com.openstream.tv.player.PlayerHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class NavTab(val label: String) {
    CHANNELS("Channels"),
    FAVORITES("Favorites"),
    RECENT("Recent"),
    SEARCH("Search"),
    PLAYLISTS("Playlists"),
    SETTINGS("Settings")
}

data class MainUiState(
    val activeTab: NavTab = NavTab.CHANNELS,
    val playlists: List<PlaylistSource> = emptyList(),
    val allChannels: List<Channel> = emptyList(),
    val selectedCategory: String = "All",
    val searchQuery: String = "",
    val favoriteUrls: Set<String> = emptySet(),
    val recentUrls: List<String> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val activeChannel: Channel? = null,
    val isPlayerOpen: Boolean = false,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val statusMessage: String? = null
) {
    val categories: List<String>
        get() {
            val counts = allChannels.groupingBy { it.group }.eachCount()
            val sorted = counts.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .map { it.key }
            return listOf("All") + sorted
        }

    fun isFavorite(channel: Channel): Boolean =
        favoriteUrls.any { channel.containsStreamUrl(it) }

    val displayedChannels: List<Channel>
        get() = when (activeTab) {
            NavTab.CHANNELS -> {
                if (selectedCategory == "All") allChannels
                else allChannels.filter { it.group == selectedCategory }
            }
            NavTab.FAVORITES -> {
                favoriteUrls.mapNotNull { url ->
                    allChannels.firstOrNull { it.containsStreamUrl(url) }
                }.distinctBy { it.id }
            }
            NavTab.RECENT -> {
                recentUrls.mapNotNull { url ->
                    allChannels.firstOrNull { it.containsStreamUrl(url) }
                }.distinctBy { it.id }
            }
            NavTab.SEARCH -> {
                val q = searchQuery.trim()
                if (q.isEmpty()) allChannels.take(60)
                else allChannels.filter { ch ->
                    ch.name.contains(q, ignoreCase = true) ||
                        ch.group.contains(q, ignoreCase = true) ||
                        ch.playlistName.contains(q, ignoreCase = true) ||
                        ch.language.orEmpty().contains(q, ignoreCase = true)
                }
            }
            else -> allChannels
        }
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val store = PreferencesStore(application)
    private val repository = ChannelRepository(store)

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    init {
        loadInitialData()
    }

    private fun loadInitialData() {
        viewModelScope.launch {
            val playlists = store.loadPlaylists()
            val favorites = store.loadFavorites()
            val recents = store.loadRecentUrls()
            val settings = store.loadSettings()

            _uiState.update {
                it.copy(
                    playlists = playlists,
                    favoriteUrls = favorites,
                    recentUrls = recents,
                    settings = settings,
                    isLoading = true
                )
            }

            // 1. Load cached playlists immediately so UI feels instant
            val cached = repository.loadCached(playlists)
            if (cached.isNotEmpty()) {
                _uiState.update { it.copy(allChannels = cached, isLoading = false) }
                maybeAutoPlayLastChannel(cached, settings)
            }

            // 2. Refresh enabled playlists from network in background
            refreshPlaylists(silent = cached.isNotEmpty())
        }
    }

    private fun maybeAutoPlayLastChannel(channels: List<Channel>, settings: AppSettings) {
        if (!settings.autoPlayLastChannel || _uiState.value.isPlayerOpen) return
        val lastUrl = settings.lastChannelUrl ?: return
        val match = channels.firstOrNull { it.containsStreamUrl(lastUrl) } ?: return
        playChannel(match)
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun selectCategory(category: String) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun refreshPlaylists(silent: Boolean = false) {
        viewModelScope.launch {
            val currentPlaylists = _uiState.value.playlists
            _uiState.update {
                it.copy(
                    isRefreshing = true,
                    isLoading = if (!silent && it.allChannels.isEmpty()) true else it.isLoading
                )
            }
            val result = repository.refreshPlaylists(currentPlaylists)
            val validCategory = if (
                _uiState.value.selectedCategory == "All" ||
                result.channels.any { it.group == _uiState.value.selectedCategory }
            ) {
                _uiState.value.selectedCategory
            } else {
                "All"
            }
            val refreshedActive = _uiState.value.activeChannel?.let { current ->
                result.channels.firstOrNull {
                    it.id == current.id || it.containsStreamUrl(current.streamUrl)
                } ?: current
            }
            _uiState.update {
                it.copy(
                    playlists = result.updatedPlaylists,
                    allChannels = result.channels,
                    activeChannel = refreshedActive,
                    selectedCategory = validCategory,
                    isLoading = false,
                    isRefreshing = false,
                    statusMessage = if (!silent) "Loaded ${result.channels.size} channels" else it.statusMessage
                )
            }
            if (!_uiState.value.isPlayerOpen && _uiState.value.activeChannel == null) {
                maybeAutoPlayLastChannel(result.channels, _uiState.value.settings)
            }
        }
    }

    fun togglePlaylist(playlistId: String) {
        val updated = _uiState.value.playlists.map {
            if (it.id == playlistId) it.copy(isEnabled = !it.isEnabled) else it
        }
        store.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated) }
        refreshPlaylists(silent = false)
    }

    fun addCustomPlaylist(name: String, url: String) {
        val trimmedUrl = url.trim()
        val trimmedName = name.trim().ifBlank { "Custom Playlist" }
        if (!trimmedUrl.startsWith("http://", ignoreCase = true) &&
            !trimmedUrl.startsWith("https://", ignoreCase = true)
        ) {
            _uiState.update { it.copy(statusMessage = "Please enter a valid http:// or https:// M3U URL") }
            return
        }
        val newSource = PlaylistSource(
            id = "custom_${UUID.randomUUID()}",
            name = trimmedName,
            url = trimmedUrl,
            isBuiltIn = false,
            isEnabled = true
        )
        val updated = _uiState.value.playlists + newSource
        store.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated, statusMessage = "Adding \"$trimmedName\"...") }
        refreshPlaylists(silent = false)
    }

    fun deleteCustomPlaylist(playlistId: String) {
        val target = _uiState.value.playlists.firstOrNull { it.id == playlistId } ?: return
        if (target.isBuiltIn) return
        store.deleteCachedPlaylist(playlistId)
        val updated = _uiState.value.playlists.filterNot { it.id == playlistId }
        store.savePlaylists(updated)
        _uiState.update { it.copy(playlists = updated, statusMessage = "Removed \"${target.name}\"") }
        refreshPlaylists(silent = true)
    }

    fun toggleFavorite(channel: Channel) {
        val current = _uiState.value.favoriteUrls.toMutableSet()
        val matching = current.filter { channel.containsStreamUrl(it) }
        if (matching.isNotEmpty()) {
            current.removeAll(matching.toSet())
        } else {
            current.add(channel.streamUrl)
        }
        store.saveFavorites(current)
        _uiState.update { it.copy(favoriteUrls = current) }
    }

    fun playChannel(channel: Channel) {
        val recents = (listOf(channel.streamUrl) + _uiState.value.recentUrls.filterNot { it == channel.streamUrl })
            .take(30)
        store.saveRecentUrls(recents)

        val updatedSettings = _uiState.value.settings.copy(lastChannelUrl = channel.streamUrl)
        store.saveSettings(updatedSettings)

        _uiState.update {
            it.copy(
                activeChannel = channel,
                isPlayerOpen = true,
                recentUrls = recents,
                settings = updatedSettings
            )
        }

        PlayerHolder.playChannel(
            context = getApplication(),
            channel = channel,
            qualityPref = updatedSettings.videoQuality,
            enableBackgroundService = updatedSettings.backgroundAudioEnabled
        )
    }

    fun retryActiveChannel() {
        val ch = _uiState.value.activeChannel ?: return
        val s = _uiState.value.settings
        PlayerHolder.retry(getApplication(), ch, s.videoQuality, s.backgroundAudioEnabled)
    }

    fun selectServer(serverIndex: Int) {
        if (_uiState.value.activeChannel == null) return
        val s = _uiState.value.settings
        PlayerHolder.selectServer(getApplication(), serverIndex, s.videoQuality, s.backgroundAudioEnabled)
    }

    fun switchChannel(delta: Int) {
        val list = _uiState.value.displayedChannels.ifEmpty { _uiState.value.allChannels }
        if (list.isEmpty()) return
        val current = _uiState.value.activeChannel
        val idx = if (current == null) -1 else list.indexOfFirst {
            it.id == current.id || it.containsStreamUrl(current.streamUrl)
        }
        val nextIdx = if (idx < 0) 0 else (idx + delta + list.size) % list.size
        playChannel(list[nextIdx])
    }

    fun closePlayer() {
        _uiState.update { it.copy(isPlayerOpen = false) }
        if (!_uiState.value.settings.backgroundAudioEnabled) {
            PlayerHolder.stop(getApplication())
            _uiState.update { it.copy(activeChannel = null) }
        }
    }

    fun stopPlaybackCompletely() {
        PlayerHolder.stop(getApplication())
        _uiState.update { it.copy(isPlayerOpen = false, activeChannel = null) }
    }

    fun reopenMiniPlayer() {
        if (_uiState.value.activeChannel != null) {
            _uiState.update { it.copy(isPlayerOpen = true) }
        }
    }

    fun setVideoQuality(pref: VideoQualityPref) {
        val updated = _uiState.value.settings.copy(videoQuality = pref)
        store.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
        PlayerHolder.applyGlobalQuality(pref)
    }

    fun setBackgroundAudioEnabled(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(backgroundAudioEnabled = enabled)
        store.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun setAutoPlayLastChannel(enabled: Boolean) {
        val updated = _uiState.value.settings.copy(autoPlayLastChannel = enabled)
        store.saveSettings(updated)
        _uiState.update { it.copy(settings = updated) }
    }

    fun clearCacheAndRefresh() {
        store.clearAllCache()
        _uiState.update { it.copy(statusMessage = "Cache cleared, refreshing...") }
        refreshPlaylists(silent = false)
    }
}
