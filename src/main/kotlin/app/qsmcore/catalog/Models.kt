package app.qsmcore.catalog

private val providerName = Regex("[a-z][a-z0-9._-]{0,63}")

internal fun requireProviderName(name: String) {
    require(providerName.matches(name)) { "Provider names must match $providerName" }
}

/** Provider-scoped opaque ID. Only the first colon separates the provider from its local ID. */
data class MediaId(val provider: String, val id: String) {
    init {
        requireProviderName(provider)
        require(id.isNotBlank()) { "A local ID is required" }
    }

    override fun toString(): String = "$provider:$id"

    companion object {
        fun parse(value: String): MediaId {
            require(':' in value) { "Expected a provider-scoped ID" }
            return MediaId(value.substringBefore(':'), value.substringAfter(':'))
        }
    }
}

/** Local artist IDs are scoped to the track's provider. Omit the ID for display-only credits. */
data class Artist(val name: String, val id: String? = null)

data class Track(
    val key: MediaId,
    val title: String,
    val artists: List<Artist> = emptyList(),
    val durationMs: Long = 0,
    val album: String? = null,
    val albumId: String? = null,
    val artworkUri: String? = null,
) {
    init {
        require(durationMs >= 0) { "Use zero for unknown duration" }
    }

    val artistText: String get() = artists.joinToString(" / ") { it.name }
}

data class Album(val key: MediaId, val title: String, val tracks: List<Track>)
data class ArtistPage(val key: MediaId, val name: String, val tracks: List<Track>)
data class Playlist(val key: MediaId, val title: String, val tracks: List<Track>)

/**
 * Resolved just before loading a song. The host decides which URI schemes are allowed.
 * Never store a short-lived playback URI as a track ID.
 */
class AudioResource(val uri: String, val mimeType: String? = null) {
    init {
        require(uri.isNotBlank()) { "An audio URI is required" }
    }

    // A signed URI can contain private query parameters.
    override fun toString(): String = "AudioResource(<redacted>)"
}
