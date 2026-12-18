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
    println("QsmCore consumer OK | $QSMCORE_VERSION | ${match.key} | ${match.title}")
}
