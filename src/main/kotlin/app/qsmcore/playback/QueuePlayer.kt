package app.qsmcore.playback

import kotlin.random.Random

/**
 * Port for a single-item audio backend. [start] opens the item and starts playing.
 * Return natural completion asynchronously to [QueuePlayer.onEnded] with the supplied token.
 * Never signal completion for a pause, seek or stop. [stop] must be idempotent.
 */
interface AudioOutput<T : Any> {
    val positionMs: Long
    fun start(item: T, positionMs: Long, token: Long)
    fun pause()
    fun resume()
    fun seekTo(positionMs: Long)
    fun stop()
}

/**
 * Queue owner for single-item outputs. For a backend with a native queue (e.g. Media3),
 * use its own [PlaybackController] implementation instead. Confine all commands and callbacks
 * to the same thread. Call [clear] before disposing the output.
 */
class QueuePlayer<T : Any>(
    private val output: AudioOutput<T>,
    private val random: Random = Random.Default,
) : PlaybackController<T> {
    // Identity, rather than item equality, distinguishes repeated occurrences.
    private class Slot<T>(var item: T)
    private val queue = mutableListOf<Slot<T>>()
    private val order = mutableListOf<Slot<T>>()
    private var current: Slot<T>? = null
    private var pendingPosition = 0L
    private var nextToken = 0L
    private var activeToken: Long? = null

    override val items: List<T> get() = queue.map { it.item }
    override val currentIndex: Int get() = current?.let { queue.indexOf(it) } ?: -1
    override val positionMs: Long get() =
        if (activeToken == null) pendingPosition else output.positionMs.coerceAtLeast(0)
    override var playWhenReady: Boolean = false
        private set
    override var repeatMode: RepeatMode = RepeatMode.Off
    override var shuffle: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                rebuildOrder()
            }
        }

    private fun rebuildOrder() {
        order.clear()
        order.addAll(queue)
        if (shuffle) {
            val selected = current ?: return
            order.remove(selected)
            order.shuffle(random)
            order.add(0, selected)
        }
    }

    override fun load(items: List<T>, startIndex: Int, positionMs: Long, autoplay: Boolean) {
        if (items.isEmpty()) return clear()
        require(startIndex in items.indices)
        clear()
        items.mapTo(queue) { Slot(it) }
        current = queue[startIndex]
        pendingPosition = positionMs.coerceAtLeast(0)
        rebuildOrder()
        if (autoplay) play()
    }

    override fun enqueue(items: List<T>, next: Boolean) {
        if (items.isEmpty()) return
        if (queue.isEmpty()) return load(items)
        val additions = items.map { Slot(it) }
        val here = checkNotNull(current)
        queue.addAll(if (next) queue.indexOf(here) + 1 else queue.size, additions)
        order.addAll(if (next) order.indexOf(here) + 1 else order.size, additions)
    }

    override fun play() {
        val selected = current ?: return
        if (playWhenReady) return
        if (activeToken == null) {
            val token = ++nextToken
            try {
                output.start(selected.item, pendingPosition, token)
                activeToken = token
            } catch (e: Exception) {
                try { output.stop() } catch (cleanup: Exception) { e.addSuppressed(cleanup) }
                throw e
            }
        } else {
            output.resume()
        }
        playWhenReady = true
    }

    override fun pause() {
        if (!playWhenReady) return
        output.pause()
        playWhenReady = false
    }

    override fun seekTo(positionMs: Long) {
        if (current == null) return
        val target = positionMs.coerceAtLeast(0)
        if (activeToken == null) pendingPosition = target else output.seekTo(target)
    }

    private fun select(slot: Slot<T>, autoplay: Boolean, position: Long = 0L) {
        stopOutput()
        current = slot
        pendingPosition = position
        if (autoplay) play()
    }

    override fun playAt(index: Int) {
        require(index in queue.indices)
        select(queue[index], true)
    }

    private fun adjacent(step: Int): Slot<T>? {
        val here = current ?: return null
        val target = order.indexOf(here) + step
        return order.getOrNull(target) ?: when {
            repeatMode != RepeatMode.All -> null
            step > 0 -> order.first()
            else -> order.last()
        }
    }

    override fun next() {
        adjacent(1)?.let { select(it, playWhenReady) }
    }

    override fun previous() {
        val target = adjacent(-1) ?: return seekTo(0)
        select(target, playWhenReady)
    }

    /** Ignores late callbacks for replaced items. Repeat-one only affects natural completion. */
    fun onEnded(token: Long) {
        if (!playWhenReady || token != activeToken) return
        val target = if (repeatMode == RepeatMode.One) current else adjacent(1)
        if (target == null) {
            stopOutput()
            pendingPosition = 0
        } else {
            select(target, true)
        }
    }

    override fun move(from: Int, to: Int) {
        require(from in queue.indices && to in queue.indices)
        if (from == to) return
        queue.add(to, queue.removeAt(from))
        if (!shuffle) rebuildOrder()
    }

    override fun removeAt(index: Int) {
        require(index in queue.indices)
        val removed = queue[index]
        if (queue.size == 1) return clear()
        val selected = removed === current
        val following = if (selected) adjacent(1) else null
        val continuePlaying = playWhenReady && following != null
        // A backend may fail to stop. Keep its slot addressable until it has stopped.
        if (selected) stopOutput()
        queue.removeAt(index)
        order.remove(removed)
        if (selected) select(following ?: order.last(), continuePlaying)
    }

    override fun replaceCurrent(item: T) {
        val selected = current ?: return
        val position = positionMs
        val autoplay = playWhenReady
        stopOutput()
        selected.item = item
        pendingPosition = position
        if (autoplay) play()
    }

    override fun reload() {
        current?.let { select(it, playWhenReady, positionMs) }
    }

    private fun stopOutput() {
        if (activeToken != null) output.stop()
        activeToken = null
        playWhenReady = false
    }

    override fun clear() {
        stopOutput()
        current = null
        queue.clear()
        order.clear()
        pendingPosition = 0
    }
}
