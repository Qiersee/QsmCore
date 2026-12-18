package app.qsmcore.android

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import java.util.TreeSet

/** Tests full coverage. A partial file or a resource of unknown length is not an offline copy. */
@UnstableApi
fun Cache.containsCompleteAudio(key: String): Boolean {
    val length = ContentMetadata.getContentLength(getContentMetadata(key))
    return length > 0 && isCached(key, 0, length)
}

/** The caller supplies a stable, account-scoped and quality-specific DataSpec key. */
@UnstableApi
fun Cache.audioSource(upstream: DataSource, allowWrites: Boolean = true): CacheDataSource =
    CacheDataSource(
        this, upstream, FileDataSource(),
        if (allowWrites) CacheDataSink(this, CacheDataSink.DEFAULT_FRAGMENT_SIZE) else null,
        CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR, null,
    )

/**
 * Size-bounded LRU for one Media3 SimpleCache. Use [resize] on an IO thread to apply a new
 * limit immediately. Span callbacks run under SimpleCache's monitor.
 */
@UnstableApi
class AdjustableLruEvictor(maxBytes: Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan> { a, b ->
        when {
            a.lastTouchTimestamp != b.lastTouchTimestamp -> a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            else -> a.compareTo(b)
        }
    }
    private var size = 0L
    private var limit = maxBytes

    init { require(maxBytes >= 0) }

    fun resize(cache: Cache, maxBytes: Long) {
        require(maxBytes >= 0)
        synchronized(cache) {
            limit = maxBytes
            evict(cache, 0)
        }
    }

    override fun requiresCacheSpanTouches(): Boolean = true
    override fun onCacheInitialized() {}
    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        if (spans.add(span)) size += span.length
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (spans.remove(span)) size -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evict(cache: Cache, required: Long) {
        while (required > limit - size && spans.isNotEmpty()) {
            val span = spans.first()
            cache.removeSpan(span)
            if (spans.remove(span)) size -= span.length
        }
    }
}
