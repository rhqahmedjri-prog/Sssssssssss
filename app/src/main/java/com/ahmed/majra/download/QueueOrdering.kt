package com.ahmed.majra.download

import com.ahmed.majra.data.DState

/** Pure queue logic (unit tested). */
object QueueOrdering {
    /** ids to start now: lowest position first, at most [slots]. */
    fun nextRunnable(queued: List<Pair<Long, Long>>, slots: Int): List<Long> =
        if (slots <= 0) emptyList()
        else queued.sortedWith(compareBy({ it.second }, { it.first })).take(slots).map { it.first }

    /**
     * Moves one queued item up (delta = -1) or down (+1).
     * Input/Output: (id, position) pairs. Returns only the pairs whose position changed.
     */
    fun move(queued: List<Pair<Long, Long>>, id: Long, delta: Int): List<Pair<Long, Long>> {
        val sorted = queued.sortedWith(compareBy({ it.second }, { it.first }))
        val from = sorted.indexOfFirst { it.first == id }
        if (from < 0) return emptyList()
        val to = (from + delta).coerceIn(0, sorted.lastIndex)
        if (to == from) return emptyList()
        // Re-number the whole queue sequentially so equal positions can never block a swap.
        val order = sorted.map { it.first }.toMutableList()
        order.add(to, order.removeAt(from))
        val basePositions = sorted.map { it.second }.sorted()
        val newPositions = if (basePositions.toSet().size == basePositions.size) basePositions
        else List(order.size) { basePositions.first() + it }
        val result = ArrayList<Pair<Long, Long>>()
        val old = sorted.associate { it.first to it.second }
        order.forEachIndexed { i, itemId -> if (old[itemId] != newPositions[i]) result += itemId to newPositions[i] }
        return result
    }

    /** Sort rank for the list screen: running first, then waiting, then history. */
    fun displayRank(state: String): Int = when (state) {
        DState.FETCHING, DState.DOWNLOADING, DState.MERGING, DState.CONVERTING, DState.SAVING -> 0
        DState.QUEUED, DState.WAITING_NETWORK, DState.PAUSED -> 1
        else -> 2
    }
}
