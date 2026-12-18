# QsmCore API guide

The JVM artifact contains the catalog, search, lyric, cache and playback packages. All
examples use milliseconds. Sample timestamps use a monotonic clock, never wall time.

## Catalog and provider lifecycle

`QsmCore(providers, cacheEntries = 0, cacheTtlMs = 300_000)` is an ordinary Kotlin object.
Use one instance per account or access context. There is no global configuration or
background scope. Implementations of `MusicProvider` own their own connections. Cancel
host jobs on teardown, then close any clients owned by your application.

| Type or call | Contract |
| --- | --- |
| `MediaId(provider, id)` | Provider names match `[a-z][a-z0-9._-]{0,63}`. The nonblank local ID is opaque and can contain colons. Use `MediaId.parse` for the serialized key. |
| `Track` | A recording with artists, optional album and artwork. Duration zero means unknown. |
| `core.capabilities(source)` | Snapshot of [optional operations](provider.md), empty for search only, null for undeclared providers. Unknown IDs throw ProviderException with UnknownProvider. |
| `core.sources` | Provider IDs in registration order. Duplicate IDs are rejected. |
| `core.track(key)` | Fetch one track. A different returned key is an invalid response. |
| `core.album(key)` / `core.artist(key)` | Details with same-provider track lists. An artist's local ID is scoped to the track provider. |
| `core.playlist(key)` | An ordered list. Custom providers may return mixed-source playlists. |
| `core.lyrics(key)` | A timed lyric, possibly `Lyrics.Empty`. |
| `core.resolve(key)` | A fresh `AudioResource`. Only the host decides which URIs it will play. |
| `core.clearCache()` | Clears metadata and lyrics. Does not revoke caller-held objects, close transports or clear audio files. |

Handle `ProviderException.failure` in the host. Categories are `UnknownProvider`,
`Unsupported`, `NotFound`, `SignInRequired`, `PermissionRequired`, `Unavailable`,
`Timeout` and `InvalidResponse`. Messages from lower layers can contain private information.
Display localized categories and keep raw causes out of UI and telemetry.

## Search

```kotlin
val result = core.search(
    query = "Dawn",
    sources = listOf("studio", "archive"),
    priority = listOf("archive", "studio"),
    timeoutMs = 8_000,
)
for (hit in result.hits) {
    val selected = hit.primary
    val versions = hit.alternatives
}
```

The optional source list selects and orders requests. Priority orders versions inside
each hit. Providers run concurrently, with at most eight active in one search. A blank
query returns no hits. Each distinct provider gets its own timeout. Null disables
that limit. A failed source appears in `result.failures` while successful peers remain.
Caller cancellation propagates. Providers must cooperate with cancellation.

Lists interleave in round-robin order. Grouping compares the first recording in each
group. Titles must match after Unicode normalization, bracket annotation and
punctuation removal. At least one nonempty artist must match. Known durations
must differ by strictly less than 5 seconds. Same-source duplicates stay separate.
This is a metadata heuristic. Keep alternatives available when versions matter.

`LibraryProvider` builds its text index on the first nonblank search. Each term can
match the title, artist text or album. Indexing retains edition names in parentheses,
so a search for `live` can find a track named `First Light (Live)`.

Existing applications can use `querySources` and `mergeRecordings` with their own domain
objects. `Recording.matches` accepts a custom duration threshold. `cleanTitle` removes
additional version suffixes for explicit source substitution.

## Playback

`PlaybackController<T>` is the common interface. `QueuePlayer<T>` owns a queue on top of a
single-item `AudioOutput<T>`. `Media3Controller` delegates to a native Android queue.
Use exactly one queue owner per playback session. Run commands and callbacks on the
backend's owner thread.

| Command | Behavior |
| --- | --- |
| `load(items, startIndex, positionMs, autoplay)` | Replace the list. Set `autoplay = false` to restore silently. An empty list clears. |
| `play(item)` / `play()` / `pause()` | Start a new single-item queue, resume, or pause. |
| `playAt(index)` / `seekTo(ms)` | Play from the start of a queue entry or seek within it. |
| `enqueue(items, next)` | Append, or insert just after the current row. Starts an empty player. |
| `move(from, to)` / `removeAt(index)` | Edit by visible index. Invalid indices raise `IllegalArgumentException`. |
| `replaceCurrent(item)` / `reload()` | Keep the time and user play intent. Replacing media requires a compatible timeline. |
| `shuffle` / `repeatMode` | Shuffle follows the backend's ordering. Repeat modes cycle Off → All → One. |
| `next()` / `previous()` | Manual navigation. Media3 may restart the current track for previous based on its seek threshold. |
| `clear()` | Stop playback and drop the queue. Release the host backend separately. |

`currentIndex` is -1 for an empty queue. `playWhenReady` is intent, not proof of sound.
For real Android playback state, observe `Player.Listener`. In a custom output,
keep the token from `AudioOutput.start` and pass it to `QueuePlayer.onEnded` only for
natural completion. Stale tokens from previous items are ignored. Pause and seek
must not trigger completion.

`selectQueue(items, index, allowed)` filters rows and maps the exact selected occurrence.
When that row is lost, the first remaining entry is selected. `interleave` mixes lists
without implicitly removing duplicates.

## External clocks

`ExternalSession` translates desired host state, SDK samples and seek events into
`ExternalCommand` values. `PlaybackProgress` watches accepted samples. Configuring
a startup timeout enables one retry at the last known position. After playback begins,
ten seconds without movement triggers recovery. A second stall pauses playback until
a new start or a sufficiently long period of stable progress resets the retry budget.
An external player can disable recovery by leaving the timeout null. See the
[Android binding](android.md#external-engines).

## Lyrics

```kotlin
val text = LyricsParser.parse(lrc = "[00:01.50]Light\n[00:04]Sky")
val line = text.lines.getOrNull(text.indexAt(2_000))
val word = line?.let { it.words.getOrNull(it.wordIndexAt(2_000)) }
```

Use `parse(lrc, yrc, translation)` for optional synchronized words and a translated
LRC track. Valid YRC lines take precedence. The nearest translation less than 600 ms away
is attached. `parseLrc` and `parseYrc` expose the individual parsers. Times include
word start timestamps in absolute milliseconds. `indexAt` returns -1 before the first
line, then the last line whose start has passed. `wordIndexAt` returns -1 outside
a word. When constructing lyrics by hand, sort lines by start time. Speaker tags
and duet detection are heuristics. Untimed plain text has no inferred timeline.

## Cache

Each enabled metadata cache stores at most `cacheEntries` successful records, with
expiration measured from insertion. Concurrent misses may execute more than one
loader. Cancellation and failure are never cached. `MemoryCache<K,V>` exposes this
policy for host-specific lookups. Treat returned lists as immutable snapshots.

The SDK does not cache decoded audio by default. On Android use the optional
[Media3 cache helpers](android.md#audio-cache).
