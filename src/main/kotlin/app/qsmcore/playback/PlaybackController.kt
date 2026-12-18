package app.qsmcore.playback

enum class RepeatMode {
    Off, All, One;

    fun next(): RepeatMode = when (this) {
        Off -> All
        All -> One
        One -> Off
    }
}

/**
 * Single-owner queue commands. Call on the backend's owner thread.
 * Times are milliseconds, indices are zero-based. Loading an empty list clears the queue.
 * Enqueuing into an empty player starts playback. Negative positions are clamped to zero.
 */
interface PlaybackController<T : Any> {
    val items: List<T>
    val currentIndex: Int
    val positionMs: Long
    val playWhenReady: Boolean
    var repeatMode: RepeatMode
    var shuffle: Boolean

    fun load(items: List<T>, startIndex: Int = 0, positionMs: Long = 0, autoplay: Boolean = true)
    fun enqueue(items: List<T>, next: Boolean = false)
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
    fun playAt(index: Int)
    fun next()
    fun previous()
    fun move(from: Int, to: Int)
    fun removeAt(index: Int)
    fun replaceCurrent(item: T)
    fun reload()
    fun clear()

    fun play(item: T) = load(listOf(item))
    fun cycleRepeat() { repeatMode = repeatMode.next() }
}

/** A filtered playlist retaining the selected occurrence, even if the same track appears twice. */
data class QueueSelection<T>(val items: List<T>, val index: Int)

/** If the selected row is unavailable, use the first remaining row. Returns null for an empty result. */
fun <T> selectQueue(
    items: List<T>,
    index: Int,
    allowed: (T) -> Boolean,
): QueueSelection<T>? {
    val selected = ArrayList<T>(items.size)
    var mapped = 0
    items.forEachIndexed { i, item ->
        if (allowed(item)) {
            if (i == index) mapped = selected.size
            selected.add(item)
        }
    }
    return if (selected.isEmpty()) null else QueueSelection(selected, mapped)
}
