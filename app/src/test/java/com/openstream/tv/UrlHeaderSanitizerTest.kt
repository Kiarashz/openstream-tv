package com.openstream.tv

import com.openstream.tv.data.UrlHeaderSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UrlHeaderSanitizerTest {

    @Test
    fun sanitizeStreamUrlAcceptsSupportedSchemesWithValidHosts() {
        assertEquals(
            "http://stream.example.com/live.m3u8",
            UrlHeaderSanitizer.sanitizeStreamUrl("  http://stream.example.com/live.m3u8  ")
        )
        assertEquals(
            "https://cdn.example.com:8443/hls/index.m3u8?token=abc",
            UrlHeaderSanitizer.sanitizeStreamUrl("https://cdn.example.com:8443/hls/index.m3u8?token=abc")
        )
        assertEquals(
            "rtsp://media.example.com:554/ch1",
            UrlHeaderSanitizer.sanitizeStreamUrl("rtsp://media.example.com:554/ch1")
        )
    }

    @Test
    fun sanitizeStreamUrlRejectsUnsupportedAndMalformedUrls() {
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("rtmp://stream.example.com/live/ch1"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("file:///etc/passwd"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("http://"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("https:///missing-host.m3u8"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("http://bad url.com/live.m3u8"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("http://evil.com/a\nb.m3u8"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl("http://[invalid/live.m3u8"))
        assertNull(UrlHeaderSanitizer.sanitizeStreamUrl(""))
    }

    @Test
    fun sanitizeLogoUrlAcceptsOnlyHttpAndHttps() {
        assertEquals(
            "https://example.com/logo.png",
            UrlHeaderSanitizer.sanitizeLogoUrl("https://example.com/logo.png")
        )
        assertEquals(
            "http://example.com/logo.png",
            UrlHeaderSanitizer.sanitizeLogoUrl("http://example.com/logo.png")
        )
        assertNull(UrlHeaderSanitizer.sanitizeLogoUrl("rtsp://example.com/logo.png"))
        assertNull(UrlHeaderSanitizer.sanitizeLogoUrl("http://"))
        assertNull(UrlHeaderSanitizer.sanitizeLogoUrl("   "))
        assertNull(UrlHeaderSanitizer.sanitizeLogoUrl(null))
    }

    @Test
    fun sanitizeHeaderValueEnforcesPrintableAscii() {
        assertEquals(
            "Mozilla/5.0 (Linux; Android 12)",
            UrlHeaderSanitizer.sanitizeHeaderValue("  Mozilla/5.0 (Linux; Android 12)  ")
        )
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("Agent\r\nX-Injected: 1"))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("Agent\nEvil"))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("Agent\u0000Null"))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("شبکه"))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("Agent \uD83D\uDE00"))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue("   "))
        assertNull(UrlHeaderSanitizer.sanitizeHeaderValue(null))
    }

    @Test
    fun extractServerLabelFindsQualityAndMirrorTags() {
        assertEquals("720p", UrlHeaderSanitizer.extractServerLabel("IRIB 1 (720p)"))
        assertEquals(
            "1080p • Geo-blocked",
            UrlHeaderSanitizer.extractServerLabel("Rudaw TV (1080p) [Geo-blocked]")
        )
        assertEquals("HD", UrlHeaderSanitizer.extractServerLabel("Press TV HD"))
        assertEquals("Backup", UrlHeaderSanitizer.extractServerLabel("News Channel (Backup)"))
        assertNull(UrlHeaderSanitizer.extractServerLabel("IRIB 1"))
    }

    @Test
    fun deriveOriginFromReferrerReturnsSchemeHostAndNonDefaultPort() {
        assertEquals(
            "https://zoomnews.info",
            UrlHeaderSanitizer.deriveOriginFromReferrer("https://zoomnews.info/live/page")
        )
        assertEquals(
            "http://example.com:8080",
            UrlHeaderSanitizer.deriveOriginFromReferrer("http://example.com:8080/a/b")
        )
        assertEquals(
            "https://example.com",
            UrlHeaderSanitizer.deriveOriginFromReferrer("https://example.com:443/a")
        )
        assertNull(UrlHeaderSanitizer.deriveOriginFromReferrer("rtsp://example.com/a"))
        assertNull(UrlHeaderSanitizer.deriveOriginFromReferrer(null))
    }
}
