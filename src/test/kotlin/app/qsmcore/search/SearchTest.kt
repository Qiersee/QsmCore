package app.qsmcore.search

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchTest {
    private data class Item(val source: String, val name: String, val length: Long, val artist: String = "Alice") {
        fun recording() = Recording(name, listOf(artist), length)
    }

    @Test fun onlyCrossSourceMatchesCollapseAndHostObjectsSurvive() {
        val first = Item("a", "Hello (edit)", 9000)
        val second = Item("b", "Ｈｅｌｌｏ!", 10000, "alice")
        val third = first.copy(name = "HELLO")
        val other = second.copy(name = "No")
        val hits = mergeRecordings(listOf(listOf(first, third), emptyList(), listOf(second, other)),
            listOf("b", "a"), Item::source, Item::recording)
        assertEquals(listOf(second, third, other), hits.map { it.primary })
        assertSame(first, hits.first().alternatives.single())
        assertSame(second, hits.first().primary)
    }

    @Test fun variantsNeedAnArtistAndUseStrictDurationThreshold() {
        val song = Recording("A", listOf("B", "C"), 10000)
        assertTrue(song.matches(Recording("a", listOf("C"), 0)))
        assertFalse(song.matches(song.copy(durationMs = 15000)))
        assertTrue(song.matches(song.copy(durationMs = 14999)))
        assertFalse(song.matches(song.copy(artists = listOf("D"))))
        assertFalse(Recording("A", listOf("")).matches(Recording("A", listOf(""))))
        assertFalse(song.matches(song.copy(title = "A - Live")))
        assertEquals("A", cleanTitle("A - Live 2025"))
    }

    @Test fun timeoutsAndFailuresKeepPeersAndSourceOrder() = runTest {
        val calls = mutableListOf<String>()
        val results = querySources(listOf("slow", "fast", "slow", "error", "timeout"), timeoutMs = { 100 }) {
            calls += it
            when (it) {
                "error" -> throw IOException()
                "timeout" -> awaitCancellation()
                "slow" -> delay(50)
            }
            listOf(it)
        }
        assertEquals(4, calls.size)
        assertEquals(listOf("slow", "fast"), results.values.keys.toList())
        assertEquals(listOf("fast"), results.values["fast"])
        assertTrue(results.failures["error"] is IOException)
        assertTrue(results.failures["timeout"] is SourceTimeoutException)
        assertEquals(100L, testScheduler.currentTime)
    }

    @Test fun limitsActiveProvidersAndDoesNotChargeWaitingTime() = runTest {
        val results = querySources(1..6, concurrency = 2, timeoutMs = { 11 }) {
            delay(10)
            listOf(it)
        }
        assertEquals(30L, testScheduler.currentTime)
        assertEquals(6, results.values.size)
    }

    @Test fun cancellingParentCancelsRequests() = runTest {
        var completed = false
        var cancelled = 0
        val job = launch {
            querySources<String, String>(listOf("one", "two")) {
                try { awaitCancellation() } finally { cancelled++ }
            }
            completed = true
        }
        testScheduler.runCurrent()
        job.cancel()
        job.join()
        assertFalse(completed)
        assertEquals(2, cancelled)
    }

    @Test fun providerDeadlinesRemainLocalButParentDeadlinesCancelEverything() = runTest {
        val pages = querySources(1..2) { source ->
            if (source == 1) withTimeout(5) { delay(10) }
            listOf(source)
        }
        assertEquals(listOf(2), pages.values[2])
        assertTrue(pages.failures[1] is kotlinx.coroutines.TimeoutCancellationException)
        val result = withTimeoutOrNull(5) {
            querySources<Int, Int>(1..2) { delay(10); listOf(it) }
        }
        assertNull(result)
    }

    @Test fun cancellationAndFatalErrorsAreNotSearchFailures() = runTest {
        try {
            querySources<Int, String>(1..1) { throw CancellationException() }
            fail()
        } catch (_: CancellationException) { }
        val fatal = AssertionError("fatal")
        try {
            querySources<Int, String>(1..1) { throw fatal }
            fail()
        } catch (e: AssertionError) {
            // Coroutine stack trace recovery may copy an exception across a suspension.
            assertEquals(fatal.message, e.message)
        }
    }
}
