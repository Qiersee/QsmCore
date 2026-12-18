package example

import app.qsmcore.catalog.*
import app.qsmcore.lyrics.Lyrics
import app.qsmcore.lyrics.LyricsParser

/** Replace the fixture functions with calls to your own catalog. No SDK internals required. */
class ExampleProvider(
    private val find: suspend (String) -> List<Row>,
    private val lookup: suspend (String) -> Row?,
    private val open: suspend (String) -> AudioResource,
) : DescribedMusicProvider {
    data class Row(val localId: String, val title: String, val lrc: String?)
    override val id = "example"
    override val capabilities = setOf(
        ProviderCapability.TRACK, ProviderCapability.LYRICS, ProviderCapability.RESOLVE
    )

    private fun Row.toTrack() = Track(MediaId(id, localId), title)
    private suspend fun row(key: String) = lookup(key) ?: throw ProviderException(Failure.NotFound)

    override suspend fun search(query: String) = find(query).map { it.toTrack() }
    override suspend fun track(id: String) = row(id).toTrack()
    override suspend fun lyrics(id: String) = row(id).lrc?.let { LyricsParser.parse(it) } ?: Lyrics.Empty
    override suspend fun resolve(id: String) = open(id)
}
