package demo

import app.qsmcore.QsmCore
import app.qsmcore.catalog.*
import app.qsmcore.lyrics.LyricsParser
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Three original synthesized pieces. These files are generated locally so neither sample
 * needs an account, network, audio collection or bundled recordings. Run on a worker thread.
 */
@Synchronized
fun demoCore(folder: File): QsmCore {
    check(folder.isDirectory || folder.mkdirs()) { "Cannot create the demo folder" }
    val entries = pieces.mapIndexed { index, piece ->
        val file = File(folder, "piece-$index.wav")
        writeMusic(file, piece)
        val track = Track(
            MediaId("studio", "take:$index/#1"), piece.title, listOf(Artist("QsmCore", "synth")),
            DURATION_MS, "First Light", "first",
        )
        val lyrics = piece.lines.mapIndexed { i, text -> "[00:" + (i * 4) + "]" + text }
        LibraryEntry(track, AudioResource(file.toURI().toASCIIString(), "audio/wav"),
            LyricsParser.parse(lyrics.joinToString("\n")))
    }
    val playlist = Playlist(MediaId("studio", "all"), "First Light", entries.map { it.track })
    val studio = LibraryProvider("studio", entries, listOf(playlist))
    // An example second provider. The SDK groups this version with the first recording.
    val first = entries.first()
    val alternate = File(folder, "archive.wav")
    writeMusic(alternate, pieces.first().copy(root = pieces.first().root - 12))
    val second = LibraryProvider("archive", listOf(first.copy(
        track = first.track.copy(key = MediaId("archive", "one")),
        audio = AudioResource(alternate.toURI().toASCIIString(), "audio/wav"),
    )))
    return QsmCore(listOf(studio, second), cacheEntries = 8)
}

private const val RATE = 22050
private const val DURATION_MS = 24_000L
private data class Piece(val title: String, val root: Int, val melody: List<Int>, val lines: List<String>)

private val pieces = listOf(
    Piece("Dawn Signal", 57, listOf(0, 7, 14, 12, 9, 4, 7, 16),
        listOf("Daybreak", "A note in the distance", "The window opens", "Light on the sill", "The room turns gold", "Hello, morning")),
    Piece("Glass Tide", 53, listOf(12, 9, 0, 7, 4, 14, 7, 9),
        listOf("Blue hour", "Water on glass", "A ripple, then two", "Salt on the breeze", "One last wave", "The tide turns")),
    Piece("Paper Moon", 60, listOf(4, 7, 11, 16, 14, 12, 7, 2),
        listOf("Nightfall", "Fold a little sky", "A paper moon", "Between two stars", "Slowly drifting", "Goodnight")),
)

private fun writeMusic(file: File, piece: Piece) {
    val frames = (RATE * DURATION_MS / 1000).toInt()
    val data = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN)
    data.put("RIFF".toByteArray()).putInt(36 + frames * 2).put("WAVEfmt ".toByteArray())
    data.putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
    data.put("data".toByteArray()).putInt(frames * 2)
    val notes = doubleArrayOf(0.0, -3.0, -5.0, -7.0, -3.0, 0.0).flatMap { chord ->
        piece.melody.map { step -> 2 * PI * 440 * 2.0.pow((piece.root + step + chord - 69) / 12) }
    }
    val beat = RATE / 2
    for (i in 0 until frames) {
        val time = (i % beat).toDouble() / RATE
        val phase = time * notes[i / beat]
        val bell = sin(phase) + 0.20 * sin(phase * 2) + 0.1 * sin(phase * 3)
        val body = 0.5 * sin(phase * 0.5)
        val envelope = minOf(1.0, time * 60) * (1 - time * 2) * (1 - time * 2)
        data.putShort(((bell + body) * envelope * 9000).toInt().toShort())
    }
    file.writeBytes(data.array())
}
