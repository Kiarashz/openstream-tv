package com.openstream.tv.data

import java.net.URI
import java.util.Locale

/**
 * Pure-Kotlin sanitizer for stream URLs, logo URLs, HTTP request headers,
 * and concise server quality/mirror labels parsed from M3U playlists.
 */
object UrlHeaderSanitizer {

    private val STREAM_SCHEMES = setOf("http", "https", "rtsp")
    private val LOGO_SCHEMES = setOf("http", "https")

    private val BRACKET_TAG_REGEX = Regex("""[\[(]([^\]()]+)[\])]""")
    private val QUALITY_OR_MIRROR_TOKEN_REGEX = Regex(
        """^(?:2160p|1440p|1080p|720p|576p|480p|360p|240p|4k|uhd|fhd|hd|sd|backup|alt|mirror|geo-?blocked|not\s*24/7|server\s*\d+)$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_TOKEN_REGEX = Regex(
        """(?:^|[\s\-|:]+)(2160p|1440p|1080p|720p|576p|480p|360p|240p|4k|uhd|fhd|hd|sd|backup|mirror|alt|server\s*\d+)\s*$""",
        RegexOption.IGNORE_CASE
    )

    fun sanitizeStreamUrl(rawUrl: String): String? =
        sanitizeUriWithSchemes(rawUrl, STREAM_SCHEMES)

    fun sanitizeLogoUrl(rawUrl: String?): String? {
        if (rawUrl == null) return null
        return sanitizeUriWithSchemes(rawUrl, LOGO_SCHEMES)
    }

    /**
     * Derives an HTTP Origin header (scheme://host[:non-default-port]) from a sanitized
     * Referer URL so strict CDNs that validate Origin alongside Referer accept playback.
     */
    fun deriveOriginFromReferrer(referrer: String?): String? {
        val safeRef = sanitizeLogoUrl(referrer) ?: return null
        val uri = runCatching { URI(safeRef) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
        val port = uri.port
        val includePort = port != -1 &&
            !((scheme == "http" && port == 80) || (scheme == "https" && port == 443))
        val origin = if (includePort) "$scheme://$host:$port" else "$scheme://$host"
        return sanitizeHeaderValue(origin)
    }

    /**
     * Validates an HTTP header value strictly to printable ASCII (0x20..0x7E)
     * so OkHttp never throws IllegalArgumentException on CR/LF, NUL, or non-ASCII text.
     */
    fun sanitizeHeaderValue(rawValue: String?): String? {
        val trimmed = rawValue?.trim() ?: return null
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (ch.code !in 0x20..0x7E) return null
        }
        return trimmed
    }

    /**
     * Extracts up to two concise quality/status/mirror tags (e.g., "720p • Backup")
     * from a playlist channel title or group name for display in the server selector.
     */
    fun extractServerLabel(rawName: String, groupTitle: String? = null): String? {
        val found = LinkedHashMap<String, String>()

        fun addIfTag(candidate: String) {
            val cleaned = candidate.trim().replace(Regex("""\s+"""), " ")
            if (cleaned.isEmpty()) return
            if (QUALITY_OR_MIRROR_TOKEN_REGEX.matches(cleaned)) {
                val key = cleaned.lowercase(Locale.ROOT)
                found.putIfAbsent(key, normalizeLabelDisplay(cleaned))
            }
        }

        for (match in BRACKET_TAG_REGEX.findAll(rawName)) {
            addIfTag(match.groupValues[1])
        }

        val withoutBrackets = BRACKET_TAG_REGEX.replace(rawName, " ").trim()
        var tail = withoutBrackets
        while (true) {
            val match = TRAILING_TOKEN_REGEX.find(tail) ?: break
            addIfTag(match.groupValues[1])
            tail = tail.substring(0, match.range.first).trim()
        }

        if (found.isEmpty() && !groupTitle.isNullOrBlank()) {
            val cleanedGroup = groupTitle.trim()
            if (cleanedGroup.equals("Backup", ignoreCase = true) ||
                cleanedGroup.equals("Mirror", ignoreCase = true)
            ) {
                addIfTag(cleanedGroup)
            }
        }

        if (found.isEmpty()) return null
        return found.values.take(2).joinToString(" • ")
    }

    private fun normalizeLabelDisplay(raw: String): String {
        val lower = raw.lowercase(Locale.ROOT)
        return when {
            lower == "hd" || lower == "fhd" || lower == "uhd" || lower == "sd" || lower == "4k" ->
                raw.uppercase(Locale.ROOT)
            lower.endsWith("p") && lower.dropLast(1).all { it.isDigit() } -> lower
            lower.matches(Regex("""geo-?blocked""")) -> "Geo-blocked"
            lower.matches(Regex("""not\s*24/7""")) -> "Not 24/7"
            else -> raw.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
    }

    private fun sanitizeUriWithSchemes(rawUrl: String, allowedSchemes: Set<String>): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (ch.isWhitespace() || ch.code < 0x20 || ch.code == 0x7F) return null
        }
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        if (scheme !in allowedSchemes) return null
        if (uri.host.isNullOrBlank()) return null
        return trimmed
    }
}
