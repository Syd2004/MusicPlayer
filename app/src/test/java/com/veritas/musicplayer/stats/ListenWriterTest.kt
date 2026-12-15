package com.veritas.musicplayer.stats

import junit.framework.TestCase.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.Test

class ListenWriterTest {
    private class FakeStore : ListenStore {
        val inserts = mutableListOf<PassSnapshot>()
        val updates = mutableListOf<Pair<Long, PassSnapshot>>()
        var failNext = 0
        override suspend fun insert(snapshot: PassSnapshot, updatedAtMs: Long): Long {
            if (failNext > 0) { failNext--; error("boom") }
            inserts += snapshot; return inserts.size.toLong()
        }
        override suspend fun update(rowId: Long, snapshot: PassSnapshot, updatedAtMs: Long) {
            if (failNext > 0) { failNext--; error("boom") }
            updates += rowId to snapshot
        }
    }

    private fun snap(ms: Long) = PassSnapshot(1, 1000, 0, 0, ms, false)

    @Test
    fun insertThenUpdateSameRow() = runTest {
        val store = FakeStore(); val w = ListenWriter(store, this, {})
        w.submit(1, snap(1000), 0, false); w.submit(1, snap(31_000), 0, true)
        w.close(); w.join()
        assertEquals(1, store.inserts.size)
        assertEquals(listOf(1L to snap(31_000)), store.updates)
    }

    @Test fun failedFinalIsRetried() = runTest {
        val store = FakeStore().apply { failNext = 1 }; val w = ListenWriter(store, this, {})
        w.submit(1, snap(5000), 0, true)
        w.close(); w.join()
        assertEquals(1, store.inserts.size)               // second attempt succeeded
    }

    @Test fun failedCheckpointIsSupersededByNext() = runTest {
        val store = FakeStore().apply { failNext = 1 }; val w = ListenWriter(store, this, {})
        w.submit(1, snap(1000), 0, false)                 // insert fails, dropped
        w.submit(1, snap(31_000), 0, false)               // inserts with the newer value
        w.close(); w.join()
        assertEquals(listOf(snap(31_000)), store.inserts)
    }
}