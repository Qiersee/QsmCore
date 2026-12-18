package app.qsmcore.catalog

/** Operations in addition to search, which every MusicProvider implements. */
enum class ProviderCapability { TRACK, ALBUM, ARTIST, PLAYLIST, LYRICS, RESOLVE }

/**
 * Optional contract for providers that can describe their operations without I/O.
 * Keep the set stable for this provider instance. An empty set means search only.
 * A supported operation can still require sign-in, permission or a particular item.
 */
interface DescribedMusicProvider : MusicProvider {
    val capabilities: Set<ProviderCapability>
}
