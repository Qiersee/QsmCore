package app.qsmcore

import app.qsmcore.cache.MemoryCache
import app.qsmcore.catalog.*
import app.qsmcore.lyrics.Lyrics
import app.qsmcore.search.Recording
import app.qsmcore.search.SearchHit
import app.qsmcore.search.SourceTimeoutException
import app.qsmcore.search.mergeRecordings
import app.qsmcore.search.querySources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class SearchResult(
    val hits: List<SearchHit<Track>>,
    val failures: Map<String, Failure>,
)

/**
 * Provider registry for one application/account context. No global state or worker threads.
 * Only track metadata and lyrics are cached, each up to [cacheEntries] records (off by default).
 * Create a new instance on account change or cancel old requests and call [clearCache].
 */
class QsmCore(
    providers: Iterable<MusicProvider>,
    cacheEntries: Int = 0,
    cacheTtlMs: Long = 300_000,
) {
    private val registry = linkedMapOf<String, MusicProvider>()
    private val tracks = MemoryCache<MediaId, Track>(cacheEntries, cacheTtlMs)
    private val texts = MemoryCache<MediaId, Lyrics>(cacheEntries, cacheTtlMs)

    init {
        for (provider in providers) {
            val name = provider.id
            requireProviderName(name)
            require(registry.put(name, provider) == null) { "Duplicate provider: $name" }
        }
    }

    val sources: List<String> get() = registry.keys.toList()

    /** Optional operations, or null for an undeclared provider. This does not authorize playback. */
    @Throws(ProviderException::class)
    fun capabilities(source: String): Set<ProviderCapability>? {
        val provider = registry[source] ?: throw ProviderException(Failure.UnknownProvider)
        return (provider as? DescribedMusicProvider)?.capabilities?.toSet()
    }

    /**
     * Results are interleaved in [sources] order. [priority] chooses the primary version.
     * Inspect [SearchResult.failures] even when some providers returned matches.
     */
    suspend fun search(
        query: String,
        sources: List<String> = this.sources,
        priority: List<String> = sources,
        timeoutMs: Long? = 8_000,
    ): SearchResult {
        currentCoroutineContext().ensureActive()
        if (query.isBlank()) return SearchResult(emptyList(), emptyMap())
        val pages = querySources(sources, timeoutMs = { timeoutMs }) { source ->
            val tracks = call(source) { search(query.trim()) }
            verify(tracks.all { it.key.provider == source })
            tracks
        }
        val hits = if (pages.values.size == 1) {
            // All tracks belong to the same verified provider and cannot be merged.
            pages.values.values.single().map { SearchHit(it) }
        } else {
            mergeRecordings(pages.values.values.toList(), priority, { it.key.provider }, {
                Recording(it.title, it.artists.map(Artist::name), it.durationMs)
            })
        }
        val failures = pages.failures.mapValues { (_, error) ->
            when (error) {
                is ProviderException -> error.failure
                is SourceTimeoutException, is TimeoutCancellationException -> Failure.Timeout
                else -> Failure.Unavailable
            }
        }
        return SearchResult(hits, failures)
    }

    suspend fun track(key: MediaId): Track = tracks.getOrLoad(key) {
        call(key.provider) { track(key.id) }.also { verify(it.key == key) }
    }

    suspend fun lyrics(key: MediaId): Lyrics = texts.getOrLoad(key) {
        call(key.provider) { lyrics(key.id) }
    }

    suspend fun album(key: MediaId): Album = call(key.provider) { album(key.id) }.also {
        verify(it.key == key && it.tracks.all { song -> song.key.provider == key.provider })
    }

    suspend fun artist(key: MediaId): ArtistPage = call(key.provider) { artist(key.id) }.also {
        verify(it.key == key && it.tracks.all { song -> song.key.provider == key.provider })
    }

    /** A playlist may intentionally contain tracks from other providers. */
    suspend fun playlist(key: MediaId): Playlist = call(key.provider) { playlist(key.id) }.also {
        verify(it.key == key)
    }

    /** Always resolves afresh. Playback URIs may expire and must never enter the metadata cache. */
    suspend fun resolve(key: MediaId): AudioResource = call(key.provider) { resolve(key.id) }

    fun clearCache() {
        tracks.clear()
        texts.clear()
    }

    private fun verify(ok: Boolean) {
        if (!ok) throw ProviderException(Failure.InvalidResponse)
    }

    private suspend fun <T> call(source: String, request: suspend MusicProvider.() -> T): T {
        currentCoroutineContext().ensureActive()
        val provider = registry[source] ?: throw ProviderException(Failure.UnknownProvider)
        return try {
            provider.request().also { currentCoroutineContext().ensureActive() }
        } catch (timeout: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            throw ProviderException(Failure.Timeout, timeout)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (known: ProviderException) {
            throw known
        } catch (e: Exception) {
            throw ProviderException(Failure.Unavailable, e)
        }
    }
}
