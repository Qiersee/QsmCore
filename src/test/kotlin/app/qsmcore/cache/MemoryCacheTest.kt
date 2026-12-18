package app.qsmcore.cache

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class MemoryCacheTest {
    @Test fun evictionFollowsReadsAndExpiryDoesNotSlide() {
        var clock = 10L
        val cache = MemoryCache<String, Int>(2, 100) { clock }
        cache["a"] = 1
        cache["b"] = 2
        clock = 60
        assertEquals(1, cache["a"])
        cache["c"] = 3
        assertNull(cache["b"])
        clock = 110
        assertNull(cache["a"])
        assertEquals(3, cache["c"])
    }

    @Test fun clearingDuringFetchDoesNotRestoreOldValues() = runTest {
        val cache = MemoryCache<String, Int>(1, 100)
        val gate = CompletableDeferred<Int>()
        val result = async { cache.getOrLoad("x") { gate.await() } }
        testScheduler.runCurrent()
        cache.clear()
        gate.complete(1)
        assertEquals(1, result.await())
        assertNull(cache["x"])
    }

    @Test fun newerWriteSurvivesDelayedFetch() = runTest {
        val cache = MemoryCache<String, Int>(1, 60000)
        cache.getOrLoad("x") {
            cache["x"] = 2
            1
        }
        assertEquals(2, cache["x"])
    }
}
