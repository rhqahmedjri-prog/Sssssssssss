package com.ahmed.majra

import com.ahmed.majra.download.QueueOrdering
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueOrderingTest {
    private val queued = listOf(3L to 30L, 1L to 10L, 2L to 20L)

    @Test fun lowestPositionFirstAndLimitedBySlots() {
        assertEquals(listOf(1L, 2L), QueueOrdering.nextRunnable(queued, 2))
        assertTrue(QueueOrdering.nextRunnable(queued, 0).isEmpty())
        assertTrue(QueueOrdering.nextRunnable(queued, -1).isEmpty())
    }

    @Test fun moveDownSwapsTwoItems() {
        val changes = QueueOrdering.move(queued, 1L, +1).toMap()
        assertEquals(20L, changes[1L])
        assertEquals(10L, changes[2L])
        assertEquals(2, changes.size)
    }

    @Test fun moveUpAtTopDoesNothing() {
        assertTrue(QueueOrdering.move(queued, 1L, -1).isEmpty())
    }

    @Test fun moveWorksEvenWhenPositionsAreEqual() {
        val same = listOf(1L to 5L, 2L to 5L)
        val changes = QueueOrdering.move(same, 2L, -1).toMap()
        val final = same.associate { it.first to (changes[it.first] ?: it.second) }
        assertTrue(final.getValue(2L) < final.getValue(1L))
    }

    @Test fun unknownIdDoesNothing() {
        assertTrue(QueueOrdering.move(queued, 99L, 1).isEmpty())
    }

    @Test fun displayRanks() {
        assertEquals(0, QueueOrdering.displayRank("DOWNLOADING"))
        assertEquals(1, QueueOrdering.displayRank("QUEUED"))
        assertEquals(1, QueueOrdering.displayRank("PAUSED"))
        assertEquals(2, QueueOrdering.displayRank("DONE"))
        assertEquals(2, QueueOrdering.displayRank("FAILED"))
    }
}
