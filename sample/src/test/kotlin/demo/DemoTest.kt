package demo

import app.qsmcore.catalog.MediaId
import java.io.File
import java.net.URI
import javax.sound.sampled.AudioSystem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DemoTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun searchResolveAndDecodeGeneratedTracks() = runBlocking {
        val core = demoCore(directory.root)
        val hits = core.search("qsmcore").hits
        assertEquals(3, hits.size)
        assertEquals("archive", hits.first().alternatives.single().key.provider)
        val songs = core.playlist(MediaId("studio", "all")).tracks.map {
            val file = File(URI(core.resolve(it.key).uri))
            val format = AudioSystem.getAudioFileFormat(file)
            assertEquals(24 * 22050, format.frameLength)
            Song(it, file)
        }
        val wav = File(directory.root, "preview.wav")
        render(songs, wav)
        val preview = AudioSystem.getAudioFileFormat(wav)
        assertEquals(12 * 22050, preview.frameLength)
        assertEquals(1, preview.format.channels)
        assertEquals(16, preview.format.sampleSizeInBits)
    }
}
