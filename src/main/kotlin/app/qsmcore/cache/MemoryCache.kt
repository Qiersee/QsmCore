package app.qsmcore.cache

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Bounded, thread-safe, access-ordered memory cache. Expiry is measured from insertion.
 * [clear] also invalidates outstanding loads. Loaders never run under a lock.
 * Concurrent misses may run more than once, so use idempotent loaders.
 */
class MemoryCache<K : Any, V : Any>(
    private val capacity: Int,
    private val ttlMs: Long,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private data class Cell<V>(val value: V, val at: Long)

    private val values = LinkedHashMap<K, Cell<V>>(16, 0.75f, true)
    private var generation = 0L

    init {
        require(capacity >= 0) { "Capacity must be nonnegative" }
        require(ttlMs > 0) { "TTL must be positive" }
    }

    @Synchronized
    operator fun get(key: K): V? {
        val cell = values[key] ?: return null
        if (clockMs() - cell.at < ttlMs) return cell.value
        values.remove(key)
        return null
    }

    @Synchronized
    operator fun set(key: K, value: V) {
        if (capacity == 0) return
        values[key] = Cell(value, clockMs())
        if (values.size > capacity) values.remove(values.keys.first())
    }

    suspend fun getOrLoad(key: K, loader: suspend () -> V): V {
        currentCoroutineContext().ensureActive()
        val start = synchronized(this) {
            get(key)?.let { return it }
            generation
        }
        val result = loader()
        currentCoroutineContext().ensureActive()
        synchronized(this) {
            if (generation == start && get(key) == null) set(key, result)
        }
        return result
    }

    @Synchronized
    fun clear() {
        values.clear()
        generation++
    }
}
