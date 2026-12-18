package app.qsmcore.playback

/** The action a platform adapter should take after an external player or host event. */
sealed interface ExternalCommand {
    data class Start(val id: String, val positionMs: Long) : ExternalCommand
    data class Resume(val id: String, val positionMs: Long) : ExternalCommand
    data object Pause : ExternalCommand
    data object Stop : ExternalCommand
    data class Seek(val positionMs: Long) : ExternalCommand
    data class AlignHost(val positionMs: Long) : ExternalCommand
    data class Reload(val id: String, val positionMs: Long) : ExternalCommand
    data class Stall(val positionMs: Long) : ExternalCommand
    data object PauseHost : ExternalCommand
}

/**
 * A single external audio engine synchronized to a host timeline. No Android or SDK calls.
 * Send events serially, using the same monotonic millisecond clock for host and sample times.
 * A null [startupTimeoutMs] disables stall detection and allows alternate regional IDs
 * when the engine confirms it is still trying to play the requested recording.
 */
class ExternalSession(
    private val startupTimeoutMs: Long? = null,
    private val maxDriftMs: Long = 1_500,
) {
    private val progress = PlaybackProgress()
    private var loaded: String? = null
    private var playing = false
    private var since = 0L
    private var lastSample = 0L

    init {
        require(startupTimeoutMs == null || startupTimeoutMs > 0)
        require(maxDriftMs >= 0)
    }

    private fun reset(now: Long, positionMs: Long) {
        since = now
        lastSample = 0L
        progress.start(now, positionMs)
    }

    /** Use null when another engine takes over. Do not acquire a remote session on silent restore. */
    fun sync(id: String?, wantsSound: Boolean, positionMs: Long, now: Long): ExternalCommand? {
        if (id == null) return stop()
        if (!wantsSound) {
            if (!playing) return null
            playing = false
            return ExternalCommand.Pause
        }
        if (playing && loaded == id) return null
        val resume = loaded == id
        playing = true
        loaded = id
        val position = positionMs.coerceAtLeast(0)
        reset(now, position)
        return if (resume) ExternalCommand.Resume(id, position) else ExternalCommand.Start(id, position)
    }

    fun stop(): ExternalCommand? {
        if (loaded == null) return null
        loaded = null
        playing = false
        return ExternalCommand.Stop
    }

    /** Only user seeks are forwarded. Never call for the adapter's own clock correction. */
    fun seek(id: String, positionMs: Long, now: Long): ExternalCommand? {
        if (loaded != id) return null
        val position = positionMs.coerceAtLeast(0)
        reset(now, position)
        return ExternalCommand.Seek(position)
    }

    fun sample(
        id: String,
        sample: PlaybackSample,
        hostPositionMs: Long,
        now: Long,
        requestedId: String? = null,
    ): ExternalCommand? {
        if (!playing || loaded != id) return null
        if (sample.at != 0L && (sample.at < since || sample.at <= lastSample || sample.at > now)) return null
        if (sample.failed) {
            if (sample.trackId != null && sample.trackId != id) return null
            return ExternalCommand.PauseHost
        }
        if (sample.paused || sample.trackId == null || sample.at == 0L || sample.positionMs < 0) return null
        if (sample.trackId != id && (startupTimeoutMs != null || requestedId != id)) return null
        lastSample = sample.at
        if (startupTimeoutMs != null && !progress.sample(sample.at, sample.positionMs)) return null
        val elapsed = now - sample.at
        val estimate = sample.positionMs + elapsed.coerceAtMost(Long.MAX_VALUE - sample.positionMs)
        val target = if (sample.durationMs > 0) estimate.coerceAtMost(sample.durationMs) else estimate
        return if (kotlin.math.abs(hostPositionMs.coerceAtLeast(0) - target) > maxDriftMs) {
            ExternalCommand.AlignHost(target)
        } else null
    }

    /** Check only while the host wants playback. A retry preserves the last confirmed position. */
    fun check(id: String, now: Long): ExternalCommand? {
        val timeout = startupTimeoutMs ?: return null
        if (!playing || loaded != id) return null
        return when (progress.check(now, timeout)) {
            PlaybackProgress.Action.WAIT -> null
            PlaybackProgress.Action.RELOAD -> {
                since = now
                ExternalCommand.Reload(id, progress.position)
            }
            PlaybackProgress.Action.PAUSE -> ExternalCommand.Stall(progress.position)
        }
    }
}
