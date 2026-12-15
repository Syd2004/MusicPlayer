package com.veritas.musicplayer.library

import com.veritas.musicplayer.tags.AudioFileTags
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.TagEdit
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.tags.TagReadResult
import com.veritas.musicplayer.tags.TagWriteResult
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagEditServiceTest {

    private fun song(id: Long) = TagEditTarget("/music/$id.mp3", FileFingerprint(1000L + id, 5000L + id))

    private val fields = mapOf(TagField.Artist to "A, B")

    private class Harness(
        val mutex: Mutex = Mutex(),
        var songs: Map<Long, TagEditTarget>,
        var writeResult: (TagEdit) -> TagWriteResult = { TagWriteResult.Success(FileFingerprint(2000, 9000)) },
        var readResult: TagReadResult = TagReadResult.Success(AudioFileTags(artistRaw = "A, B")),
        var reindexThrows: Boolean = false,
    ) {
        val written = ArrayList<TagEdit>()
        val reindexed = ArrayList<Triple<Long, FileFingerprint, AudioFileTags>>()
        val logs = ArrayList<String>()
        var mutexHeldDuringWrite: Boolean? = null

        fun service() = TagEditService(
            fileMutex = mutex,
            loadSong = { songs[it] },
            write = { edit ->
                mutexHeldDuringWrite = mutex.isLocked
                written += edit
                writeResult(edit)
            },
            readTags = { readResult },
            reindex = { id, fp, tags ->
                if (reindexThrows) error("db down")
                reindexed += Triple(id, fp, tags)
            },
            log = { logs += it },
        )
    }

    @Test
    fun success_writesWithStoredFingerprint_thenReindexesFromReRead() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)))
        val outcomes = h.service().edit(listOf(1L), fields)

        assertEquals(FileFingerprint(1001, 5001), h.written.single().expected)
        assertTrue(outcomes.single().result is TagWriteResult.Success)
        assertEquals(Triple(1L, FileFingerprint(2000, 9000), AudioFileTags(artistRaw = "A, B")), h.reindexed.single())
        assertEquals(true, h.mutexHeldDuringWrite)
        assertFalse(h.mutex.isLocked)
    }

    @Test
    fun failure_doesNotReindex() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)), writeResult = { TagWriteResult.StaleFile(FileFingerprint(1, 1)) })
        val outcomes = h.service().edit(listOf(1L), fields)
        assertTrue(outcomes.single().result is TagWriteResult.StaleFile)
        assertTrue(h.reindexed.isEmpty())
    }

    @Test
    fun unknownSong_isFileMissing_andNothingIsWritten() = runTest {
        val h = Harness(songs = emptyMap())
        val outcomes = h.service().edit(listOf(7L), fields)
        assertEquals(TagWriteResult.FileMissing, outcomes.single().result)
        assertTrue(h.written.isEmpty())
    }

    @Test
    fun perFileFailure_continuesTheBatch() = runTest {
        val h = Harness(
            songs = mapOf(1L to song(1), 2L to song(2), 3L to song(3)),
            writeResult = { e ->
                when (e.path.endsWith("2.mp3")) {
                    true -> TagWriteResult.VerifyFailed(reason = "verification failed")
                    false -> TagWriteResult.Success(FileFingerprint(1, 1))
                }
            },
        )
        val outcomes = h.service().edit(listOf(1L, 2L, 3L), fields)
        assertEquals(listOf(true, false, true), outcomes.map { it.result is TagWriteResult.Success })
        assertEquals(listOf(1L, 3L), h.reindexed.map { it.first })
    }

    @Test
    fun systemicFailure_stopsTheBatch_andMarksTheRestNotAttempted() = runTest {
        val h = Harness(
            songs = mapOf(1L to song(1), 2L to song(2), 3L to song(3)),
            writeResult = { e -> if (e.path.endsWith("2.mp3")) TagWriteResult.NotEnoughSpace else TagWriteResult.Success(FileFingerprint(1, 1)) },
        )
        val outcomes = h.service().edit(listOf(1L, 2L, 3L), fields)
        assertEquals(TagWriteResult.NotEnoughSpace, outcomes[1].result)
        assertNull(outcomes[2].result)
        assertEquals(3, outcomes.size)
        assertEquals(2, h.written.size)
    }

    @Test
    fun reReadFailureAfterWrite_keepsSuccess_skipsReindex_andLogs() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)), readResult = TagReadResult.Error("boom"))
        val outcomes = h.service().edit(listOf(1L), fields)
        assertTrue(outcomes.single().result is TagWriteResult.Success)
        assertTrue(h.reindexed.isEmpty())
        assertTrue(h.logs.any { "next scan will catch up" in it })
    }

    @Test
    fun databaseFailureAfterWrite_keepsSuccess_andLogs() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)), reindexThrows = true)
        val outcomes = h.service().edit(listOf(1L), fields)
        assertTrue(outcomes.single().result is TagWriteResult.Success)
        assertTrue(h.logs.any { "database update failed" in it })
    }

    @Test
    fun logsNeverContainTagValues() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)))
        h.service().edit(listOf(1L), mapOf(TagField.Title to "Very Secret Title"))
        assertTrue(h.logs.isNotEmpty())
        assertTrue(h.logs.none { "Very Secret Title" in it })
    }

    @Test
    fun emptyEdit_andEmptySelection_doNothing() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)))
        assertTrue(h.service().edit(listOf(1L), emptyMap(), CoverChange.Keep).isEmpty())
        assertTrue(h.service().edit(emptyList(), fields).isEmpty())
        assertTrue(h.written.isEmpty())
    }

    @Test
    fun duplicateIds_areEditedOnce() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)))
        h.service().edit(listOf(1L, 1L), fields)
        assertEquals(1, h.written.size)
    }

    @Test
    fun editWaitsWhileAScanHoldsTheMutex() = runTest {
        val h = Harness(songs = mapOf(1L to song(1)))
        h.mutex.lock() // a scan is running
        val job = async { h.service().edit(listOf(1L), fields) }
        runCurrent()
        assertFalse(job.isCompleted)
        assertTrue(h.written.isEmpty())

        h.mutex.unlock() // scan finished
        val outcomes = job.await()
        assertTrue(outcomes.single().result is TagWriteResult.Success)
    }
}
