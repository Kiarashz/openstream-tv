package com.openstream.tv

import com.openstream.tv.data.ChannelGrouper
import com.openstream.tv.data.UrlHeaderSanitizer
import com.openstream.tv.model.BuiltInChannels
import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelGrouperTest {

    private fun makeChannel(
        name: String,
        url: String,
        tvgId: String? = null,
        logoUrl: String? = null,
        group: String = "General",
        language: String? = null,
        playlistId: String = "p1",
        playlistName: String = "Playlist 1",
        userAgent: String? = null,
        referrer: String? = null,
        label: String? = null
    ): Channel = Channel(
        id = tvgId ?: "${playlistId}_${url.hashCode()}",
        name = name,
        streamUrl = url,
        logoUrl = logoUrl,
        group = group,
        language = language,
        playlistId = playlistId,
        playlistName = playlistName,
        userAgent = userAgent,
        referrer = referrer,
        tvgId = tvgId,
        servers = listOf(
            StreamServer(
                url = url,
                userAgent = userAgent,
                referrer = referrer,
                playlistId = playlistId,
                playlistName = playlistName,
                label = label
            )
        )
    )

    @Test
    fun groupsByNormalizedTvgIdStrippingQualitySuffixes() {
        val raw = listOf(
            makeChannel(
                name = "IRIB 1 HD",
                url = "https://cdn1.example.com/irib1.m3u8",
                tvgId = "IRIB1.ir@HD",
                userAgent = "Agent1/1.0",
                referrer = "https://ref1.example.com/"
            ),
            makeChannel(
                name = "IRIB 1 SD",
                url = "https://cdn2.example.com/irib1.m3u8",
                tvgId = "IRIB1.ir@SD",
                logoUrl = "https://example.com/irib1.png",
                group = "News",
                language = "Persian",
                playlistId = "p2",
                playlistName = "Playlist 2",
                userAgent = "Agent2/2.0",
                referrer = "https://ref2.example.com/",
                label = "SD"
            )
        )

        val grouped = ChannelGrouper.groupChannels(raw)
        assertEquals(1, grouped.size)

        val ch = grouped[0]
        assertEquals(2, ch.serverCount)
        assertTrue(ch.hasBackupServers)
        assertEquals("https://example.com/irib1.png", ch.logoUrl)
        assertEquals("News", ch.group)
        assertEquals("Persian", ch.language)
        assertEquals("Agent1/1.0", ch.servers[0].userAgent)
        assertEquals("https://ref1.example.com/", ch.servers[0].referrer)
        assertEquals("Agent2/2.0", ch.servers[1].userAgent)
        assertEquals("https://ref2.example.com/", ch.servers[1].referrer)
        assertEquals("SD", ch.servers[1].label)
    }

    @Test
    fun groupsByNormalizedNameAndMergesExplicitWithMissingTvgId() {
        val raw = listOf(
            makeChannel(
                name = "Rudaw TV (1080p) [Geo-blocked]",
                url = "https://s1.example.com/rudaw.m3u8",
                tvgId = "Rudaw.iq@1080p",
                label = "1080p"
            ),
            makeChannel(
                name = "Rudaw TV HD",
                url = "https://s2.example.com/rudaw.m3u8",
                tvgId = null,
                label = "HD"
            ),
            makeChannel(
                name = "Rudaw TV (Backup)",
                url = "https://s3.example.com/rudaw.m3u8",
                tvgId = null,
                label = "Backup"
            )
        )

        val grouped = ChannelGrouper.groupChannels(raw)
        assertEquals(1, grouped.size)
        assertEquals(3, grouped[0].servers.size)
        assertTrue(grouped[0].containsStreamUrl("https://s2.example.com/rudaw.m3u8"))
        assertTrue(grouped[0].containsStreamUrl("https://s3.example.com/rudaw.m3u8"))
    }

    @Test
    fun doesNotMergeDistinctNumberedOrRegionalChannels() {
        val raw = listOf(
            makeChannel(name = "IRIB 1", url = "https://example.com/irib1.m3u8"),
            makeChannel(name = "IRIB 2", url = "https://example.com/irib2.m3u8"),
            makeChannel(name = "Channel A UK", url = "https://example.com/a-uk.m3u8"),
            makeChannel(name = "Channel A US", url = "https://example.com/a-us.m3u8"),
            makeChannel(name = "BBC Persian", url = "https://example.com/bbc-fa.m3u8"),
            makeChannel(name = "BBC Arabic", url = "https://example.com/bbc-ar.m3u8")
        )

        val grouped = ChannelGrouper.groupChannels(raw)
        assertEquals(6, grouped.size)
        assertEquals(6, grouped.map { it.id }.toSet().size)
    }

    @Test
    fun deduplicatesIdenticalStreamUrlsAndKeepsRicherHeaders() {
        val raw = listOf(
            makeChannel(
                name = "Test News",
                url = "https://cdn.example.com/news.m3u8",
                playlistId = "p1"
            ),
            makeChannel(
                name = "Test News HD",
                url = "https://cdn.example.com/news.m3u8",
                playlistId = "p2",
                userAgent = "CustomUA/1.0",
                label = "HD"
            )
        )

        val grouped = ChannelGrouper.groupChannels(raw)
        assertEquals(1, grouped.size)
        assertEquals(1, grouped[0].servers.size)
        assertEquals("CustomUA/1.0", grouped[0].servers[0].userAgent)
        assertEquals("HD", grouped[0].servers[0].label)
    }

    @Test
    fun groupsPersianAndKurdishRtlChannelNamesAndEnsuresUniqueIds() {
        val raw = listOf(
            makeChannel(
                name = "شبکه یک HD",
                url = "https://s1.example.com/sh1.m3u8",
                language = "Persian"
            ),
            makeChannel(
                name = "شبکه یک (720p)",
                url = "https://s2.example.com/sh1.m3u8",
                language = "Persian"
            ),
            makeChannel(
                name = "شبکه دو",
                url = "https://s3.example.com/sh2.m3u8",
                language = "Persian"
            )
        )

        val grouped = ChannelGrouper.groupChannels(raw)
        assertEquals(2, grouped.size)
        assertEquals(2, grouped[0].servers.size)
        assertNotEquals(grouped[0].id, grouped[1].id)
        assertTrue(grouped[0].name.contains("شبکه یک"))
    }

    @Test
    fun builtInFeaturedNewsAreValidAndDeduplicateAgainstIptvOrgEntries() {
        val featured = BuiltInChannels.featuredNews
        assertEquals(5, featured.size)
        assertEquals(
            setOf("Al Jazeera English", "CBS News 24/7", "Euronews English", "ABC News Australia", "TRT World"),
            featured.map { it.name }.toSet()
        )
        assertTrue(featured.all { it.group == "News" })

        for (ch in featured) {
            assertNotNull("Invalid logo for ${ch.name}", UrlHeaderSanitizer.sanitizeLogoUrl(ch.logoUrl))
            for (srv in ch.servers) {
                assertNotNull("Invalid URL for ${ch.name}: ${srv.url}", UrlHeaderSanitizer.sanitizeStreamUrl(srv.url))
            }
        }

        val duplicateRemoteEntries = listOf(
            makeChannel(
                name = "Al Jazeera English (1080p)",
                url = "https://live-hls-apps-aje-fa.getaj.net/AJE/index.m3u8",
                tvgId = "AlJazeera.qa@English",
                group = "News",
                playlistId = "builtin_news"
            ),
            makeChannel(
                name = "CBS News 24/7 (720p)",
                url = "https://jmp2.uk/plu-6350fdd266e9ea0007bedec5.m3u8",
                tvgId = "CBSNews247.us@SD",
                group = "News",
                playlistId = "builtin_news"
            ),
            makeChannel(
                name = "Euronews English (720p)",
                url = "https://jmp2.uk/plu-61de96114757070008d33cae.m3u8",
                tvgId = "EuronewsEnglish.fr@SD",
                group = "News",
                playlistId = "builtin_news"
            ),
            makeChannel(
                name = "ABC News (Australia) (720p)",
                url = "https://abc-news-dmd-streams-1.akamaized.net/out/v1/701126012d044971b3fa89406a440133/index.m3u8",
                tvgId = "ABCNews.au@Sydney",
                group = "News",
                playlistId = "builtin_news"
            ),
            makeChannel(
                name = "TRT World (720p)",
                url = "https://mumbai-edge.smartplaytv.in/TRTWorld/index.m3u8",
                tvgId = "TRTWorld.tr@SD",
                group = "News",
                playlistId = "builtin_news"
            )
        )

        val grouped = ChannelGrouper.groupChannels(featured + duplicateRemoteEntries)
        assertEquals(5, grouped.size)
        assertEquals(2, grouped.first { it.name == "CBS News 24/7" }.serverCount)
        assertEquals(2, grouped.first { it.name == "Euronews English" }.serverCount)
        assertEquals(3, grouped.first { it.name == "TRT World" }.serverCount)
    }
}
