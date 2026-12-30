package com.openstream.tv.data

import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer

/**
 * Robust M3U / M3U8 playlist parser supporting:
 * - Standard #EXTINF metadata (tvg-id, tvg-name, tvg-logo, group-title, tvg-language,
 *   http-user-agent, http-referrer)
 * - #EXTVLCOPT:http-user-agent=... and #EXTVLCOPT:http-referrer=...
 * - #EXTGRP:... group fallback
 * - Kodi-style pipe URL headers: http://stream.m3u8|User-Agent=...&Referer=...
 */
object M3uParser {

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

    fun parse(
        content: String,
        playlistId: String,
        playlistName: String,
        defaultGroup: String = "General"
    ): List<Channel> {
        val channels = mutableListOf<Channel>()
        val lines = content.lineSequence()

        var pendingName: String? = null
        var pendingAttrs: Map<String, String> = emptyMap()
        var pendingUserAgent: String? = null
        var pendingReferrer: String? = null
        var pendingExtGrp: String? = null

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    // Header line - nothing to emit
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    val info = line.substringAfter(":", "")
                    val commaIdx = findDisplayNameComma(info)
                    val metaPart = if (commaIdx >= 0) info.substring(0, commaIdx) else info
                    val titlePart = if (commaIdx >= 0) info.substring(commaIdx + 1).trim() else ""

                    val attrs = mutableMapOf<String, String>()
                    for (match in attrRegex.findAll(metaPart)) {
                        val key = match.groupValues[1].lowercase()
                        val value = match.groupValues[2]
                            .ifEmpty { match.groupValues[3] }
                            .ifEmpty { match.groupValues[4] }
                        attrs[key] = value.trim()
                    }
                    pendingAttrs = attrs
                    pendingName = titlePart.ifBlank { attrs["tvg-name"].orEmpty() }
                    pendingUserAgent = attrs["http-user-agent"]?.takeIf { it.isNotBlank() }
                    pendingReferrer = attrs["http-referrer"]?.takeIf { it.isNotBlank() }
                        ?: attrs["http-referer"]?.takeIf { it.isNotBlank() }
                    pendingExtGrp = null
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":").trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) -> {
                            pendingUserAgent = opt.substringAfter("=").trim().takeIf { it.isNotBlank() }
                        }
                        opt.startsWith("http-referrer=", ignoreCase = true) ||
                            opt.startsWith("http-referer=", ignoreCase = true) -> {
                            pendingReferrer = opt.substringAfter("=").trim().takeIf { it.isNotBlank() }
                        }
                    }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingExtGrp = line.substringAfter(":").trim().takeIf { it.isNotBlank() }
                }
                line.startsWith("#") -> {
                    // Other comments or directives - ignore
                }
                else -> {
                    // Stream URL line
                    val (cleanUrl, pipeUa, pipeRef) = parsePipeOptions(line)
                    val sanitizedUrl = UrlHeaderSanitizer.sanitizeStreamUrl(cleanUrl)
                    if (sanitizedUrl != null) {
                        val groupRaw = pendingAttrs["group-title"]
                            ?.split(';')
                            ?.firstOrNull { it.isNotBlank() }
                            ?.trim()
                            ?: pendingExtGrp
                            ?: defaultGroup
                        val group = groupRaw.ifBlank { defaultGroup }
                        val displayName = pendingName
                            ?.takeIf { it.isNotBlank() }
                            ?: sanitizedUrl.substringAfterLast('/').substringBefore('?').ifBlank { "Live Channel" }
                        val logo = UrlHeaderSanitizer.sanitizeLogoUrl(pendingAttrs["tvg-logo"])
                        val lang = pendingAttrs["tvg-language"]?.trim()?.takeIf { it.isNotBlank() }
                        val rawTvgId = pendingAttrs["tvg-id"]?.trim()?.takeIf { it.isNotBlank() }
                        val finalUa = UrlHeaderSanitizer.sanitizeHeaderValue(pipeUa)
                            ?: UrlHeaderSanitizer.sanitizeHeaderValue(pendingUserAgent)
                        val finalRef = UrlHeaderSanitizer.sanitizeHeaderValue(pipeRef)
                            ?: UrlHeaderSanitizer.sanitizeHeaderValue(pendingReferrer)
                        val serverLabel = UrlHeaderSanitizer.extractServerLabel(displayName, group)
                        val id = rawTvgId
                            ?: "${playlistId}_${channels.size}_${sanitizedUrl.hashCode()}"

                        channels.add(
                            Channel(
                                id = id,
                                name = displayName,
                                streamUrl = sanitizedUrl,
                                logoUrl = logo,
                                group = group,
                                language = lang,
                                playlistId = playlistId,
                                playlistName = playlistName,
                                userAgent = finalUa,
                                referrer = finalRef,
                                tvgId = rawTvgId,
                                servers = listOf(
                                    StreamServer(
                                        url = sanitizedUrl,
                                        userAgent = finalUa,
                                        referrer = finalRef,
                                        playlistId = playlistId,
                                        playlistName = playlistName,
                                        label = serverLabel
                                    )
                                )
                            )
                        )
                    }
                    // Reset pending entry state after consuming URL
                    pendingName = null
                    pendingAttrs = emptyMap()
                    pendingUserAgent = null
                    pendingReferrer = null
                    pendingExtGrp = null
                }
            }
        }
        return channels
    }

    /**
     * Finds the comma separating #EXTINF attributes from the channel display name,
     * ignoring commas that appear inside quoted attribute values.
     */
    private fun findDisplayNameComma(info: String): Int {
        var inDoubleQuotes = false
        var inSingleQuotes = false
        for (i in info.indices) {
            when (val ch = info[i]) {
                '"' -> if (!inSingleQuotes) inDoubleQuotes = !inDoubleQuotes
                '\'' -> if (!inDoubleQuotes) inSingleQuotes = !inSingleQuotes
                ',' -> if (!inDoubleQuotes && !inSingleQuotes) return i
            }
        }
        return -1
    }

    private fun parsePipeOptions(rawUrl: String): Triple<String, String?, String?> {
        val pipeIdx = rawUrl.indexOf('|')
        if (pipeIdx < 0) return Triple(rawUrl, null, null)

        val url = rawUrl.substring(0, pipeIdx).trim()
        val params = rawUrl.substring(pipeIdx + 1)
        var userAgent: String? = null
        var referrer: String? = null
        for (pair in params.split('&')) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx <= 0) continue
            val key = pair.substring(0, eqIdx).trim().lowercase()
            val value = pair.substring(eqIdx + 1).trim()
            when (key) {
                "user-agent" -> userAgent = value.takeIf { it.isNotBlank() }
                "referer", "referrer" -> referrer = value.takeIf { it.isNotBlank() }
            }
        }
        return Triple(url, userAgent, referrer)
    }
}
