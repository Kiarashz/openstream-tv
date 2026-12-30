package com.openstream.tv

import com.openstream.tv.data.StreamFallbackExpander
import com.openstream.tv.model.StreamServer
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamFallbackExpanderTest {

    @Test
    fun expandsBbcPersianHevcEndpointWithAvcDashHlsAndAlternatePushNode() {
        val original = StreamServer(
            url = "https://vs-cmaf-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/hevc_iptv_mse_v0.mpd",
            playlistId = "builtin_persian",
            playlistName = "Persian (Farsi)",
            label = "1080p"
        )

        val expanded = StreamFallbackExpander.expandServers(listOf(original))
        assertEquals(
            listOf(
                "https://vs-cmaf-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/hevc_iptv_mse_v0.mpd",
                "https://vs-cmaf-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/pc_hd_abr_v2.mpd",
                "https://vs-hls-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/iptv_hd_abr_v1.m3u8",
                "https://vs-cmaf-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/pc_hd_abr_v2.mpd",
                "https://vs-hls-push-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_persian_tv/iptv_hd_abr_v1.m3u8"
            ),
            expanded.map { it.url }
        )
        assertEquals("1080p", expanded[0].label)
        assertEquals("AVC DASH", expanded[1].label)
        assertEquals("HLS", expanded[2].label)
        assertEquals("Backup DASH", expanded[3].label)
        assertEquals("Backup HLS", expanded[4].label)
        assertEquals("Persian (Farsi)", expanded[1].playlistName)
    }

    @Test
    fun expandsBbcArabicAvcEndpointWithoutDuplicatingItself() {
        val original = StreamServer(
            url = "https://vs-cmaf-pushb-ww-live.akamaized.net/x=4/i=urn:bbc:pips:service:bbc_arabic_tv/pc_hd_abr_v2.mpd",
            playlistId = "builtin_news",
            playlistName = "International News",
            label = "720p"
        )

        val expanded = StreamFallbackExpander.expandServers(listOf(original))
        assertEquals(4, expanded.size)
        assertEquals(4, expanded.map { it.url }.toSet().size)
        assertEquals(original.url, expanded[0].url)
    }

    @Test
    fun leavesNonBbcEndpointsUnchanged() {
        val original = StreamServer(
            url = "https://hlspackager.akamaized.net/live/DB/IRAN_INTERNATIONAL/HLS/IRAN_INTERNATIONAL.m3u8",
            playlistId = "builtin_persian",
            playlistName = "Persian (Farsi)"
        )

        val expanded = StreamFallbackExpander.expandServers(listOf(original))
        assertEquals(listOf(original), expanded)
    }
}
