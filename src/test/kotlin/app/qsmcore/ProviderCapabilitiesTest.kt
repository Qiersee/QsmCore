package app.qsmcore

import app.qsmcore.catalog.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProviderCapabilitiesTest {
    private val legacy = object : MusicProvider {
        override val id = "legacy"
        override suspend fun search(query: String) = emptyList<Track>()
        override suspend fun resolve(id: String) = AudioResource("file:///example.wav")
    }

    @Test fun undeclaredIsNotSearchOnly() = runTest {
        val core = QsmCore(listOf(legacy))
        assertNull(core.capabilities("legacy"))
        assertEquals("file:///example.wav", core.resolve(MediaId("legacy", "1")).uri)
    }

    @Test fun searchOnlyHasExplicitEmptySet() = runTest {
        val provider = object : DescribedMusicProvider {
            override val id = "index"
            override val capabilities = emptySet<ProviderCapability>()
            override suspend fun search(query: String) = listOf(Track(MediaId(id, "1"), query))
        }
        val core = QsmCore(listOf(provider))
        assertEquals(emptySet<ProviderCapability>(), core.capabilities("index"))
        val hit = core.search("demo").hits.single()
        val error = runCatching { core.resolve(hit.primary.key) }.exceptionOrNull()
        assertEquals(Failure.Unsupported, (error as ProviderException).failure)
    }

    @Test fun unknownProviderIsAnError() {
        val error = assertThrows(ProviderException::class.java) {
            QsmCore(listOf(legacy)).capabilities("missing")
        }
        assertEquals(Failure.UnknownProvider, error.failure)
    }

    @Test fun callersCannotChangeLibraryCapabilities() {
        val core = QsmCore(listOf(LibraryProvider("home", emptyList())))
        val expected = ProviderCapability.entries.toSet()
        val copy = core.capabilities("home")!!
        assertEquals(expected, copy)
        runCatching { (copy as MutableSet).clear() }
        assertEquals(expected, core.capabilities("home"))
    }
}
