package com.openstream.tv

import com.openstream.tv.model.Channel
import com.openstream.tv.model.StreamServer
import com.openstream.tv.player.FailoverController
import com.openstream.tv.player.FailoverDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FailoverControllerTest {

    private fun multiServerChannel(count: Int, id: String = "ch_test"): Channel {
        val servers = (1..count).map { idx ->
            StreamServer(
                url = "https://s$idx.example.com/live.m3u8",
                playlistId = "p$idx",
                playlistName = "Server Feed $idx"
            )
        }
        return Channel(
            id = id,
            name = "Test Live",
            streamUrl = servers.first().url,
            servers = servers
        )
    }

    @Test
    fun advancesCircularlyThroughAllServersThenStopsWithAllFailed() {
        val controller = FailoverController()
        val channel = multiServerChannel(3)

        val start = controller.startChannel(channel) as FailoverDecision.TryServer
        assertEquals(0, start.serverIndex)
        assertEquals(3, start.totalServers)

        val step2 = controller.onServerFailed("HTTP 404") as FailoverDecision.TryServer
        assertEquals(1, step2.serverIndex)
        assertTrue(step2.isFailover)
        assertEquals("Trying backup server 2 of 3...", step2.statusMessage)

        val step3 = controller.onServerFailed("Timeout") as FailoverDecision.TryServer
        assertEquals(2, step3.serverIndex)
        assertTrue(step3.isFailover)
        assertEquals("Trying backup server 3 of 3...", step3.statusMessage)

        val done = controller.onServerFailed("Malformed") as FailoverDecision.AllFailed
        assertEquals(3, done.totalAttempted)
        assertEquals(3, done.totalServers)
        assertTrue(done.message.contains("All available servers failed"))
    }

    @Test
    fun capsAutomaticFailoverAttemptsAtFiveServers() {
        val controller = FailoverController()
        val channel = multiServerChannel(7)

        controller.startChannel(channel)
        repeat(4) {
            val next = controller.onServerFailed("Offline")
            assertTrue("Expected TryServer on failure #${it + 1}", next is FailoverDecision.TryServer)
        }

        val exhausted = controller.onServerFailed("Offline") as FailoverDecision.AllFailed
        assertEquals(5, exhausted.totalAttempted)
        assertEquals(7, exhausted.totalServers)
    }

    @Test
    fun remembersWorkingServerForCurrentSessionAndWrapsOnFailure() {
        val controller = FailoverController()
        val channel = multiServerChannel(3)

        controller.startChannel(channel)
        controller.onServerFailed("Down")
        val second = controller.onServerFailed("Down") as FailoverDecision.TryServer
        assertEquals(2, second.serverIndex)
        controller.onPlaybackSucceeded()
        assertEquals("https://s3.example.com/live.m3u8", controller.preferredServerUrl(channel.id))

        controller.clear()
        assertNull(controller.currentState())

        val reopened = controller.startChannel(channel) as FailoverDecision.TryServer
        assertEquals(2, reopened.serverIndex)

        val wrapped = controller.onServerFailed("Stalled") as FailoverDecision.TryServer
        assertEquals(0, wrapped.serverIndex)
    }

    @Test
    fun retryFromStartResetsAttemptListToPrimaryServer() {
        val controller = FailoverController()
        val channel = multiServerChannel(2)

        controller.startChannel(channel)
        controller.onServerFailed("Err 1")
        assertTrue(controller.onServerFailed("Err 2") is FailoverDecision.AllFailed)

        val retry = controller.retryFromStart() as FailoverDecision.TryServer
        assertEquals(0, retry.serverIndex)
        assertEquals(1, controller.currentState()?.attemptCount)
    }

    @Test
    fun manualServerSelectionResetsAttemptsAndContinuesFailoverCircularly() {
        val controller = FailoverController()
        val channel = multiServerChannel(3)

        controller.startChannel(channel)
        val manual = controller.selectManualServer(2) as FailoverDecision.TryServer
        assertEquals(2, manual.serverIndex)
        assertEquals(setOf(2), controller.currentState()?.attemptedIndices)
        assertEquals(1, controller.currentState()?.attemptCount)

        val nextAfterManualFailure = controller.onServerFailed("Lagging") as FailoverDecision.TryServer
        assertEquals(0, nextAfterManualFailure.serverIndex)
        assertTrue(nextAfterManualFailure.isFailover)

        val lastUntried = controller.onServerFailed("Offline") as FailoverDecision.TryServer
        assertEquals(1, lastUntried.serverIndex)

        assertTrue(controller.onServerFailed("Offline") is FailoverDecision.AllFailed)
    }
}
