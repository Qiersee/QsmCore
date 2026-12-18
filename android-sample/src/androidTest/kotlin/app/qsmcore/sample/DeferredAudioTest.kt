package app.qsmcore.sample

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.qsmcore.QsmCore
import app.qsmcore.android.AudioResolutionException
import app.qsmcore.android.resolvingAudioSource
import app.qsmcore.android.toDeferredMediaItem
import app.qsmcore.catalog.*
import java.io.File
import java.io.InterruptedIOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@androidx.annotation.OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class DeferredAudioTest {
    private val song = Track(MediaId("test", "one:2/#3?x=% a"), "First", emptyList())
    private val placeholder = song.toDeferredMediaItem().localConfiguration!!.uri

    private fun source(open: suspend (String) -> AudioResource) = QsmCore(listOf(object : MusicProvider {
        override val id = "test"
        override suspend fun search(query: String) = listOf(song)
        override suspend fun resolve(id: String) = open(id)
    }))

    @Test fun eachOpenResolvesFreshAndPreservesTheRequestedByteRange() {
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val files = listOf("abc", "xyz").map { text ->
            File(folder, "fixture-$text").apply { writeText(text) }
        }
        val requests = mutableListOf<String>()
        val core = source { id ->
            requests.add(id)
            AudioResource(files[requests.lastIndex].toURI().toString())
        }
        val reader = core.resolvingAudioSource(FileDataSource.Factory()) { key, uri ->
            assertEquals(song.key, key)
            uri.scheme == "file"
        }.createDataSource()
        val spec = DataSpec.Builder().setUri(placeholder).setPosition(1).setLength(2).build()
        assertTrue(requests.isEmpty())
        for (expected in listOf("bc", "yz")) {
            try {
                assertEquals(2L, reader.open(spec))
                assertEquals(placeholder, reader.uri)
                val bytes = ByteArray(2)
                assertEquals(2, reader.read(bytes, 0, 2))
                assertEquals(expected, String(bytes))
            } finally { reader.close() }
        }
        assertEquals(listOf(song.key.id, song.key.id), requests)
    }

    @Test fun hostCanRejectResourcesAndProviderFailuresAreSanitized() {
        fun failure(uri: Uri = placeholder, resolve: suspend (String) -> AudioResource): AudioResolutionException {
            val reader = source(resolve).resolvingAudioSource(FileDataSource.Factory(), timeoutMs = 250) { _, _ -> false }
                .createDataSource()
            try {
                reader.open(DataSpec(uri))
                throw AssertionError("Expected resolution failure")
            } catch (failure: AudioResolutionException) {
                return failure
            } finally { reader.close() }
        }
        assertEquals(Failure.InvalidResponse, failure(Uri.parse("file:///other")) { error("unexpected") }.failure)
        assertEquals(Failure.InvalidResponse, failure { AudioResource(placeholder.toString()) }.failure)
        assertEquals(Failure.PermissionRequired, failure { AudioResource("file:///other") }.failure)
        assertEquals(Failure.Timeout, failure { awaitCancellation() }.failure)
        val blocked = failure { throw ProviderException(Failure.SignInRequired, Exception("fixture-only")) }
        assertEquals(Failure.SignInRequired, blocked.failure)
        assertNull(blocked.cause)
        assertFalse(blocked.message.orEmpty().contains("fixture-only"))
    }

    @Test fun providerCancellationInterruptsTheLoader() {
        val core = source { throw CancellationException() }
        val reader = core.resolvingAudioSource(FileDataSource.Factory()) { _, _ -> true }.createDataSource()
        try {
            reader.open(DataSpec(placeholder))
            fail("Expected interrupted IO")
        } catch (_: InterruptedIOException) {
            // A loader cancellation must not be disguised as an unavailable track.
        } finally { reader.close() }
    }
}
