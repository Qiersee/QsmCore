package app.qsmcore.playback

import java.io.IOException
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class QueuePlayerTest {
    private class Output : AudioOutput<String> {
        override var positionMs = 0L
        var token = 0L
        var playing = false
        var refuseStop = false
        val log = mutableListOf<String>()
        override fun start(item: String, positionMs: Long, token: Long) {
            check(!playing)
            if (item == "bad") throw IOException()
            playing = true
            this.positionMs = positionMs
            this.token = token
            log += "start $item@$positionMs"
        }
        override fun pause() { check(playing); playing = false; log += "pause" }
        override fun resume() { check(!playing); playing = true; log += "resume" }
        override fun seekTo(positionMs: Long) { this.positionMs = positionMs; log += "seek $positionMs" }
        override fun stop() {
            if (refuseStop) throw IOException("Busy")
            playing = false
            log += "stop"
        }
    }

    private val output = Output()
    private val player = QueuePlayer(output, Random(123))
    private val playlist = listOf("a", "b", "c")

    @Test fun restoreIsSilentAndCommandsDoNotRepeat() {
        player.load(playlist, 1, 123, autoplay = false)
        assertTrue(output.log.isEmpty())
        assertEquals(123L, player.positionMs)
        player.seekTo(234)
        repeat(2) { player.play() }
        repeat(2) { player.pause() }
        player.seekTo(-2)
        player.play()
        player.next()
        assertEquals(listOf("start b@234", "pause", "seek 0", "resume", "stop", "start c@0"), output.log)
    }

    @Test fun switchKeepsPositionAndLateEventsDoNotSkipSongs() {
        player.load(playlist)
        val oldToken = output.token
        output.positionMs = 6000
        player.replaceCurrent("other")
        player.onEnded(oldToken)
        assertEquals(0, player.currentIndex)
        assertEquals("start other@6000", output.log.last())
        player.pause()
        player.reload()
        assertFalse(player.playWhenReady)
        player.play()
        assertEquals("start other@6000", output.log.last())
    }

    @Test fun completionHonorsRepeatButManualNextStillAdvances() {
        player.load(playlist)
        player.repeatMode = RepeatMode.One
        val token = output.token
        player.onEnded(token)
        assertNotEquals(token, output.token)
        assertEquals(0, player.currentIndex)
        player.next()
        assertEquals(1, player.currentIndex)
        player.next()
        player.cycleRepeat()
        assertEquals(RepeatMode.Off, player.repeatMode)
        player.onEnded(output.token)
        assertFalse(player.playWhenReady)
        assertEquals(2, player.currentIndex)
        player.play()
        player.cycleRepeat()
        player.onEnded(output.token)
        assertEquals(0, player.currentIndex)
        player.previous()
        assertEquals(2, player.currentIndex)
    }

    @Test fun queueEditsPreserveSelectedOccurrence() {
        player.enqueue(listOf("a", "a", "b"))
        player.playAt(1)
        val token = output.token
        player.move(1, 2)
        player.removeAt(0)
        assertEquals(listOf("b", "a"), player.items)
        assertEquals(1, player.currentIndex)
        assertEquals(token, output.token)
        player.enqueue(listOf("c"), next = true)
        player.removeAt(1)
        assertEquals("start c@0", output.log.last())
        player.removeAt(1)
        assertFalse(player.playWhenReady)
        player.removeAt(0)
        assertEquals(-1, player.currentIndex)
    }

    @Test fun shuffleVisitsEveryItemAndHonorsPlayNext() {
        player.shuffle = true
        player.load(playlist, 1)
        player.enqueue(listOf("now"), next = true)
        player.next()
        assertEquals("now", player.items[player.currentIndex])
        repeat(3) { player.onEnded(output.token) }
        assertFalse(player.playWhenReady)
        assertEquals(setOf("start a@0", "start b@0", "start c@0", "start now@0"),
            output.log.filter { it.startsWith("start") }.toSet())
    }

    @Test fun invalidIndicesDoNotInterruptPlaybackAndFailedLoadsCanBeSkipped() {
        player.load(playlist)
        assertThrows(IllegalArgumentException::class.java) { player.load(playlist, 3) }
        assertThrows(IllegalArgumentException::class.java) { player.move(0, 3) }
        assertTrue(output.playing)
        assertThrows(IOException::class.java) { player.load(listOf("bad", "ok")) }
        assertFalse(player.playWhenReady)
        player.playAt(1)
        assertTrue(output.playing)
        player.clear()
        assertFalse(output.playing)
    }

    @Test fun failedStopLeavesQueueAndCurrentOccurrenceIntactForRetry() {
        val songs = listOf("a", "a", "c")
        player.load(songs, startIndex = 1, positionMs = 500)
        output.refuseStop = true
        assertThrows(IOException::class.java) { player.removeAt(1) }
        assertThrows(IOException::class.java) { player.replaceCurrent("b") }
        assertThrows(IOException::class.java) { player.clear() }
        assertEquals(songs, player.items)
        assertEquals(1, player.currentIndex)
        assertTrue(player.playWhenReady)
        output.refuseStop = false
        player.replaceCurrent("b")
        assertEquals(listOf("a", "b", "c"), player.items)
        assertEquals(500L, player.positionMs)
        player.removeAt(1)
        assertEquals(listOf("a", "c"), player.items)
        assertEquals("start c@0", output.log.last())
    }

    @Test fun filterPreservesDuplicateIndexAndRoundRobinOrder() {
        val selection = selectQueue(listOf("x", "a", "b", "a"), 3) { it != "x" }!!
        assertEquals(2, selection.index)
        assertEquals(listOf("a", "b", "a"), selection.items)
        assertNull(selectQueue(playlist, 1) { false })
        assertEquals(listOf(1, 2, 3, 4), interleave(listOf(listOf(1, 3, 4), emptyList(), listOf(2))).toList())
    }
}
