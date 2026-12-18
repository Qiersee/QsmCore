package app.qsmcore.playback

/** Round-robin order with no implicit deduplication. Use distinctBy to build a unique queue. */
fun <T> interleave(lists: Iterable<Iterable<T>>): Sequence<T> = sequence {
    val active = lists.map { it.iterator() }.toMutableList()
    while (active.isNotEmpty()) {
        val iterators = active.iterator()
        while (iterators.hasNext()) {
            val row = iterators.next()
            if (row.hasNext()) yield(row.next()) else iterators.remove()
        }
    }
}
