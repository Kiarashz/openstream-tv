package com.openstream.tv.model

data class StreamServer(
    val url: String,
    val userAgent: String? = null,
    val referrer: String? = null,
    val playlistId: String = "",
    val playlistName: String = "",
    val label: String? = null
)

data class Channel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val logoUrl: String? = null,
    val group: String = "General",
    val language: String? = null,
    val playlistId: String = "",
    val playlistName: String = "",
    val userAgent: String? = null,
    val referrer: String? = null,
    val tvgId: String? = null,
    val servers: List<StreamServer> = listOf(
        StreamServer(
            url = streamUrl,
            userAgent = userAgent,
            referrer = referrer,
            playlistId = playlistId,
            playlistName = playlistName
        )
    )
) {
    val serverCount: Int
        get() = servers.size.coerceAtLeast(1)

    val hasBackupServers: Boolean
        get() = servers.size > 1

    fun containsStreamUrl(url: String): Boolean =
        streamUrl == url || servers.any { it.url == url }
}

data class PlaylistSource(
    val id: String,
    val name: String,
    val url: String,
    val isBuiltIn: Boolean = false,
    val isEnabled: Boolean = true,
    val channelCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val lastError: String? = null
)

enum class VideoQualityPref(
    val label: String,
    val description: String,
    val maxHeight: Int,
    val maxBitrate: Int
) {
    AUTO("Auto", "Best available for your connection", Int.MAX_VALUE, Int.MAX_VALUE),
    HIGH("High (1080p)", "Up to 1080p Full HD", 1080, Int.MAX_VALUE),
    MEDIUM("Medium (720p)", "Up to 720p HD (balanced)", 720, 3_500_000),
    LOW("Low (480p)", "Up to 480p SD (saves data)", 480, 1_200_000);

    companion object {
        fun fromName(name: String?): VideoQualityPref =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class AspectRatioMode(val label: String) {
    FIT("Fit"),
    FILL("Stretch"),
    ZOOM("Zoom")
}

data class AppSettings(
    val videoQuality: VideoQualityPref = VideoQualityPref.AUTO,
    val backgroundAudioEnabled: Boolean = true,
    val autoPlayLastChannel: Boolean = false,
    val lastChannelUrl: String? = null
)

object BuiltInPlaylists {
    val defaults: List<PlaylistSource> = listOf(
        PlaylistSource(
            id = "builtin_persian",
            name = "Persian (Farsi)",
            url = "https://iptv-org.github.io/iptv/languages/fas.m3u",
            isBuiltIn = true,
            isEnabled = true
        ),
        PlaylistSource(
            id = "builtin_iran",
            name = "Iran Channels",
            url = "https://iptv-org.github.io/iptv/countries/ir.m3u",
            isBuiltIn = true,
            isEnabled = true
        ),
        PlaylistSource(
            id = "builtin_kurdish",
            name = "Kurdish",
            url = "https://iptv-org.github.io/iptv/languages/kur.m3u",
            isBuiltIn = true,
            isEnabled = true
        ),
        PlaylistSource(
            id = "builtin_news",
            name = "International News",
            url = "https://iptv-org.github.io/iptv/categories/news.m3u",
            isBuiltIn = true,
            isEnabled = false
        ),
        PlaylistSource(
            id = "builtin_sports",
            name = "Sports",
            url = "https://iptv-org.github.io/iptv/categories/sports.m3u",
            isBuiltIn = true,
            isEnabled = false
        ),
        PlaylistSource(
            id = "builtin_movies",
            name = "Movies",
            url = "https://iptv-org.github.io/iptv/categories/movies.m3u",
            isBuiltIn = true,
            isEnabled = false
        ),
        PlaylistSource(
            id = "builtin_music",
            name = "Music",
            url = "https://iptv-org.github.io/iptv/categories/music.m3u",
            isBuiltIn = true,
            isEnabled = false
        )
    )
}
