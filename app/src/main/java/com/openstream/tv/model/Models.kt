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

object BuiltInChannels {
    private const val PLAYLIST_ID = "builtin_featured_news"
    private const val PLAYLIST_NAME = "Featured News"

    val featuredNews: List<Channel> = listOf(
        Channel(
            id = "builtin_aje",
            name = "Al Jazeera English",
            streamUrl = "https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8",
            logoUrl = "https://i.imgur.com/7bRVpnu.png",
            group = "News",
            language = "English",
            playlistId = PLAYLIST_ID,
            playlistName = PLAYLIST_NAME,
            tvgId = "AlJazeera.qa@English",
            servers = listOf(
                StreamServer(
                    url = "https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "1080p"
                )
            )
        ),
        Channel(
            id = "builtin_cbs_news_247",
            name = "CBS News 24/7",
            streamUrl = "https://cbsn-us.cbsnstream.cbsnews.com/out/v1/55a8648e8f134e82a470f83d562deeca/master.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/b/b0/CBS_News_247_logo.svg/960px-CBS_News_247_logo.svg.png",
            group = "News",
            language = "English",
            playlistId = PLAYLIST_ID,
            playlistName = PLAYLIST_NAME,
            tvgId = "CBSNews247.us@SD",
            servers = listOf(
                StreamServer(
                    url = "https://cbsn-us.cbsnstream.cbsnews.com/out/v1/55a8648e8f134e82a470f83d562deeca/master.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "HD"
                ),
                StreamServer(
                    url = "https://jmp2.uk/plu-6350fdd266e9ea0007bedec5.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "720p Backup"
                )
            )
        ),
        Channel(
            id = "builtin_euronews_en",
            name = "Euronews English",
            streamUrl = "https://dash4.antik.sk/live/test_euronews/playlist.m3u8",
            logoUrl = "https://jiotvimages.cdn.jio.com/dare_images/images/Euro_News.png",
            group = "News",
            language = "English",
            playlistId = PLAYLIST_ID,
            playlistName = PLAYLIST_NAME,
            tvgId = "EuronewsEnglish.fr@HD",
            servers = listOf(
                StreamServer(
                    url = "https://dash4.antik.sk/live/test_euronews/playlist.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "HD"
                ),
                StreamServer(
                    url = "https://jmp2.uk/plu-61de96114757070008d33cae.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "720p Backup"
                )
            )
        ),
        Channel(
            id = "builtin_abc_news_au",
            name = "ABC News Australia",
            streamUrl = "https://abc-news-dmd-streams-1.akamaized.net/out/v1/701126012d044971b3fa89406a440133/index.m3u8",
            logoUrl = "https://i.imgur.com/BrW7gk8.png",
            group = "News",
            language = "English",
            playlistId = PLAYLIST_ID,
            playlistName = PLAYLIST_NAME,
            tvgId = "ABCNews.au@Sydney",
            servers = listOf(
                StreamServer(
                    url = "https://abc-news-dmd-streams-1.akamaized.net/out/v1/701126012d044971b3fa89406a440133/index.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "720p"
                )
            )
        ),
        Channel(
            id = "builtin_trt_world",
            name = "TRT World",
            streamUrl = "https://tv-trtworld.medya.trt.com.tr/master.m3u8",
            logoUrl = "https://upload.wikimedia.org/wikipedia/commons/thumb/2/27/TRT_World.svg/960px-TRT_World.svg.png",
            group = "News",
            language = "English",
            playlistId = PLAYLIST_ID,
            playlistName = PLAYLIST_NAME,
            tvgId = "TRTWorld.tr@HD",
            servers = listOf(
                StreamServer(
                    url = "https://tv-trtworld.medya.trt.com.tr/master.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "Official HD"
                ),
                StreamServer(
                    url = "https://dash2.antik.sk/live/test_trt_world_atktv/playlist.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "HD Backup"
                ),
                StreamServer(
                    url = "https://mumbai-edge.smartplaytv.in/TRTWorld/index.m3u8",
                    playlistId = PLAYLIST_ID,
                    playlistName = PLAYLIST_NAME,
                    label = "Mirror"
                )
            )
        )
    )
}
