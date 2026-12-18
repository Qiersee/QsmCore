package app.qsmcore.search

import java.text.Normalizer
import app.qsmcore.playback.interleave
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

/** Successful results and failures retain the order of the distinct requested sources. */
data class SourceResults<S, T>(
    val values: Map<S, List<T>>,
    val failures: Map<S, Throwable>,
)

class SourceTimeoutException(val timeoutMs: Long) : Exception("Provider exceeded $timeoutMs ms")

/**
 * Concurrent fan-out for SDK providers and applications with existing domain types.
 * A provider's failure does not discard its peers' results. Caller cancellation propagates.
 * Timeouts start once admitted and require cooperative, non-blocking provider functions.
 */
suspend fun <S : Any, T> querySources(
    sources: Iterable<S>,
    concurrency: Int = 8,
    timeoutMs: (S) -> Long? = { null },
    query: suspend (S) -> List<T>,
): SourceResults<S, T> = coroutineScope {
    require(concurrency > 0) { "Concurrency must be positive" }
    val permits = Semaphore(concurrency)
    val requests = sources.distinct().map { source ->
        val limit = timeoutMs(source)
        require(limit == null || limit > 0) { "Timeout must be positive or null" }
        async {
            permits.withPermit {
                val outcome = try {
                    val tracks = if (limit == null) query(source) else {
                        withTimeoutOrNull(limit) { query(source) } ?: throw SourceTimeoutException(limit)
                    }
                    Result.success(tracks)
                } catch (e: TimeoutCancellationException) {
                    // Only a nested timeout belongs to the provider. The caller's deadline still wins.
                    currentCoroutineContext().ensureActive()
                    Result.failure(e)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                source to outcome
            }
        }
    }
    val values = linkedMapOf<S, List<T>>()
    val failures = linkedMapOf<S, Throwable>()
    for ((source, outcome) in requests.awaitAll()) {
        outcome.fold({ values[source] = it }, { failures[source] = it })
    }
    SourceResults(values, failures)
}

/** A lightweight view of a recording. Zero or negative duration means unknown. */
data class Recording(val title: String, val artists: List<String>, val durationMs: Long = 0)

data class SearchHit<T>(val primary: T, val alternatives: List<T> = emptyList())

private val annotations = Regex("""[（(\[【].*?[)）\]】]""")
private val punctuation = Regex("""[\s\p{Punct}·・]""")
private val versions = Regex(
    """\s*[-–—]\s*(Remaster|Live|Acoustic|Radio Edit|Deluxe|Single Version).*$""",
    RegexOption.IGNORE_CASE,
)

/** Normalization shared by search and app-specific ranking. */
fun normalizeName(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .lowercase()
    .replace(annotations, "")
    .replace(punctuation, "")

/** Search terms retain words like "live" inside brackets, even when grouping ignores them. */
internal fun normalizeTerm(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .lowercase()
    .replace(punctuation, "")

/** More permissive matching for explicit source replacement, never applied implicitly to search. */
fun cleanTitle(text: String): String = text.replace(versions, "").replace(annotations, "").trim()

private class Fingerprint(recording: Recording) {
    val title = normalizeName(recording.title)
    val artists = recording.artists.map(::normalizeName).filter(String::isNotEmpty).toSet()
    val duration = recording.durationMs

    fun matches(other: Fingerprint, toleranceMs: Long): Boolean =
        title.isNotEmpty() && title == other.title && artists.any { it in other.artists } &&
            (duration <= 0 || other.duration <= 0 || abs(duration - other.duration) < toleranceMs)
}

fun Recording.matches(other: Recording, toleranceMs: Long = 5_000): Boolean {
    require(toleranceMs > 0)
    return Fingerprint(this).matches(Fingerprint(other), toleranceMs)
}

/**
 * Interleaves source lists, then groups by the first recording in each group.
 * Never merges two tracks from the same source. [priority] chooses which version to play
 * without changing result order. The original objects, including private host fields, survive.
 */
fun <S, T> mergeRecordings(
    lists: List<List<T>>,
    priority: List<S>,
    sourceOf: (T) -> S,
    recordingOf: (T) -> Recording,
    toleranceMs: Long = 5_000,
): List<SearchHit<T>> {
    require(toleranceMs > 0)
    class Group(val first: Fingerprint) {
        val items = linkedMapOf<S, T>()
    }
    val groups = mutableListOf<Group>()
    val byTitle = mutableMapOf<String, MutableList<Group>>()
    val rank = priority.distinct().withIndex().associate { it.value to it.index }
    for (item in interleave(lists)) {
        val source = sourceOf(item)
        val recording = Fingerprint(recordingOf(item))
        val candidates = byTitle.getOrPut(recording.title) { mutableListOf() }
        val group = candidates.firstOrNull {
            source !in it.items && it.first.matches(recording, toleranceMs)
        } ?: Group(recording).also { groups.add(it); candidates.add(it) }
        group.items[source] = item
    }
    return groups.map { group ->
        val versions = group.items.entries.sortedBy { rank[it.key] ?: Int.MAX_VALUE }.map { it.value }
        SearchHit(versions.first(), versions.drop(1))
    }
}
