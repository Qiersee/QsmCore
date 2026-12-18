package demo

import app.qsmcore.catalog.MediaId
import app.qsmcore.catalog.Track
import app.qsmcore.playback.AudioOutput
import app.qsmcore.playback.QueuePlayer
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Run without arguments to render a WAV with no speaker, or use --play to hear all three tracks. */
fun main(args: Array<String>) = runBlocking {
    val directory = File("build/qsmcore-demo")
    val core = demoCore(directory)
    val results = core.search("QsmCore")
    check(results.failures.isEmpty() && results.hits.size == 3)
    for (hit in results.hits) {
        println("${hit.primary.title} | " + (listOf(hit.primary) + hit.alternatives).joinToString { it.key.provider })
    }
    val list = core.playlist(MediaId("studio", "all"))
    val items = list.tracks.map { track ->
        val stream = core.resolve(track.key)
        Song(track, File(URI(stream.uri)))
    }
    val text = core.lyrics(items.first().track.key)
    println("At 4s: " + text.lines[text.indexAt(4_000)].text)
    if ("--play" in args) {
        val audio = Speakers()
        val player = QueuePlayer(audio)
        try {
            player.load(items)
            while (player.playWhenReady) {
                delay(100)
                if (audio.ended) player.onEnded(audio.token)
            }
        } finally {
            player.clear()
        }
    } else {
        render(items, File(directory, "preview.wav"))
    }
    Unit
}

internal data class Song(val track: Track, val file: File)

/** Exercise real WAV decoding and queue transitions on machines without an audio device. */
internal fun render(songs: List<Song>, destination: File) {
    val pcm = ByteArrayOutputStream()
    val format = AudioSystem.getAudioFileFormat(songs.first().file).format
    val output = object : AudioOutput<Song> {
        var token = 0L
        override var positionMs = 0L
        override fun start(item: Song, positionMs: Long, token: Long) {
            this.token = token
            this.positionMs = positionMs
        }
        override fun pause() = Unit
        override fun resume() = Unit
        override fun stop() = Unit
        override fun seekTo(positionMs: Long) { this.positionMs = positionMs }
    }
    val player = QueuePlayer(output)
    player.load(songs)
    while (player.playWhenReady) {
        val song = songs[player.currentIndex]
        AudioSystem.getAudioInputStream(song.file).use { stream ->
            check(format.matches(stream.format))
            val bytes = stream.readNBytes(format.frameRate.toInt() * format.frameSize * 4)
            check(bytes.any { it != 0.toByte() })
            pcm.write(bytes)
        }
        player.onEnded(output.token)
    }
    player.clear()
    AudioInputStream(ByteArrayInputStream(pcm.toByteArray()), format, pcm.size().toLong() / format.frameSize).use {
        AudioSystem.write(it, AudioFileFormat.Type.WAVE, destination)
    }
    println("Rendered: ${destination.absolutePath}")
}

private class Speakers : AudioOutput<Song> {
    private var clip: Clip? = null
    var token = 0L
        private set
    val ended: Boolean get() = clip?.let { !it.isRunning && it.framePosition >= it.frameLength } == true
    override val positionMs: Long get() = (clip?.microsecondPosition ?: 0) / 1000

    override fun start(item: Song, positionMs: Long, token: Long) {
        this.token = token
        println("Playing: ${item.track.title}")
        val line = AudioSystem.getClip()
        clip = line
        AudioSystem.getAudioInputStream(item.file).use { line.open(it) }
        seekTo(positionMs)
        line.start()
    }

    override fun pause() { clip?.stop() }
    override fun resume() { clip?.start() }
    override fun seekTo(positionMs: Long) { clip?.microsecondPosition = positionMs * 1000 }
    override fun stop() {
        clip?.close()
        clip = null
    }
}
