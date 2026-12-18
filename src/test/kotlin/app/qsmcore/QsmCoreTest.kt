package app.qsmcore

import app.qsmcore.catalog.*
import app.qsmcore.lyrics.LyricsParser
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class QsmCoreTest {
    private val song = Track(MediaId("local", "1:a/b#c"), "灯火", listOf(Artist("Blue", "b")), 12500, "夜", "night")
    private val text = LyricsParser.parse("[00:01]Light")
    private val file = AudioResource("file:///example.wav")
    private val entry = LibraryEntry(song, file, text)
    private val mix = Playlist(MediaId("local", "set"), "Mix", listOf(song, song))
    private val local = LibraryProvider("local", listOf(entry), listOf(mix))

    @Test fun lookupAndSearchFromSmallLibrary() = runTest {
        val core = QsmCore(listOf(local))
        assertEquals(song.key, MediaId.parse(song.key.toString()))
        assertEquals(song, core.track(song.key))
        assertEquals(song, core.search(" blue  灯火 ").hits.single().primary)
        assertTrue(core.search(" ").hits.isEmpty())
        assertEquals(text, core.lyrics(song.key))
        assertSame(file, core.resolve(song.key))
        assertEquals("夜", core.album(MediaId("local", "night")).title)
        assertEquals("Blue", core.artist(MediaId("local", "b")).name)
        assertEquals(mix, core.playlist(mix.key))
        assertEquals(listOf("local"), core.sources)
    }

    @Test fun libraryQueriesIncludeEditionNamesAndKeepSameSourceDuplicates() = runTest {
        val live = song.copy(key = MediaId("local", "2"), title = "灯火（Live）")
        val core = QsmCore(listOf(LibraryProvider("local", listOf(entry, entry.copy(track = live)))))
        assertEquals(live, core.search(" 灯火 （ＬＩＶＥ）  blue ").hits.single().primary)
        assertEquals(live, core.search("live").hits.single().primary)
        assertEquals(listOf(song, live), core.search("灯火").hits.map { it.primary })
        assertTrue(core.search("火B").hits.isEmpty())
    }

    @Test fun providerNamespacesAndPrioritiesAreIndependent() = runTest {
        val second = song.copy(key = MediaId("other", song.key.id))
        val other = LibraryProvider("other", listOf(LibraryEntry(second, AudioResource("file:///b.wav"))))
        val core = QsmCore(listOf(local, other), cacheEntries = 2)
        val hit = core.search("灯火", priority = listOf("other")).hits.single()
        assertEquals(second, hit.primary)
        assertEquals(listOf(song), hit.alternatives)
        assertEquals(song, core.track(song.key))
        assertEquals(second, core.track(second.key))
        assertEquals(song, core.track(song.key))
        assertTrue(core.search("灯火", listOf("local")).hits.single().alternatives.isEmpty())
    }

    @Test fun aFailedProviderDoesNotHideHealthyResults() = runTest {
        val blocked = object : MusicProvider {
            override val id = "blocked"
            override suspend fun search(query: String): List<Track> = throw ProviderException(Failure.SignInRequired)
        }
        val slow = object : MusicProvider {
            override val id = "slow"
            override suspend fun search(query: String): List<Track> = awaitCancellation()
        }
        val broken = object : MusicProvider {
            override val id = "broken"
            override suspend fun search(query: String): List<Track> = error("private provider details")
        }
        val core = QsmCore(listOf(blocked, slow, local, broken))
        val result = core.search("blue", sources = core.sources + "absent")
        assertEquals(song, result.hits.single().primary)
        assertEquals(mapOf(
            "slow" to Failure.Timeout,
            "blocked" to Failure.SignInRequired,
            "absent" to Failure.UnknownProvider,
            "broken" to Failure.Unavailable,
        ), result.failures)
        assertFalse(result.toString().contains("private provider details"))
        expect(Failure.Unsupported) { core.track(MediaId("blocked", "a")) }
        expect(Failure.UnknownProvider) { core.track(MediaId("absent", "a")) }
        expect(Failure.NotFound) { core.track(MediaId("local", "absent")) }
    }

    @Test fun wrongProviderCannotInjectResults() = runTest {
        val wrong = object : MusicProvider {
            override val id = "wrong"
            override suspend fun search(query: String) = listOf(song)
            override suspend fun track(id: String) = song
        }
        val core = QsmCore(listOf(wrong))
        val results = core.search("a")
        assertTrue(results.hits.isEmpty())
        assertEquals(Failure.InvalidResponse, results.failures["wrong"])
        expect(Failure.InvalidResponse) { core.track(MediaId("wrong", "1")) }
    }

    @Test fun metadataIsOptionalAndUrisAreAlwaysFresh() = runTest {
        var calls = 0
        var resolves = 0
        val counting = object : MusicProvider by local {
            override suspend fun track(id: String): Track { calls++; return song }
            override suspend fun resolve(id: String) = AudioResource("https://example.invalid/?private=" + ++resolves)
        }
        val core = QsmCore(listOf(counting), cacheEntries = 1)
        repeat(2) {
            core.track(song.key)
            assertFalse(core.resolve(song.key).toString().contains("private"))
        }
        assertEquals(1, calls)
        assertEquals(2, resolves)
        core.clearCache()
        core.track(song.key)
        assertEquals(2, calls)
        val uncached = QsmCore(listOf(counting))
        repeat(2) { uncached.track(song.key) }
        assertEquals(4, calls)
    }

    @Test fun malformedAndDuplicateIdsAreRejected() {
        listOf("no-prefix", "bad provider:a", "local:", ":a", "UPPER:one").forEach { value ->
            assertThrows(IllegalArgumentException::class.java) { MediaId.parse(value) }
        }
        assertThrows(IllegalArgumentException::class.java) { QsmCore(listOf(local, local)) }
        assertThrows(IllegalArgumentException::class.java) { LibraryProvider("local", listOf(entry, entry)) }
        assertThrows(IllegalArgumentException::class.java) { LibraryProvider("unknown", listOf(entry)) }
    }

    private suspend fun expect(expected: Failure, action: suspend () -> Unit) {
        try { action(); fail("Expected $expected") }
        catch (error: ProviderException) { assertEquals(expected, error.failure) }
    }
}
