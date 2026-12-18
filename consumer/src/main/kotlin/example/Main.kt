package example

import app.qsmcore.QsmCore
import app.qsmcore.QSMCORE_VERSION
import app.qsmcore.catalog.*
import app.qsmcore.lyrics.LyricsParser
import app.qsmcore.playback.RepeatMode
import kotlinx.coroutines.runBlocking

// Public API only. This project has no source dependency on QsmCore or QsMusic.
fun main() = runBlocking {
    System.getProperty("qsmcore.expected")?.let { expected ->
        check(QSMCORE_VERSION == expected) { "Expected $expected, loaded $QSMCORE_VERSION" }
    }
    val song = Track(MediaId("home", "01"), "First Light", listOf(Artist("Demo")))
    val entry = LibraryEntry(song, AudioResource("file:///music/01.wav"), LyricsParser.parse("[00:01]Welcome"))
    val core = QsmCore(listOf(LibraryProvider("home", listOf(entry))))
    val match = core.search("first").hits.single().primary
    check(core.track(match.key) == song)
    check(core.lyrics(match.key).indexAt(1000) == 0)
    check(core.resolve(match.key).uri == entry.audio.uri)
    check(RepeatMode.Off.next() == RepeatMode.All)
    checkExampleProvider()
    println("QsmCore consumer OK | $QSMCORE_VERSION | ${match.key} | ${match.title}")
}

private suspend fun checkExampleProvider() {
    val row = ExampleProvider.Row("song:42", "Dawn", "[00:01]Good morning")
    var opens = 0
    val provider = ExampleProvider(
        find = { query -> listOf(row).filter { it.title.contains(query, ignoreCase = true) } },
        lookup = { key -> row.takeIf { it.localId == key } },
        open = { key ->
            if (key != row.localId) throw ProviderException(Failure.NotFound)
            opens++
            AudioResource("file:///example.wav")
        },
    )
    val core = QsmCore(listOf(provider), cacheEntries = 8)
    val hit = core.search("dawn").hits.single().primary
    check(hit.key == MediaId("example", "song:42"))
    check(core.track(hit.key) == hit)
    check(core.lyrics(hit.key).indexAt(1000) == 0)
    check(opens == 0)
    check(ProviderCapability.RESOLVE in core.capabilities(provider.id).orEmpty())
    repeat(2) { check(core.resolve(hit.key).uri == "file:///example.wav") }
    check(opens == 2)
    check(core.search("missing").hits.isEmpty())
    val error = runCatching { core.album(MediaId(provider.id, "album")) }.exceptionOrNull()
    check((error as? ProviderException)?.failure == Failure.Unsupported)
    println("ExampleProvider OK | ${hit.key} | late resolution")
}
