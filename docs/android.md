# Android playback

The `app.qsmcore:qsmcore-android:0.1.0-beta.1` AAR depends on the JVM SDK, Media3
Common and DataSource 1.11.1, and Kotlin coroutines for Android. Add Media3 ExoPlayer
1.11.1 in the application if it owns the player. Compile with API 37 and Java 17.
The AAR declares no permissions, activities or services.

## From device music to playback

The host obtains permission to read the intended MediaStore content before scanning.
Use the appropriate permission for the platform and the kind of media your app is
entitled to access. The SDK never opens a permission dialog.

```kotlin
import android.content.ContentResolver
import androidx.media3.common.Player
import app.qsmcore.QsmCore
import app.qsmcore.android.*

suspend fun playMatch(resolver: ContentResolver, player: Player, query: String) {
    val device = MediaStoreProvider.scan(resolver, unknownArtist = "Local")
    val core = QsmCore(listOf(device))
    val match = core.search(query).hits.firstOrNull()?.primary ?: return
    val item = match.toMediaItem(core.resolve(match.key))
    Media3Controller(player).play(item)
}
```

Call from a coroutine on the player's application looper. Scanning switches to IO.
Reuse a snapshot and rescan when media or access changes. `scan` selects music rows
in descending date-added order, filters by `minimumDurationMs`, and skips blank titles.
`MediaId("local", "all")` addresses the complete local playlist by default. Scanning can
report `Failure.PermissionRequired` or a restricted or empty library depending on device
policy. A volume that is still mounting can produce `Failure.Unavailable`. A missing
requested column produces `Failure.InvalidResponse`. A content URI does not grant read access.

## Queue ownership

The host creates and releases its player. `Media3Controller` delegates commands without
maintaining a second queue. Observe the underlying player with `Player.Listener`.
Use `load(items, index, positionMs, autoplay = false)` to restore a session without
preparing a stream. `replaceCurrent(item)` and `reload()` prepare a replacement queue
at the same position and preserve play intent. Verify that source versions really
represent the same timeline before switching.

The [sample activity](../android-sample/src/main/kotlin/app/qsmcore/sample/MainActivity.kt)
uses only local WAVs. Long-lived applications should keep playback in a suitable
lifecycle owner and manage audio focus, noisy-device events and notification controls.
The demo enables ExoPlayer's audio focus handling and pause-on-disconnect behavior.
It pauses in `onStop` and releases in `onDestroy`. See the [device checks](device-checks.md).

## Deferred resolution

For a queue of single-file tracks with short-lived addresses, use `toDeferredMediaItem`.
The queue stores a provider and track ID. The Media3 loader calls `core.resolve` on each
open, including reopens after seeking. This happens whenever the player needs bytes,
which can include preloading a later item. The resolver keeps byte ranges and reports
the original placeholder as the reader URI.

```kotlin
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import app.qsmcore.QsmCore
import app.qsmcore.android.*
import app.qsmcore.catalog.Track

@UnstableApi
fun createDevicePlayer(context: Context, core: QsmCore, tracks: List<Track>): ExoPlayer {
    val sources = core.resolvingAudioSource(DefaultDataSource.Factory(context)) { key, uri ->
        key.provider == "local" && uri == MediaStoreProvider.contentUri(key.id)
    }
    val player = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(sources))
        .build()
    Media3Controller(player).load(tracks.map { it.toDeferredMediaItem() }, autoplay = false)
    return player
}
```

The example only accepts the expected local MediaStore URI. Choose a policy appropriate
to the provider and upstream, including any redirects. Set `timeoutMs` for the lookup
deadline (15 seconds by default). Read `AudioResolutionException.failure` for provider
and policy failures. Media3 loads data on worker threads. Never call this reader's
`open` on the main thread. A provider must cooperate with cancellation.

Use a separate media source for adaptive manifests, segmented streams and unrelated
URIs. When implementing a custom resolver, use `MediaId.playbackUri("myapp")` and
`mediaItem(...)`. The local ID is encoded as one path segment. Read it using
`uri.lastPathSegment`. Keep credentials out of media IDs, persistent metadata and logs.

## External engines

`ExternalEngine` binds a provider name, its `StateFlow<PlaybackSample>` and playback
callbacks. Each item uses a `provider:localId` media ID. Use
`SystemClock.elapsedRealtime()` for sample timestamps. Create an `ExternalSync` with a
main-looper player and its audio attributes, call `start()` once and `stop()` before
releasing the player. It assumes the native player handles audio focus and the
external engine takes focus when selected. Use a silent host timeline for external
sound. With `recover` configured, set `startupTimeoutMs` to an appropriate service
deadline. Repeated buffering notifications do not reissue play commands.

## Audio cache

The cache extensions expose unstable Media3 cache types. Opt in at the application
boundary. The host owns one `SimpleCache` per dedicated directory, its database and
the shutdown order. Give each account a separate namespace. Pass a stable key that
includes provider, track and quality in each `DataSpec`.

- `AdjustableLruEvictor(bytes)` evicts least recently touched spans. Call `resize(cache, bytes)` on IO.
- `cache.audioSource(upstream)` reads through Media3's cache. Set `allowWrites = false` for read-only access with an upstream fallback.
- `cache.containsCompleteAudio(key)` requires a known positive length and coverage of every byte.

Only cache content for which local storage is permitted. The host is responsible for
expiry and removing data when access ends. See the [instrumentation tests](../android-sample/src/androidTest/kotlin/app/qsmcore/sample/PlaybackTest.kt) for a full offline-read and eviction example.
