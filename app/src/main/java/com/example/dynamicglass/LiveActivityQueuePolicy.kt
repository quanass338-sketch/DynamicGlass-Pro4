package com.example.dynamicglass

/**
 * Bounded in-memory queue for independent live activities.
 * It stores only current-session snapshots and never persists activity text.
 */
class LiveActivityQueuePolicy(private val capacity: Int = 8) {
    data class Entry(
        val snapshot: LiveActivityStore.Snapshot,
        val expiresAt: Long,
        val terminal: Boolean
    )

    private val entries = LinkedHashMap<String, Entry>()

    fun upsert(
        snapshot: LiveActivityStore.Snapshot,
        expiresAt: Long,
        terminal: Boolean,
        now: Long
    ): Boolean {
        removeExpired(now)
        val key = key(snapshot.packageName, snapshot.category)
        val previous = entries[key]
        if (previous != null && previous.terminal && now < previous.expiresAt && !terminal) return false
        if (previous != null && previous.terminal && now < previous.expiresAt && terminal) return false

        entries[key] = Entry(snapshot, expiresAt, terminal)
        while (entries.size > capacity.coerceAtLeast(1)) {
            val victim = entries.entries.minWithOrNull(
                compareBy<Map.Entry<String, Entry>> { priority(it.value.snapshot.category) }
                    .thenBy { it.value.snapshot.updatedAt }
            ) ?: break
            entries.remove(victim.key)
        }
        return key in entries
    }

    fun snapshots(now: Long): List<LiveActivityStore.Snapshot> {
        // Read-only snapshots must not consume expiry records: the store's
        // scheduled expiry callback owns removal and listener notification.
        return entries.values
            .filter { now < it.expiresAt }
            .sortedWith(
                compareByDescending<Entry> { priority(it.snapshot.category) }
                    .thenByDescending { it.snapshot.updatedAt }
            )
            .map { it.snapshot }
    }

    fun removeExpired(now: Long): Boolean {
        val expired = entries.filterValues { now >= it.expiresAt }.keys.toList()
        expired.forEach(entries::remove)
        return expired.isNotEmpty()
    }

    fun removePackage(packageName: String): Boolean {
        val keys = entries.filterValues { it.snapshot.packageName == packageName }.keys.toList()
        keys.forEach(entries::remove)
        return keys.isNotEmpty()
    }

    fun nextExpiryAt(): Long? = entries.values.minOfOrNull { it.expiresAt }

    fun clear(): Boolean {
        if (entries.isEmpty()) return false
        entries.clear()
        return true
    }

    private fun key(packageName: String, category: String) = "$packageName|$category"

    private fun priority(category: String): Int = when {
        category.contains("导航") -> 4
        category.contains("打车") -> 3
        category.contains("外卖") -> 2
        category.contains("音乐") -> 1
        else -> 0
    }
}
