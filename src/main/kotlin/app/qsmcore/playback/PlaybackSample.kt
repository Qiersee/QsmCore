package app.qsmcore.playback

/** A snapshot reported by an external audio engine. Use the provider-local track ID. */
data class PlaybackSample(
    val trackId: String? = null,
    val paused: Boolean = true,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** Monotonic time in milliseconds when this position was observed. Zero means unknown. */
    val at: Long = 0,
    val failed: Boolean = false,
)
