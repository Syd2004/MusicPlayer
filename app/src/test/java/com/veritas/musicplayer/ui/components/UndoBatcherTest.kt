package com.veritas.musicplayer.ui.components

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class UndoBatcherTest {

    @Test
    fun batchesSameKeyAndDrainsInLifoOrder() = runTest {
        val batcher = UndoBatcher()
        val restored = mutableListOf<String>()

        assertEquals(1, batcher.record("queue_remove") { restored.add("A") })
        assertEquals(2, batcher.record("queue_remove") { restored.add("B") })
        assertEquals(3, batcher.record("queue_remove") { restored.add("C") })

        val actions = batcher.drainUndoActions()
        assertEquals(0, batcher.count)
        actions.forEach { it() }

        assertEquals(listOf("C", "B", "A"), restored)
    }

    @Test
    fun newKeyReplacesPreviousBatch() = runTest {
        val batcher = UndoBatcher()
        val restored = mutableListOf<String>()

        batcher.record("queue_remove") { restored.add("old1") }
        batcher.record("queue_remove") { restored.add("old2") }
        assertEquals(1, batcher.record("playlist_remove_1") { restored.add("new1") })

        batcher.drainUndoActions().forEach { it() }
        assertEquals(listOf("new1"), restored)
    }

    @Test
    fun nullKeyAlwaysStartsFreshBatch() = runTest {
        val batcher = UndoBatcher()
        val restored = mutableListOf<String>()

        batcher.record(null) { restored.add("first") }
        assertEquals(1, batcher.record(null) { restored.add("second") })

        batcher.drainUndoActions().forEach { it() }
        assertEquals(listOf("second"), restored)
    }
}
