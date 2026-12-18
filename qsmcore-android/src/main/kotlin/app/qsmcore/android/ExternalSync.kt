package app.qsmcore.android

import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.qsmcore.playback.ExternalCommand
import app.qsmcore.playback.ExternalSession
import app.qsmcore.playback.PlaybackSample
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Bind a provider to an external audio engine. Use provider:localId for Media3 IDs.
 * [playback] must use SystemClock.elapsedRealtime timestamps. [native] returns true when
 * the host plays this item itself. Enable stall recovery by providing [recover].
 */
class ExternalEngine(
    val provider: String,
    val playback: StateFlow<PlaybackSample>,
    val wantedTrackId: () -> String?,
    val play: (trackId: String, positionMs: Long) -> Unit,
    val resume: (trackId: String, positionMs: Long) -> Unit,
    val pause: () -> Unit,
    val seek: (positionMs: Long) -> Unit,
    val stop: () -> Unit,
    val native: (trackId: String) -> Boolean = { false },
    val recover: ((String, Long) -> Unit)? = null,
    val fail: (() -> Unit)? = null,
    val modeChanges: Flow<*>? = null,
    val startupTimeoutMs: Long = 30_000,
)

/**
 * Synchronizes external sound with a Media3 timeline. The host supplies the timeline media
 * source. Start and stop once on the main looper, stopping before releasing the player.
 */
class ExternalSync(
    private val player: Player,
    engines: List<ExternalEngine>,
    private val audioAttributes: AudioAttributes,
) : Player.Listener {
    private class Binding(val engine: ExternalEngine) {
        val session = ExternalSession(engine.startupTimeoutMs.takeIf { engine.recover != null })
    }

    private val bindings = engines.associate { it.provider to Binding(it) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var active = false
    private var closed = false
    private var external = false
    private var originalVolume = 1f
    private var lastMediaId: String? = null
    private var correction: Pair<String, Long>? = null

    init {
        require(bindings.size == engines.size) { "Duplicate external engine" }
        require(bindings.keys.none { it.isBlank() || ':' in it })
        require(player.applicationLooper == Looper.getMainLooper()) { "Main looper player required" }
    }

    fun start() {
        check(!closed && !active) { "ExternalSync can only start once" }
        active = true
        lastMediaId = player.currentMediaItem?.mediaId
        player.addListener(this)
        sync()
        scope.launch {
            while (true) {
                delay(1_000)
                val (binding, id) = current() ?: continue
                if (player.playWhenReady) {
                    dispatch(binding, binding.session.check(id, SystemClock.elapsedRealtime()))
                }
            }
        }
        bindings.values.forEach { binding ->
            scope.launch {
                binding.engine.playback.collect { sample ->
                    val (selected, id) = current() ?: return@collect
                    if (selected !== binding) return@collect
                    val command = binding.session.sample(
                        id, sample, player.currentPosition, SystemClock.elapsedRealtime(), binding.engine.wantedTrackId(),
                    )
                    dispatch(binding, command)
                }
            }
            binding.engine.modeChanges?.let { changes -> scope.launch { changes.collect { sync() } } }
        }
    }

    fun stop() {
        if (closed) return
        closed = true
        active = false
        player.removeListener(this)
        scope.cancel()
        bindings.values.forEach { dispatch(it, it.session.stop()) }
        updateAudioFocus(false)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        correction = null
        // A different track on the same engine can load directly. Two adjacent occurrences
        // of the same track need a restart because the external ID did not change.
        val repeated = lastMediaId != null && lastMediaId == mediaItem?.mediaId
        lastMediaId = mediaItem?.mediaId
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED ||
            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT ||
            (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && repeated)
        ) {
            bindings.values.forEach { dispatch(it, it.session.stop()) }
        }
        sync()
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = sync()
    override fun onPlaybackStateChanged(playbackState: Int) = sync()

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason != Player.DISCONTINUITY_REASON_SEEK) return
        val pending = correction
        correction = null
        if (pending != null && pending.first == player.currentMediaItem?.mediaId && pending.second == newPosition.positionMs) return
        val (binding, id) = current() ?: return
        dispatch(binding, binding.session.seek(id, newPosition.positionMs, SystemClock.elapsedRealtime()))
    }

    private fun current(): Pair<Binding, String>? {
        val mediaId = player.currentMediaItem?.mediaId ?: return null
        if (':' !in mediaId) return null
        val binding = bindings[mediaId.substringBefore(':')] ?: return null
        val id = mediaId.substringAfter(':')
        return if (binding.engine.native(id)) null else binding to id
    }

    private fun updateAudioFocus(useExternal: Boolean) {
        if (external == useExternal) return
        external = useExternal
        if (external) originalVolume = player.volume
        player.setAudioAttributes(audioAttributes, !external)
        player.volume = if (external) 0f else originalVolume
    }

    private fun sync() {
        if (!active) return
        val selected = current()
        updateAudioFocus(selected != null)
        for (other in bindings.values) {
            if (other !== selected?.first) dispatch(other, other.session.stop())
        }
        val (binding, id) = selected ?: return
        val play = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
        dispatch(binding, binding.session.sync(id, play, player.currentPosition, SystemClock.elapsedRealtime()))
    }

    private fun align(positionMs: Long) {
        val mediaId = player.currentMediaItem?.mediaId ?: return
        correction = mediaId to positionMs
        player.seekTo(positionMs)
    }

    private fun dispatch(binding: Binding, command: ExternalCommand?) {
        val engine = binding.engine
        when (command) {
            null -> Unit
            is ExternalCommand.Start -> engine.play(command.id, command.positionMs)
            is ExternalCommand.Resume -> engine.resume(command.id, command.positionMs)
            ExternalCommand.Pause -> engine.pause()
            ExternalCommand.Stop -> engine.stop()
            is ExternalCommand.Seek -> engine.seek(command.positionMs)
            is ExternalCommand.AlignHost -> align(command.positionMs)
            is ExternalCommand.Reload -> {
                engine.recover?.invoke(command.id, command.positionMs)
                align(command.positionMs)
            }
            is ExternalCommand.Stall -> {
                player.pause()
                engine.fail?.invoke()
                align(command.positionMs)
            }
            ExternalCommand.PauseHost -> player.pause()
        }
    }
}
