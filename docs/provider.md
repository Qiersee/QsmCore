# Writing a provider

Start with [LibraryProvider](../src/main/kotlin/app/qsmcore/catalog/LibraryProvider.kt)
for a fixed set of songs. For a service you control, implement `MusicProvider` and
pass it to `QsmCore`. A provider can implement only search. Other methods default to
`Failure.Unsupported`.

```kotlin
import app.qsmcore.catalog.*

class MyCatalog(
    private val find: suspend (String) -> List<Track>,
    private val open: suspend (String) -> String?,
) : MusicProvider {
    override val id = "mycatalog"

    override suspend fun search(query: String): List<Track> = find(query)

    override suspend fun resolve(id: String): AudioResource {
        val uri = open(id) ?: throw ProviderException(Failure.NotFound)
        return AudioResource(uri)
    }
}
```

The `find` function must return tracks with keys such as `MediaId("mycatalog", "42")`.
The `open` function receives `"42"`. Resolve playback resources late. Use stable opaque
local IDs that do not reveal user identities, access tokens or service URLs.

## Integration checklist

1. Register a single stable lowercase provider ID. Test duplicate IDs across different providers.
2. Keep network and disk work off the main thread. Use structured coroutines and propagate cancellation.
3. Map service errors to `ProviderException`. Use `Failure.NotFound` for absent items,
   `Failure.Unsupported` for missing capabilities, and `Lyrics.Empty` when a supported
   lyric lookup legitimately has no timed text.
4. Keep provider authorization, account separation, rate limits and content rights in the host.
   Pass only URIs the host permits. The core does not fetch arbitrary URLs or grant access.
5. Test stale responses, partial search failure, empty results, account changes, expirations,
   region-specific recordings and repeated playlist entries with fixtures.
6. Keep credentials, real account exports, signed playback URLs and recordings out of test data.

For a complete example, read [DemoLibrary.kt](../sample-library/src/main/kotlin/demo/DemoLibrary.kt).
It exposes two independent local providers and supplies a shared title for testing
source switching. The examples use original generated audio.
