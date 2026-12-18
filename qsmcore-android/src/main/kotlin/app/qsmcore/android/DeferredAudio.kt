package app.qsmcore.android

import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import app.qsmcore.QsmCore
import app.qsmcore.catalog.Failure
import app.qsmcore.catalog.MediaId
import app.qsmcore.catalog.ProviderException
import app.qsmcore.catalog.Track
import java.io.IOException
import java.io.InterruptedIOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

private const val DEFERRED_SCHEME = "qsmcore"

/**
 * Creates a queue item holding a stable ID only. Use [resolvingAudioSource] for its data source.
 * Supply [mimeType] when the format needs to be known before playback starts.
 */
fun Track.toDeferredMediaItem(mimeType: String? = null): MediaItem = mediaItem(
    key.toString(), key.playbackUri(DEFERRED_SCHEME), title, artistText, album, artworkUri, mimeType,
)

/** A safe failure category for the resolver boundary. Provider messages can contain private data. */
class AudioResolutionException(val failure: Failure) : IOException("Audio resolution failed: ${failure.name}")

/**
 * A Media3 data source for progressive, single-resource audio. Resolves the ID again on
 * every open, including a reopen after a seek. The synchronous loader must run off the main
 * thread. [allow] checks each resolved URI before it reaches [upstream]. The host is also
 * responsible for any redirects handled by the upstream and for access to the content.
 * This factory only accepts items made by [toDeferredMediaItem].
 */
@UnstableApi
fun QsmCore.resolvingAudioSource(
    upstream: DataSource.Factory,
    timeoutMs: Long = 15_000,
    allow: (MediaId, Uri) -> Boolean,
): DataSource.Factory {
    require(timeoutMs > 0) { "Resolution timeout must be positive" }
    return DataSource.Factory {
        // Each reader owns its own reported URI, including during parallel prefetches.
        ResolvingDataSource(upstream.createDataSource(), object : ResolvingDataSource.Resolver {
            private var reported: Uri? = null

            override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
                check(Looper.myLooper() != Looper.getMainLooper()) { "Open audio on a loader thread" }
                val placeholder = dataSpec.uri
                val key = placeholder.mediaKey()
                reported = placeholder
                val resource = try {
                    runBlocking { withTimeout(timeoutMs) { resolve(key) } }
                } catch (_: TimeoutCancellationException) {
                    throw AudioResolutionException(Failure.Timeout)
                } catch (_: CancellationException) {
                    throw InterruptedIOException("Audio resolution cancelled")
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Audio resolution interrupted")
                } catch (failure: ProviderException) {
                    throw AudioResolutionException(failure.failure)
                }
                val target = Uri.parse(resource.uri)
                if (!target.isAbsolute || target.scheme.equals(DEFERRED_SCHEME, ignoreCase = true)) {
                    throw AudioResolutionException(Failure.InvalidResponse)
                }
                if (!allow(key, target)) throw AudioResolutionException(Failure.PermissionRequired)
                // Preserve the original range, cache key and flags supplied by Media3.
                return dataSpec.withUri(target)
            }

            override fun resolveReportedUri(uri: Uri): Uri = reported ?: uri
        })
    }
}

private fun Uri.mediaKey(): MediaId {
    if (scheme != DEFERRED_SCHEME || !isHierarchical || encodedAuthority != host ||
        pathSegments.size != 1 || encodedQuery != null || encodedFragment != null
    ) throw AudioResolutionException(Failure.InvalidResponse)
    return try {
        MediaId(host.orEmpty(), pathSegments.single())
    } catch (_: IllegalArgumentException) {
        throw AudioResolutionException(Failure.InvalidResponse)
    }
}
