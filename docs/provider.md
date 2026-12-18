# Writing a provider

[中文接入规范](provider_CN.md) · [Runnable template](../consumer/src/main/kotlin/example/ExampleProvider.kt) · [Fixture checks](../consumer/src/main/kotlin/example/Main.kt)

## Try a provider without network calls

Use JDK 21 in the repository root. On Windows replace `./gradlew` with `.\gradlew.bat`.

```sh
./gradlew :publishAllPublicationsToStagingRepository
./gradlew -p consumer run
```

Look for `ExampleProvider OK` and `QsmCore consumer OK`. The standalone consumer uses the local Maven artifact.
The fixture verifies IDs containing colons, empty searches, lyrics at one second, unsupported albums and two
independent calls to resolve. Its file URI is a placeholder. To hear generated music use the [sample](../README.md#run-the-sample).

Copy ExampleProvider into your app, rename its package and choose a stable ID. Supply three suspend functions.
Map search responses into Row objects in `find`. Return null from `lookup` only for missing IDs.
Return a fresh AudioResource from `open` when playback starts. Keep headers, URI policy and expiry handling in
your transport. Attach artist, album and duration metadata in toTrack for better matches. See [Android](android.md#deferred-resolution).

## Choose optional operations

Every provider implements search. New providers can implement [DescribedMusicProvider](../src/main/kotlin/app/qsmcore/catalog/ProviderCapabilities.kt).
Expose a stable set without I/O. Each flag describes one method.

| Flag | Method | Contract |
| --- | --- | --- |
| TRACK | track | Return the exact requested key. |
| ALBUM | album | Match the key and return tracks from the same source. |
| ARTIST | artist | Match the key and return tracks from the same source. |
| PLAYLIST | playlist | Match the key. Preserve order and repeats. Tracks may span sources. |
| LYRICS | lyrics | Parse timed text with LyricsParser or return Lyrics.Empty if absent. |
| RESOLVE | resolve | Resolve the local ID just before playback. Core never caches the URI. |

```kotlin
val operations = core.capabilities(provider.id)
val showPlay = operations?.contains(ProviderCapability.RESOLVE)
```

An empty set means search only. Null means undeclared, so preserve existing UI behavior.
An unknown provider throws ProviderException with Failure.UnknownProvider. The flags inform UI choices.
They do not gate calls or grant access. A listed method may still require sign-in or permission.
The original MusicProvider interface remains available without changes.

## Minimal adapter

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

Use [MediaId.parse](api.md) to restore serialized IDs. For example, `example:song:42` passes
`song:42` to the provider. Use milliseconds and zero for unknown durations. Keep IDs stable across refreshes.
For each account, create a separate client and core. Cancel and join old requests before switching.
Close old clients and discard resolved resources. Clearing metadata alone cannot revoke playback.

Inspect search failures by source even on partial success. Return an empty list for a successful search
with no matches. Preserve cancellation and distinguish SignInRequired, PermissionRequired, Timeout,
Unavailable and InvalidResponse. See [failure handling](api.md#catalog-and-provider-lifecycle).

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
