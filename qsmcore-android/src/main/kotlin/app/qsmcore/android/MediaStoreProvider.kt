package app.qsmcore.android

import android.content.ContentResolver
import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import app.qsmcore.catalog.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Read-only snapshot of music visible to the calling app. The host owns permission requests.
 * Scan again when the media library or permission changes. No paths or audio bytes are copied.
 */
class MediaStoreProvider private constructor(
    val tracks: List<Track>,
    private val provider: LibraryProvider,
) : DescribedMusicProvider by provider {
    override suspend fun search(query: String): List<Track> = withContext(Dispatchers.Default) {
        provider.search(query)
    }

    override suspend fun album(id: String): Album = withContext(Dispatchers.Default) { provider.album(id) }

    override suspend fun artist(id: String): ArtistPage = withContext(Dispatchers.Default) { provider.artist(id) }

    companion object {
        private val albumArt = Uri.parse("content://media/external/audio/albumart")

        /** A stable content URI for a local ID. The caller still needs read permission. */
        fun contentUri(id: String): Uri? = id.toLongOrNull()?.takeIf { it >= 0 }?.let {
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
        }

        /**
         * The synthetic playlist "all" follows MediaStore's most-recently-added order.
         * Album and artist lookups use their corresponding MediaStore IDs.
         */
        suspend fun scan(
            resolver: ContentResolver,
            id: String = "local",
            minimumDurationMs: Long = 0,
            unknownArtist: String = "",
        ): MediaStoreProvider = withContext(Dispatchers.IO) {
            require(minimumDurationMs >= 0)
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ARTIST_ID,
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= ?"
            val entries = mutableListOf<LibraryEntry>()
            val all = MediaId(id, "all")
            try {
                resolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection,
                    arrayOf(minimumDurationMs.toString()), "${MediaStore.Audio.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val columns = projection.map { cursor.getColumnIndex(it) }
                    if (columns.any { it < 0 }) throw ProviderException(Failure.InvalidResponse)
                    fun value(i: Int) = cursor.getString(columns[i])?.takeUnless {
                        it.isBlank() || it == "<unknown>"
                    }
                    fun number(i: Int): Long? = if (cursor.isNull(columns[i])) null else cursor.getLong(columns[i])
                    val context = currentCoroutineContext()
                    while (cursor.moveToNext()) {
                        context.ensureActive()
                        val local = number(0)?.toString() ?: continue
                        val uri = contentUri(local) ?: continue
                        val name = value(1) ?: continue
                        val albumId = number(4)?.takeIf { it > 0 }
                        val artistId = number(6)?.takeIf { it > 0 }
                        val track = Track(
                            MediaId(id, local), name,
                            listOf(Artist(value(2) ?: unknownArtist, artistId?.toString())),
                            (number(5) ?: 0L).coerceAtLeast(0), value(3), albumId?.toString(),
                            albumId?.let { ContentUris.withAppendedId(albumArt, it).toString() },
                        )
                        entries.add(LibraryEntry(track, AudioResource(uri.toString())))
                    }
                } ?: throw ProviderException(Failure.Unavailable)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                throw ProviderException(Failure.PermissionRequired, e)
            } catch (e: RuntimeException) {
                // The external volume may still be mounting or may have been detached.
                throw ProviderException(Failure.Unavailable, e)
            }
            val tracks = entries.map { it.track }
            val playlist = Playlist(all, "All", tracks)
            MediaStoreProvider(tracks, LibraryProvider(id, entries, listOf(playlist)))
        }
    }
}
