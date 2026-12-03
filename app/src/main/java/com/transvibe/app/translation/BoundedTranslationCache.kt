package com.transvibe.app.translation

/** Access-ordered, bounded cache. Dispose before creating a replacement so
 * resource owners never temporarily exceed the configured capacity. */
internal class BoundedTranslationCache<K, V : Any>(
    private val capacity: Int,
    private val dispose: (V) -> Unit = {}
) {
    init { require(capacity > 0) }
    private val entries = LinkedHashMap<K, V>(capacity, 0.75f, true)

    @Synchronized
    fun get(key: K): V? = entries[key]

    @Synchronized
    fun getOrCreate(key: K, create: () -> V): V {
        entries[key]?.let { return it }
        if (entries.size >= capacity) {
            val oldest = entries.entries.iterator()
            val value = oldest.next().value
            oldest.remove()
            dispose(value)
        }
        return create().also { entries[key] = it }
    }

    @Synchronized
    fun clear() {
        val values = entries.values.toList()
        entries.clear()
        values.forEach(dispose)
    }
}
