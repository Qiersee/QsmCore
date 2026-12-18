package app.qsmcore.sample

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.qsmcore.android.*
import app.qsmcore.catalog.MediaId
import app.qsmcore.playback.PlaybackSample
import app.qsmcore.playback.RepeatMode
import demo.demoCore
import java.io.File
import java.util.concurrent.FutureTask
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val core by lazy { demoCore(File(context.cacheDir, "test-audio")) }

    private fun <T> main(action: () -> T): T {
        val task = FutureTask { action() }
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    private fun waitFor(label: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < end) {
            if (main(condition)) return
            SystemClock.sleep(40)
        }
        fail("Timed out waiting for $label")
    }

    private fun items(): List<MediaItem> = runBlocking {
        core.playlist(MediaId("studio", "all")).tracks.map { it.toMediaItem(core.resolve(it.key)) }
    }

    @Test fun opaqueIdsAreNotFragmentsOrPathComponents() {
        val key = MediaId("custom", "take:3/#42?x=1% 空格")
        val uri = key.playbackUri("demo", 24_000)
        assertEquals(key.id, uri.lastPathSegment)
        assertEquals(1, uri.pathSegments.size)
        assertNull(uri.fragment)
        assertEquals("24000", uri.getQueryParameter("d"))
    }

    @Test fun actualExoPlayerDecodesSeeksAndSwitchesSource() {
        val songs = items()
        val alternate = runBlocking {
            val song = core.track(MediaId("archive", "one"))
            song.toMediaItem(core.resolve(song.key))
        }
        val exo = main { ExoPlayer.Builder(context).build().apply { volume = 0f } }
        val player = Media3Controller(exo)
        try {
            main {
                player.load(songs, positionMs = 4000, autoplay = false)
                assertEquals(Player.STATE_IDLE, exo.playbackState)
                assertFalse(player.playWhenReady)
                player.play()
            }
            waitFor("playback clock to advance") { exo.isPlaying && player.positionMs > 4250 }
            main {
                player.pause()
                player.seekTo(8000)
                player.replaceCurrent(alternate)
            }
            waitFor("alternate audio to prepare") { exo.playbackState == Player.STATE_READY }
            main {
                assertFalse(player.playWhenReady)
                assertEquals(8000L, player.positionMs)
                assertEquals("archive:one", exo.currentMediaItem?.mediaId)
                player.playAt(1)
                player.enqueue(listOf(alternate), next = true)
                assertEquals(4, player.items.size)
                player.next()
                assertEquals(2, player.currentIndex)
                assertEquals("archive:one", exo.currentMediaItem?.mediaId)
                player.move(2, 0)
                assertEquals(0, player.currentIndex)
                player.removeAt(1)
                player.shuffle = true
                assertTrue(player.shuffle)
                player.shuffle = false
                player.repeatMode = RepeatMode.All
                player.cycleRepeat()
                assertEquals(RepeatMode.One, player.repeatMode)
                player.reload()
            }
            waitFor("playback after reload") { exo.isPlaying && player.positionMs > 100 }
            main {
                player.clear()
                assertEquals(-1, player.currentIndex)
                assertFalse(player.playWhenReady)
            }
        } finally { main { exo.release() } }
    }

    @Test fun externalEngineReceivesUserActionsAndReleasesOnNativeSwitch() {
        val songs = items()
        val events = mutableListOf<String>()
        val engine = ExternalEngine(
            "studio", MutableStateFlow(PlaybackSample()), { null },
            play = { id, _ -> events.add("play $id") },
            resume = { _, _ -> events.add("resume") },
            pause = { events.add("pause") },
            seek = { events.add("seek $it") },
            stop = { events.add("stop") },
            native = { it.contains("take:1") },
        )
        val exo = main { ExoPlayer.Builder(context).build().apply { volume = 0f } }
        val sync = main { ExternalSync(exo, listOf(engine), AudioAttributes.DEFAULT).also { it.start() } }
        try {
            main {
                Media3Controller(exo).load(songs, autoplay = false)
                assertTrue(events.isEmpty())
                exo.prepare()
                exo.play()
            }
            waitFor("external playback") { exo.isPlaying && events.isNotEmpty() }
            main {
                exo.pause()
                exo.seekTo(1234)
                exo.play()
                exo.seekToNextMediaItem()
                assertEquals(listOf("play take:0/#1", "pause", "seek 1234", "resume", "stop"), events)
            }
        } finally { main { sync.stop(); exo.release() } }
    }

    @Test fun externalAutoTransitionRestartsOnlyAnAdjacentDuplicate() {
        val (first, second) = items()
        val events = mutableListOf<String>()
        val engine = ExternalEngine(
            "studio", MutableStateFlow(PlaybackSample()), { null },
            play = { id, _ -> events.add(id) }, resume = { _, _ -> },
            pause = {}, seek = {}, stop = { events.add("stop") },
        )
        val exo = main { ExoPlayer.Builder(context).build().apply { volume = 0.4f } }
        val sync = main { ExternalSync(exo, listOf(engine), AudioAttributes.DEFAULT).also { it.start() } }
        try {
            main { Media3Controller(exo).load(listOf(first, second, second)) }
            waitFor("first external track") { exo.isPlaying && exo.duration > 1000L }
            for (index in 1..2) {
                main {
                    assertEquals(0f, exo.volume, 0.001f)
                    exo.seekTo(exo.duration - 350L)
                }
                waitFor("automatic transition to row $index") {
                    exo.currentMediaItemIndex == index && exo.isPlaying
                }
            }
            main {
                val firstId = first.mediaId.substringAfter(':')
                val secondId = second.mediaId.substringAfter(':')
                assertEquals(listOf(firstId, secondId, "stop", secondId), events)
                sync.stop()
                assertEquals(0.4f, exo.volume, 0.001f)
            }
        } finally { main { sync.stop(); exo.release() } }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test fun completeAudioIsReadableOfflineAndResizeEvictsIt() {
        val file = File(context.cacheDir, "test-audio/piece-0.wav")
        val key = items().first().mediaId
        val db = StandaloneDatabaseProvider(context)
        val evictor = AdjustableLruEvictor(2_000_000)
        val cache = SimpleCache(File(context.cacheDir, "media-test"), evictor, db)
        try {
            val spec = DataSpec.Builder().setUri(Uri.fromFile(file)).setKey(key).build()
            CacheWriter(cache.audioSource(FileDataSource()), spec, null, null).cache()
            assertTrue(cache.containsCompleteAudio(key))
            val offline = cache.audioSource(FileDataSource(), allowWrites = false)
            try {
                val absent = Uri.fromFile(File(context.cacheDir, "does-not-exist.wav"))
                assertEquals(file.length(), offline.open(spec.withUri(absent)))
                val bytes = ByteArray(4)
                assertEquals(4, offline.read(bytes, 0, 4))
                assertEquals("RIFF", String(bytes))
            } finally { offline.close() }
            evictor.resize(cache, 0)
            assertFalse(cache.containsCompleteAudio(key))
            assertEquals(0L, cache.cacheSpace)
        } finally {
            cache.release()
            db.close()
        }
    }
}
