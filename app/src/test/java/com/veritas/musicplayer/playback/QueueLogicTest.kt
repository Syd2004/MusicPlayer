package com.veritas.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueLogicTest {

    @Test
    fun enqueueNextAndEndRespectCurrentIndex() {
        val current = listOf(10L, 20L, 30L)
        assertEquals(
            listOf(10L, 99L, 100L, 20L, 30L),
            QueueLogic.enqueue(current, currentIndex = 0, newItems = listOf(99L, 100L), at = QueuePosition.NEXT),
        )
        assertEquals(
            listOf(10L, 20L, 30L, 99L, 100L),
            QueueLogic.enqueue(current, currentIndex = 0, newItems = listOf(99L, 100L), at = QueuePosition.END),
        )
        assertEquals(
            listOf(99L, 100L),
            QueueLogic.enqueue(emptyList(), currentIndex = 0, newItems = listOf(99L, 100L), at = QueuePosition.NEXT),
        )
    }

    @Test
    fun moveAndRemoveAdjustItemsAndIndexSafely() {
        val items = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(2L, 3L, 1L, 4L), QueueLogic.move(items, fromIndex = 0, toIndex = 2))
        assertEquals(items, QueueLogic.move(items, fromIndex = -1, toIndex = 2))

        val removedBefore = QueueLogic.remove(items, removeIndex = 0, currentIndex = 2)
        assertEquals(listOf(2L, 3L, 4L), removedBefore.items)
        assertEquals(1, removedBefore.nextCurrentIndex)

        val removedLast = QueueLogic.remove(items, removeIndex = 3, currentIndex = 3)
        assertEquals(listOf(1L, 2L, 3L), removedLast.items)
        assertEquals(2, removedLast.nextCurrentIndex)

        val removedOnly = QueueLogic.remove(listOf(1L), removeIndex = 0, currentIndex = 0)
        assertEquals(emptyList<Long>(), removedOnly.items)
        assertEquals(0, removedOnly.nextCurrentIndex)
    }

    @Test
    fun clampIndexAndParseArtistsHandleEdgeCases() {
        assertEquals(0, QueueLogic.clampIndex(5, 0))
        assertEquals(0, QueueLogic.clampIndex(-3, 4))
        assertEquals(3, QueueLogic.clampIndex(10, 4))

        assertEquals(listOf("Daddy Yankee", "Snow"), QueueLogic.parseArtists(" Daddy Yankee ,  Snow , snow "))
        assertEquals(emptyList<String>(), QueueLogic.parseArtists("  ,  "))
        assertEquals(emptyList<String>(), QueueLogic.parseArtists(null))

        val shuffled = QueueLogic.shuffleKeepingCurrent(listOf(10L, 20L, 30L, 40L), currentIndex = 2)
        assertEquals(30L, shuffled.first())
        assertEquals(setOf(10L, 20L, 30L, 40L), shuffled.toSet())
    }

    @Test
    fun restoreUnshuffledOrderAppendsSongsAddedWhileShuffled() {
        val originalOrder = listOf(1L, 2L, 3L)
        val shuffledWithAdded = listOf(2L, 99L, 3L, 1L, 100L)
        assertEquals(
            listOf(1L, 2L, 3L, 99L, 100L),
            QueueLogic.restoreUnshuffledOrder(shuffledWithAdded, originalOrder) { it },
        )

        val shuffledWithRemovalAndAdded = listOf(3L, 42L, 1L)
        assertEquals(
            listOf(1L, 3L, 42L),
            QueueLogic.restoreUnshuffledOrder(shuffledWithRemovalAndAdded, originalOrder) { it },
        )
    }

    @Test
    fun restoreUnshuffledOrderPreservesDuplicateSongsByEntryId() {
        data class Entry(val entryId: String, val songId: Long)

        val e1 = Entry("a", 10L)
        val e2 = Entry("b", 20L)
        val e3 = Entry("c", 10L) // duplicate songId with different entryId
        val added = Entry("d", 10L)

        val originalKeys = listOf("a", "b", "c")
        val shuffled = listOf(e3, added, e2, e1)

        assertEquals(
            listOf(e1, e2, e3, added),
            QueueLogic.restoreUnshuffledOrder(shuffled, originalKeys) { it.entryId },
        )
    }
}
