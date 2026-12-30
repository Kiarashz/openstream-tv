package com.openstream.tv.data

import com.openstream.tv.model.Channel
import com.openstream.tv.model.PlaylistSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class PlaylistLoadResult(
    val updatedPlaylists: List<PlaylistSource>,
    val channels: List<Channel>
)

class ChannelRepository(
    val store: PreferencesStore
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /**
     * Loads cached M3U playlists immediately for instant startup before network refresh.
     */
    suspend fun loadCached(playlists: List<PlaylistSource>): List<Channel> =
        withContext(Dispatchers.IO) {
            val all = mutableListOf<Channel>()
            for (playlist in playlists.filter { it.isEnabled }) {
                val cached = store.readCachedPlaylist(playlist.id) ?: continue
                all.addAll(
                    M3uParser.parse(
                        content = cached,
                        playlistId = playlist.id,
                        playlistName = playlist.name,
                        defaultGroup = playlist.name
                    )
                )
            }
            deduplicateChannels(all)
        }

    /**
     * Fetches all enabled playlists in parallel, updates disk cache, and returns deduplicated channels.
     */
    suspend fun refreshPlaylists(playlists: List<PlaylistSource>): PlaylistLoadResult =
        withContext(Dispatchers.IO) {
            val results = coroutineScope {
                playlists.map { playlist ->
                    async {
                        if (!playlist.isEnabled) {
                            playlist to emptyList()
                        } else {
                            fetchSinglePlaylist(playlist)
                        }
                    }
                }.awaitAll()
            }

            val updatedPlaylists = results.map { it.first }
            val combinedChannels = results.flatMap { it.second }
            store.savePlaylists(updatedPlaylists)

            PlaylistLoadResult(
                updatedPlaylists = updatedPlaylists,
                channels = deduplicateChannels(combinedChannels)
            )
        }

    private fun fetchSinglePlaylist(playlist: PlaylistSource): Pair<PlaylistSource, List<Channel>> {
        return try {
            val request = Request.Builder()
                .url(playlist.url)
                .header("User-Agent", "OpenStreamTV/1.0 (Android)")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    throw IllegalStateException("Empty playlist response")
                }
                store.writeCachedPlaylist(playlist.id, body)
                val parsed = M3uParser.parse(
                    content = body,
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    defaultGroup = playlist.name
                )
                val updated = playlist.copy(
                    channelCount = parsed.size,
                    lastUpdatedMs = System.currentTimeMillis(),
                    lastError = null
                )
                updated to parsed
            }
        } catch (e: Exception) {
            // Fall back to cached content if network fails
            val cached = store.readCachedPlaylist(playlist.id)
            val fallbackChannels = if (cached != null) {
                M3uParser.parse(
                    content = cached,
                    playlistId = playlist.id,
                    playlistName = playlist.name,
                    defaultGroup = playlist.name
                )
            } else {
                emptyList()
            }
            val updated = playlist.copy(
                channelCount = if (fallbackChannels.isNotEmpty()) fallbackChannels.size else playlist.channelCount,
                lastError = e.message ?: "Failed to load"
            )
            updated to fallbackChannels
        }
    }

    private fun deduplicateChannels(channels: List<Channel>): List<Channel> {
        val byUrl = LinkedHashMap<String, Channel>(channels.size)
        for (ch in channels) {
            val key = ch.streamUrl.trim()
            val existing = byUrl[key]
            if (existing == null) {
                byUrl[key] = ch
            } else if (existing.logoUrl == null && ch.logoUrl != null) {
                // Keep richer entry with logo
                byUrl[key] = ch
            }
        }
        return byUrl.values.toList()
    }
}
