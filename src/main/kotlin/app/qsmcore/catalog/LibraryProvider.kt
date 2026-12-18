package app.qsmcore.catalog

import app.qsmcore.lyrics.Lyrics
import app.qsmcore.search.normalizeTerm
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class LibraryEntry(
    val track: Track,
    val audio: AudioResource,
    val lyrics: Lyrics = Lyrics.Empty,
)

/**
 * A searchable snapshot of a small library. Audio stays in the supplied files or URIs.
 * Use provider-local album and artist IDs to group tracks. Playlist order and duplicates survive.
 */
class LibraryProvider(
    override val id: String,
    entries: Iterable<LibraryEntry>,
    playlists: Iterable<Playlist> = emptyList(),
) : DescribedMusicProvider {
    override val capabilities: Set<ProviderCapability>
        get() = ProviderCapability.entries.toSet()

    private val items = linkedMapOf<String, LibraryEntry>()
    private val lists = linkedMapOf<String, Playlist>()
    @Volatile private var index: List<Pair<Track, String>>? = null

    init {
        requireProviderName(id)
        for (entry in entries) {
            val track = entry.track
            require(track.key.provider == id) { "Library contains a track from another provider" }
            require(items.put(track.key.id, entry) == null) { "Duplicate local track ID" }
        }
        for (list in playlists) {
            require(list.key.provider == id) { "Playlist belongs to another provider" }
            val tracks = list.tracks.map {
                require(it.key.provider == id && it.key.id in items) { "Unknown playlist track" }
                items.getValue(it.key.id).track
            }
            require(lists.put(list.key.id, list.copy(tracks = tracks)) == null) { "Duplicate playlist ID" }
        }
    }

    private fun entry(id: String) = items[id] ?: throw ProviderException(Failure.NotFound)

    override suspend fun track(id: String): Track = entry(id).track
    override suspend fun lyrics(id: String): Lyrics = entry(id).lyrics
    override suspend fun resolve(id: String): AudioResource = entry(id).audio
    override suspend fun playlist(id: String): Playlist = lists[id] ?: throw ProviderException(Failure.NotFound)

    override suspend fun search(query: String): List<Track> {
        val terms = query.split(Regex("\\s+")).map(::normalizeTerm).filter { it.isNotBlank() }
        if (terms.isEmpty()) return emptyList()
        // Listing a device library should not normalize every title. Publish a complete
        // index only after the first search. Concurrent callers may build identical copies.
        val context = currentCoroutineContext()
        val rows = index ?: items.values.map { entry ->
            context.ensureActive()
            val song = entry.track
            song to listOfNotNull(song.title, song.artistText, song.album).joinToString(" ", transform = ::normalizeTerm)
        }.also { index = it }
        return rows.mapNotNull { (song, text) ->
            context.ensureActive()
            song.takeIf { terms.all(text::contains) }
        }
    }

    override suspend fun album(id: String): Album {
        val tracks = items.values.mapNotNull { it.track.takeIf { song -> song.albumId == id } }
        val first = tracks.firstOrNull() ?: throw ProviderException(Failure.NotFound)
        return Album(MediaId(this.id, id), first.album.orEmpty(), tracks)
    }

    override suspend fun artist(id: String): ArtistPage {
        val tracks = items.values.mapNotNull { it.track.takeIf { song -> song.artists.any { it.id == id } } }
        val first = tracks.firstOrNull() ?: throw ProviderException(Failure.NotFound)
        val name = first.artists.first { it.id == id }.name
        return ArtistPage(MediaId(this.id, id), name, tracks)
    }
}
