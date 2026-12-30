package com.openstream.tv

import com.openstream.tv.data.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {

    @Test
    fun parsesStandardM3uWithMetadataAndHeaders() {
        val sample = """
            #EXTM3U
            #EXTINF:-1 tvg-id="IRIB1.ir" tvg-logo="https://example.com/logo1.png" group-title="News;General" tvg-language="Persian",IRIB 1 شبکه یک
            #EXTVLCOPT:http-user-agent=CustomAgent/1.0
            #EXTVLCOPT:http-referrer=https://example.com/
            https://stream.example.com/irib1/index.m3u8

            #EXTINF:-1 tvg-name="Rudaw HD" group-title="Kurdish",Rudaw TV
            http://stream.example.com/rudaw.m3u8|User-Agent=KodiUA&Referer=https://rudaw.net
        """.trimIndent()

        val channels = M3uParser.parse(sample, "test", "Test Playlist")
        assertEquals(2, channels.size)

        val first = channels[0]
        assertEquals("IRIB 1 شبکه یک", first.name)
        assertEquals("https://stream.example.com/irib1/index.m3u8", first.streamUrl)
        assertEquals("https://example.com/logo1.png", first.logoUrl)
        assertEquals("News", first.group)
        assertEquals("Persian", first.language)
        assertEquals("CustomAgent/1.0", first.userAgent)
        assertEquals("https://example.com/", first.referrer)

        val second = channels[1]
        assertEquals("Rudaw TV", second.name)
        assertEquals("http://stream.example.com/rudaw.m3u8", second.streamUrl)
        assertEquals("Kurdish", second.group)
        assertEquals("KodiUA", second.userAgent)
        assertEquals("https://rudaw.net", second.referrer)
        assertNull(second.logoUrl)
    }

    @Test
    fun handlesCommasInsideQuotedAttributesAndSkipsInvalidLines() {
        val sample = """
            #EXTM3U
            #EXTINF:-1 group-title="Movies, Series",Channel, One
            https://live.example.com/ch1.m3u8
            #EXTINF:-1,Broken Entry
            not-a-valid-url
        """.trimIndent()

        val channels = M3uParser.parse(sample, "p1", "Custom")
        assertEquals(1, channels.size)
        assertEquals("Channel, One", channels[0].name)
        assertEquals("Movies, Series", channels[0].group)
    }

    @Test
    fun skipsRtmpAndMalformedUrlsAndSanitizesInvalidHeaders() {
        val sample = """
            #EXTM3U
            #EXTINF:-1 tvg-id="IRIB1.ir@HD" tvg-logo="http://" group-title="General",IRIB 1 (720p)
            #EXTVLCOPT:http-user-agent=BadAgentشبکه
            #EXTVLCOPT:http-referrer=https://valid.example.com/
            https://stream.example.com/irib1.m3u8

            #EXTINF:-1,Legacy RTMP
            rtmp://legacy.example.com/live/ch1

            #EXTINF:-1,Malformed URL
            http://bad url.example.com/live.m3u8

            #EXTINF:-1,Empty Host
            http://

            #EXTINF:-1 tvg-language="Kurdish",Kurdistan 24 شبکه ۲۴
            https://stream.example.com/k24.m3u8|User-Agent=Evil%0D%0AHeader&Referer=https://k24.net
        """.trimIndent()

        val channels = M3uParser.parse(sample, "p2", "Test Feed")
        assertEquals(2, channels.size)

        val first = channels[0]
        assertEquals("IRIB1.ir@HD", first.tvgId)
        assertNull(first.logoUrl)
        assertNull(first.userAgent)
        assertEquals("https://valid.example.com/", first.referrer)
        assertEquals(1, first.servers.size)
        assertEquals("720p", first.servers[0].label)

        val second = channels[1]
        assertEquals("Kurdistan 24 شبکه ۲۴", second.name)
        assertEquals("Kurdish", second.language)
        assertEquals("https://k24.net", second.referrer)
    }
}
