package app.qsmcore.android

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import app.qsmcore.catalog.AudioResource
import app.qsmcore.catalog.MediaId
import app.qsmcore.catalog.Track
import app.qsmcore.playback.PlaybackController
import app.qsmcore.playback.RepeatMode

/**
 * A stateless controller over a local Media3 player or a MediaController. Use the player's
 * application looper. The host owns the player and observes state via Player.Listener.
 */
class Media3Controller(private val player: Player) : PlaybackController<MediaItem> {
    override val items: List<MediaItem> get() = List(player.mediaItemCount, player::getMediaItemAt)
    override val currentIndex: Int get() = if (player.mediaItemCount == 0) -1 else player.currentMediaItemIndex
    override val positionMs: Long get() = player.currentPosition.coerceAtLeast(0)
    override val playWhenReady: Boolean get() = player.playWhenReady
    override var shuffle: Boolean
        get() = player.shuffleModeEnabled
        set(value) { player.shuffleModeEnabled = value }
    override var repeatMode: RepeatMode
        get() = when (player.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatMode.One
            Player.REPEAT_MODE_ALL -> RepeatMode.All
            else -> RepeatMode.Off
        }
        set(value) {
            player.repeatMode = when (value) {
                RepeatMode.Off -> Player.REPEAT_MODE_OFF
                RepeatMode.All -> Player.REPEAT_MODE_ALL
                RepeatMode.One -> Player.REPEAT_MODE_ONE
            }
        }

    override fun load(items: List<MediaItem>, startIndex: Int, positionMs: Long, autoplay: Boolean) {
        if (items.isEmpty()) return clear()
        require(startIndex in items.indices)
        if (!autoplay) {
            player.pause()
            if (player.playbackState != Player.STATE_IDLE) player.stop()
        }
        player.setMediaItems(items, startIndex, positionMs.coerceAtLeast(0))
        if (autoplay) {
            player.prepare()
            player.play()
        }
    }

    override fun enqueue(items: List<MediaItem>, next: Boolean) {
        if (items.isEmpty()) return
        if (player.mediaItemCount == 0) return load(items)
        player.addMediaItems(if (next) currentIndex + 1 else player.mediaItemCount, items)
    }

    override fun play() {
        if (player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) {
        if (player.mediaItemCount > 0) player.seekTo(positionMs.coerceAtLeast(0))
    }

    override fun playAt(index: Int) {
        require(index in 0 until player.mediaItemCount)
        player.seekTo(index, 0L)
        play()
    }

    override fun next() = player.seekToNextMediaItem()
    override fun previous() = player.seekToPrevious()

    override fun move(from: Int, to: Int) {
        val indices = 0 until player.mediaItemCount
        require(from in indices && to in indices)
        if (from != to) player.moveMediaItem(from, to)
    }

    override fun removeAt(index: Int) {
        require(index in 0 until player.mediaItemCount)
        player.removeMediaItem(index)
    }

    override fun replaceCurrent(item: MediaItem) = restart(item)
    override fun reload() = restart(null)

    private fun restart(replacement: MediaItem?) {
        val index = currentIndex
        if (index !in 0 until player.mediaItemCount) return
        val position = positionMs
        val autoplay = playWhenReady
        val updated = List(player.mediaItemCount) { i ->
            if (i == index && replacement != null) replacement else player.getMediaItemAt(i)
        }
        player.setMediaItems(updated, index, position)
        player.prepare()
        if (autoplay) player.play()
    }

    override fun clear() {
        player.pause()
        player.clearMediaItems()
    }
}

/** Encodes the entire local ID as one URI path segment, even when it contains #, / or ?. */
fun MediaId.playbackUri(scheme: String, durationMs: Long? = null): Uri =
    Uri.Builder().scheme(scheme).authority(provider).appendPath(id).apply {
        if (durationMs != null) appendQueryParameter("d", durationMs.toString())
    }.build()

/** Converts a resolved SDK track into a playable Media3 item. */
fun Track.toMediaItem(resource: AudioResource): MediaItem = mediaItem(
    key.toString(), Uri.parse(resource.uri), title, artistText, album, artworkUri, resource.mimeType,
)

/** For hosts that already own their track model or use a deferred resolving data source. */
fun mediaItem(
    id: String,
    uri: Uri,
    title: String,
    artist: String,
    album: String? = null,
    artworkUri: String? = null,
    mimeType: String? = null,
): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(uri)
    .setMimeType(mimeType)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(artworkUri?.let(Uri::parse))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build(),
    )
    .build()
