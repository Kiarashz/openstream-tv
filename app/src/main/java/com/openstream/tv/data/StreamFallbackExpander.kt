package com.openstream.tv.data

import com.openstream.tv.model.StreamServer

/**
 * Pure-Kotlin expander that appends known-compatible alternate CDN/protocol backup
 * servers for live broadcaster endpoints whose primary manifest may return dead
 * HEVC segments or hit an inactive push node (e.g., BBC Akamai live streams).
 */
object StreamFallbackExpander {

    private val BBC_AKAMAI_REGEX = Regex(
        """^https://vs-(?:cmaf|hls)-(pushb?)-ww-live\.akamaized\.net/(.+)/([^/?#]+\.(?:mpd|m3u8))$""",
        RegexOption.IGNORE_CASE
    )

    fun expandServers(servers: List<StreamServer>): List<StreamServer> {
        if (servers.isEmpty()) return emptyList()

        val result = LinkedHashMap<String, StreamServer>()
        for (server in servers) {
            val cleanUrl = server.url.trim()
            if (cleanUrl.isNotEmpty()) {
                result.putIfAbsent(cleanUrl, server.copy(url = cleanUrl))
            }
        }

        // Snapshot original servers so expansion order stays deterministic
        val originals = result.values.toList()
        for (server in originals) {
            val match = BBC_AKAMAI_REGEX.matchEntire(server.url) ?: continue
            val pushHost = match.groupValues[1].lowercase()
            val altPushHost = if (pushHost == "pushb") "push" else "pushb"
            val servicePath = match.groupValues[2]

            val candidates = listOf(
                "https://vs-cmaf-$pushHost-ww-live.akamaized.net/$servicePath/pc_hd_abr_v2.mpd" to "AVC DASH",
                "https://vs-hls-$pushHost-ww-live.akamaized.net/$servicePath/iptv_hd_abr_v1.m3u8" to "HLS",
                "https://vs-cmaf-$altPushHost-ww-live.akamaized.net/$servicePath/pc_hd_abr_v2.mpd" to "Backup DASH",
                "https://vs-hls-$altPushHost-ww-live.akamaized.net/$servicePath/iptv_hd_abr_v1.m3u8" to "Backup HLS"
            )

            for ((candidateUrl, label) in candidates) {
                result.putIfAbsent(
                    candidateUrl,
                    server.copy(url = candidateUrl, label = label)
                )
            }
        }

        return result.values.toList()
    }
}
