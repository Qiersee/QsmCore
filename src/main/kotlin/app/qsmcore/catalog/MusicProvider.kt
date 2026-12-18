package app.qsmcore.catalog

import app.qsmcore.lyrics.Lyrics

/** Stable error categories. Localize in the host. Do not log arbitrary provider causes. */
enum class Failure {
    UnknownProvider, Unsupported, NotFound, SignInRequired, PermissionRequired, Unavailable, Timeout, InvalidResponse
}

class ProviderException(val failure: Failure, cause: Throwable? = null) : Exception(failure.name, cause)

/**
 * A source implements only the capabilities it supports. Methods take provider-local IDs.
 * Calls can overlap. Implementations must be main-safe and propagate coroutine cancellation.
 * Applications own credentials, user consent, HTTP clients and lifecycle.
 */
interface MusicProvider {
    val id: String
    suspend fun search(query: String): List<Track>
    suspend fun track(id: String): Track = unsupported()
    suspend fun album(id: String): Album = unsupported()
    suspend fun artist(id: String): ArtistPage = unsupported()
    suspend fun playlist(id: String): Playlist = unsupported()
    suspend fun lyrics(id: String): Lyrics = unsupported()
    suspend fun resolve(id: String): AudioResource = unsupported()
}

private fun unsupported(): Nothing = throw ProviderException(Failure.Unsupported)
