package com.openstream.tv.data

import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer
import java.util.Locale

/**
 * Pure-Kotlin broadcaster channel grouper that consolidates backup server URLs
 * into a single canonical [Channel] entry with ordered, deduplicated [StreamServer]s.
 */
object ChannelGrouper {

    private val TVG_ID_QUALITY_SUFFIX_REGEX = Regex(
        """@(?:2160p|1440p|1080p|720p|576p|480p|360p|240p|4k|uhd|fhd|hd|sd)$""",
        RegexOption.IGNORE_CASE
    )
    private val BRACKETED_TAG_REGEX = Regex("""\[[^\]]*]""")
    private val PAREN_QUALITY_OR_MIRROR_REGEX = Regex(
        """\(\s*(?:2160p|1440p|1080p|720p|576p|480p|360p|240p|4k|uhd|fhd|hd|sd|backup|alt|mirror|geo-?blocked|not\s*24/7|server\s*\d+)\s*\)""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_TOKEN_REGEX = Regex(
        """(?:^|[\s\-|:]+)(?:2160p|1440p|1080p|720p|576p|480p|360p|240p|4k|uhd|fhd|hd|sd|backup|alt|mirror|server\s*\d+)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val TRAILING_SEPARATOR_REGEX = Regex("""[\s\-|:]+$""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun groupChannels(rawChannels: List<Channel>): List<Channel> {
        if (rawChannels.isEmpty()) return emptyList()

        val groups = mutableListOf<ChannelAccumulator>()
        val byNormalizedTvgId = HashMap<String, ChannelAccumulator>()
        val byNormalizedName = HashMap<String, MutableList<ChannelAccumulator>>()

        for (entry in rawChannels) {
            val normTvgId = normalizeTvgId(entry.tvgId)
            val normName = normalizeName(entry.name)

            val matched: ChannelAccumulator? = when {
                normTvgId != null -> {
                    byNormalizedTvgId[normTvgId]
                        ?: byNormalizedName[normName]?.firstOrNull { it.normalizedTvgId == null }
                }
                else -> {
                    byNormalizedName[normName]?.singleOrNull()
                }
            }

            if (matched != null) {
                if (matched.normalizedTvgId == null && normTvgId != null) {
                    matched.normalizedTvgId = normTvgId
                    matched.rawTvgId = entry.tvgId?.trim()
                    byNormalizedTvgId[normTvgId] = matched
                }
                matched.merge(entry)
            } else {
                val acc = ChannelAccumulator(
                    primary = entry,
                    normalizedTvgId = normTvgId,
                    rawTvgId = entry.tvgId?.trim()?.takeIf { it.isNotBlank() },
                    normalizedName = normName
                )
                groups.add(acc)
                if (normTvgId != null) {
                    byNormalizedTvgId[normTvgId] = acc
                }
                byNormalizedName.getOrPut(normName) { mutableListOf() }.add(acc)
            }
        }

        val usedIds = HashSet<String>(groups.size)
        return groups.mapIndexed { index, acc ->
            val baseId = acc.rawTvgId
                ?.takeIf { it.isNotBlank() }
                ?.let { "ch_${normalizeTvgId(it) ?: it}" }
                ?: "ch_${acc.normalizedName.ifBlank { "channel" }}_${acc.primaryUrl.hashCode() and Int.MAX_VALUE}"
            val uniqueId = makeUniqueId(baseId, index, usedIds)
            acc.toChannel(uniqueId)
        }
    }

    internal fun normalizeTvgId(rawTvgId: String?): String? {
        val trimmed = rawTvgId?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val stripped = TVG_ID_QUALITY_SUFFIX_REGEX.replace(trimmed, "")
        return stripped.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }
    }

    internal fun normalizeName(rawName: String): String {
        var result = rawName
        result = BRACKETED_TAG_REGEX.replace(result, " ")
        result = PAREN_QUALITY_OR_MIRROR_REGEX.replace(result, " ")
        result = result.trim()

        while (true) {
            val cleaned = TRAILING_SEPARATOR_REGEX.replace(result, "").trim()
            val match = TRAILING_TOKEN_REGEX.find(cleaned)
            if (match == null || match.range.first == 0) {
                result = cleaned
                break
            }
            result = cleaned.substring(0, match.range.first).trim()
        }

        result = TRAILING_SEPARATOR_REGEX.replace(result, "")
        result = MULTI_SPACE_REGEX.replace(result, " ").trim().lowercase(Locale.ROOT)
        return result.ifBlank { rawName.trim().lowercase(Locale.ROOT) }
    }

    private fun makeUniqueId(baseId: String, index: Int, usedIds: MutableSet<String>): String {
        if (usedIds.add(baseId)) return baseId
        var suffix = 2
        while (true) {
            val candidate = "${baseId}_$suffix"
            if (usedIds.add(candidate)) return candidate
            suffix++
        }
    }

    private class ChannelAccumulator(
        primary: Channel,
        var normalizedTvgId: String?,
        var rawTvgId: String?,
        val normalizedName: String
    ) {
        private var displayName: String = cleanDisplayName(primary.name)
        private var logoUrl: String? = primary.logoUrl
        private var group: String = primary.group
        private var language: String? = primary.language
        private val primaryPlaylistId: String = primary.playlistId
        private val primaryPlaylistName: String = primary.playlistName
        private val serversByUrl = LinkedHashMap<String, StreamServer>()

        val primaryUrl: String
            get() = serversByUrl.keys.first()

        init {
            addServersFrom(primary)
        }

        fun merge(other: Channel) {
            if (logoUrl == null && other.logoUrl != null) {
                logoUrl = other.logoUrl
            }
            if ((group.isBlank() || group.equals("General", ignoreCase = true)) &&
                other.group.isNotBlank() && !other.group.equals("General", ignoreCase = true)
            ) {
                group = other.group
            }
            if (language.isNullOrBlank() && !other.language.isNullOrBlank()) {
                language = other.language
            }
            val cleanedOtherName = cleanDisplayName(other.name)
            if (displayName.isBlank() && cleanedOtherName.isNotBlank()) {
                displayName = cleanedOtherName
            }
            addServersFrom(other)
        }

        fun toChannel(id: String): Channel {
            val orderedServers = StreamFallbackExpander.expandServers(serversByUrl.values.toList())
            val primaryServer = orderedServers.first()
            return Channel(
                id = id,
                name = displayName.ifBlank { primaryServer.playlistName.ifBlank { "Live Channel" } },
                streamUrl = primaryServer.url,
                logoUrl = logoUrl,
                group = group.ifBlank { "General" },
                language = language,
                playlistId = primaryPlaylistId,
                playlistName = primaryPlaylistName,
                userAgent = primaryServer.userAgent,
                referrer = primaryServer.referrer,
                tvgId = rawTvgId,
                servers = orderedServers
            )
        }

        private fun addServersFrom(channel: Channel) {
            val list = channel.servers.ifEmpty {
                listOf(
                    StreamServer(
                        url = channel.streamUrl,
                        userAgent = channel.userAgent,
                        referrer = channel.referrer,
                        playlistId = channel.playlistId,
                        playlistName = channel.playlistName,
                        label = UrlHeaderSanitizer.extractServerLabel(channel.name, channel.group)
                    )
                )
            }
            for (srv in list) {
                val key = srv.url.trim()
                val existing = serversByUrl[key]
                if (existing == null) {
                    serversByUrl[key] = srv.copy(url = key)
                } else {
                    // Merge missing per-server metadata when deduplicating identical URLs
                    serversByUrl[key] = existing.copy(
                        userAgent = existing.userAgent ?: srv.userAgent,
                        referrer = existing.referrer ?: srv.referrer,
                        label = existing.label ?: srv.label
                    )
                }
            }
        }

        private fun cleanDisplayName(raw: String): String {
            var cleaned = BRACKETED_TAG_REGEX.replace(raw, " ")
            cleaned = PAREN_QUALITY_OR_MIRROR_REGEX.replace(cleaned, " ")
            cleaned = MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
            cleaned = TRAILING_SEPARATOR_REGEX.replace(cleaned, "").trim()
            return cleaned.ifBlank { raw.trim() }
        }
    }
}
