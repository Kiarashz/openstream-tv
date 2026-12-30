package com.openstream.tv.player

import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer

data class FailoverState(
    val channelId: String,
    val servers: List<StreamServer>,
    val activeServerIndex: Int,
    val attemptedIndices: Set<Int>,
    val attemptCount: Int,
    val isFailingOver: Boolean,
    val failoverMessage: String?,
    val exhausted: Boolean,
    val lastErrorReason: String?
)

sealed class FailoverDecision {
    data class TryServer(
        val server: StreamServer,
        val serverIndex: Int,
        val totalServers: Int,
        val isFailover: Boolean,
        val statusMessage: String?
    ) : FailoverDecision()

    data class AllFailed(
        val message: String,
        val totalAttempted: Int,
        val totalServers: Int
    ) : FailoverDecision()
}

/**
 * Pure-Kotlin deterministic state machine coordinating multi-server backup failover
 * and ephemeral session-scoped preferred server memory.
 */
class FailoverController(
    private val maxAutoAttempts: Int = MAX_AUTO_FAILOVER_ATTEMPTS
) {
    private var state: FailoverState? = null
    private val preferredServerUrlByChannelId = HashMap<String, String>()

    fun startChannel(channel: Channel, preferredIndex: Int? = null): FailoverDecision {
        val servers = channel.servers.ifEmpty {
            listOf(
                StreamServer(
                    url = channel.streamUrl,
                    userAgent = channel.userAgent,
                    referrer = channel.referrer,
                    playlistId = channel.playlistId,
                    playlistName = channel.playlistName
                )
            )
        }

        val startIndex = when {
            preferredIndex != null && preferredIndex in servers.indices -> preferredIndex
            else -> {
                val rememberedUrl = preferredServerUrlByChannelId[channel.id]
                val rememberedIdx = rememberedUrl?.let { url ->
                    servers.indexOfFirst { it.url == url }
                } ?: -1
                if (rememberedIdx >= 0) rememberedIdx else 0
            }
        }

        val newState = FailoverState(
            channelId = channel.id,
            servers = servers,
            activeServerIndex = startIndex,
            attemptedIndices = setOf(startIndex),
            attemptCount = 1,
            isFailingOver = false,
            failoverMessage = null,
            exhausted = false,
            lastErrorReason = null
        )
        state = newState

        return FailoverDecision.TryServer(
            server = servers[startIndex],
            serverIndex = startIndex,
            totalServers = servers.size,
            isFailover = false,
            statusMessage = null
        )
    }

    fun selectManualServer(serverIndex: Int): FailoverDecision? {
        val current = state ?: return null
        if (serverIndex !in current.servers.indices) return null

        val updated = current.copy(
            activeServerIndex = serverIndex,
            attemptedIndices = setOf(serverIndex),
            attemptCount = 1,
            isFailingOver = false,
            failoverMessage = null,
            exhausted = false,
            lastErrorReason = null
        )
        state = updated

        return FailoverDecision.TryServer(
            server = updated.servers[serverIndex],
            serverIndex = serverIndex,
            totalServers = updated.servers.size,
            isFailover = false,
            statusMessage = null
        )
    }

    fun onServerFailed(reason: String): FailoverDecision {
        val current = state ?: return FailoverDecision.AllFailed(
            message = reason,
            totalAttempted = 1,
            totalServers = 1
        )

        val total = current.servers.size
        val limit = minOf(total, maxAutoAttempts.coerceAtLeast(1))

        val nextIndex = if (current.attemptCount < limit) {
            findNextUntriedIndex(current.activeServerIndex, total, current.attemptedIndices)
        } else {
            null
        }

        if (nextIndex == null) {
            val exhaustedMessage = if (total > 1) {
                "All available servers failed (${current.attemptCount}/$total tried). $reason"
            } else {
                reason
            }
            state = current.copy(
                isFailingOver = false,
                failoverMessage = null,
                exhausted = true,
                lastErrorReason = reason
            )
            return FailoverDecision.AllFailed(
                message = exhaustedMessage,
                totalAttempted = current.attemptCount,
                totalServers = total
            )
        }

        val status = "Trying backup server ${nextIndex + 1} of $total..."
        val updated = current.copy(
            activeServerIndex = nextIndex,
            attemptedIndices = current.attemptedIndices + nextIndex,
            attemptCount = current.attemptCount + 1,
            isFailingOver = true,
            failoverMessage = status,
            exhausted = false,
            lastErrorReason = reason
        )
        state = updated

        return FailoverDecision.TryServer(
            server = updated.servers[nextIndex],
            serverIndex = nextIndex,
            totalServers = total,
            isFailover = true,
            statusMessage = status
        )
    }

    fun onPlaybackSucceeded() {
        val current = state ?: return
        val workingServer = current.servers.getOrNull(current.activeServerIndex) ?: return
        preferredServerUrlByChannelId[current.channelId] = workingServer.url
        state = current.copy(
            isFailingOver = false,
            failoverMessage = null,
            exhausted = false,
            lastErrorReason = null
        )
    }

    fun retryFromStart(): FailoverDecision? {
        val current = state ?: return null
        if (current.servers.isEmpty()) return null

        val updated = current.copy(
            activeServerIndex = 0,
            attemptedIndices = setOf(0),
            attemptCount = 1,
            isFailingOver = false,
            failoverMessage = null,
            exhausted = false,
            lastErrorReason = null
        )
        state = updated

        return FailoverDecision.TryServer(
            server = updated.servers[0],
            serverIndex = 0,
            totalServers = updated.servers.size,
            isFailover = false,
            statusMessage = null
        )
    }

    fun clear() {
        state = null
    }

    fun currentState(): FailoverState? = state

    fun preferredServerUrl(channelId: String): String? =
        preferredServerUrlByChannelId[channelId]

    private fun findNextUntriedIndex(
        activeIndex: Int,
        total: Int,
        attempted: Set<Int>
    ): Int? {
        for (offset in 1 until total) {
            val candidate = (activeIndex + offset) % total
            if (candidate !in attempted) return candidate
        }
        return null
    }

    companion object {
        const val DEFAULT_UNRESPONSIVE_TIMEOUT_MS = 10_000L
        const val MAX_AUTO_FAILOVER_ATTEMPTS = 5
    }
}
