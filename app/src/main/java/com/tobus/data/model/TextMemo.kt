package com.tobus.data.model

/**
 * Remembers the results of a pure text function, dropping the least recently used ones beyond [maxEntries].
 *
 * Why: the alerts dialog cleans and deduplicates the notices again every time it opens, on the thread that draws
 * the opening animation. The very same strings were already processed in background when the feed was downloaded,
 * but the regexes ran again and froze the animation (about 26 of the 36 ms of data work on a fast emulator).
 *
 * Only use it for functions whose result depends on nothing but the input: never on time, language or settings.
 * Thread-safe: the feed is parsed in background while the UI reads. [compute] runs outside the lock, so the UI never
 * waits for a background parse; at worst two threads compute the same value once.
 */
internal class TextMemo(
    private val maxEntries: Int,
    private val compute: (String) -> String,
) {
    private val entries = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > maxEntries
    }

    val size: Int
        get() = synchronized(entries) { entries.size }

    operator fun get(input: String): String {
        synchronized(entries) { entries[input] }?.let { return it }
        val result = compute(input)
        // An unchanged text keeps the same instance, so it is not held in memory twice.
        val stored = if (result == input) input else result
        synchronized(entries) { entries[input] = stored }
        return stored
    }
}
