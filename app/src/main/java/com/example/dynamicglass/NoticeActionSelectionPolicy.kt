package com.example.dynamicglass

/** Selects the two visible notification actions without hiding a later reply action. */
internal object NoticeActionSelectionPolicy {
    fun selectIndices(requiresReply: List<Boolean>, maxActions: Int): List<Int> {
        if (maxActions <= 0 || requiresReply.isEmpty()) return emptyList()
        return requiresReply.indices
            .sortedWith(compareByDescending<Int> { requiresReply[it] }.thenBy { it })
            .take(maxActions)
    }
}
