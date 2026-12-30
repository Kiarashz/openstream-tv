package com.openstream.tv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.openstream.tv.player.PlayerHolder
import com.openstream.tv.ui.BrowseScreen
import com.openstream.tv.ui.MainViewModel
import com.openstream.tv.ui.PlayerScreen
import com.openstream.tv.ui.isTvDevice
import com.openstream.tv.ui.theme.OpenStreamTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val isTv = remember { isTvDevice(this) }

            // Toggle immersive fullscreen & keep-screen-on when player is open
            LaunchedEffect(uiState.isPlayerOpen) {
                updateSystemBars(immersive = uiState.isPlayerOpen)
                if (uiState.isPlayerOpen) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            OpenStreamTheme {
                val activeChannel = uiState.activeChannel
                if (uiState.isPlayerOpen && activeChannel != null) {
                    BackHandler {
                        viewModel.closePlayer()
                    }
                    PlayerScreen(
                        channel = activeChannel,
                        channels = uiState.displayedChannels.ifEmpty { uiState.allChannels },
                        isFavorite = uiState.isFavorite(activeChannel),
                        backgroundAudioEnabled = uiState.settings.backgroundAudioEnabled,
                        isTv = isTv,
                        onSelectChannel = viewModel::playChannel,
                        onSelectServer = viewModel::selectServer,
                        onNextChannel = { viewModel.switchChannel(+1) },
                        onPrevChannel = { viewModel.switchChannel(-1) },
                        onToggleFavorite = { viewModel.toggleFavorite(activeChannel) },
                        onRetry = viewModel::retryActiveChannel,
                        onClose = viewModel::closePlayer
                    )
                } else {
                    BrowseScreen(
                        state = uiState,
                        isTv = isTv,
                        onSelectTab = viewModel::selectTab,
                        onSelectCategory = viewModel::selectCategory,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onPlayChannel = viewModel::playChannel,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onRefreshPlaylists = { viewModel.refreshPlaylists(silent = false) },
                        onTogglePlaylist = viewModel::togglePlaylist,
                        onAddCustomPlaylist = viewModel::addCustomPlaylist,
                        onDeleteCustomPlaylist = viewModel::deleteCustomPlaylist,
                        onSetVideoQuality = viewModel::setVideoQuality,
                        onSetBackgroundAudio = viewModel::setBackgroundAudioEnabled,
                        onSetAutoPlayLast = viewModel::setAutoPlayLastChannel,
                        onClearCache = viewModel::clearCacheAndRefresh,
                        onReopenPlayer = viewModel::reopenMiniPlayer,
                        onStopPlayback = viewModel::stopPlaybackCompletely,
                        onDismissStatus = viewModel::clearStatusMessage
                    )
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // If background audio is disabled, pause playback when app goes to background
        if (!viewModel.uiState.value.settings.backgroundAudioEnabled) {
            PlayerHolder.pause()
        }
    }

    private fun updateSystemBars(immersive: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}
