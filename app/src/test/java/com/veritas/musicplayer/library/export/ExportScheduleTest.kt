package com.veritas.musicplayer.library.export

import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertFalse
import junit.framework.TestCase.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExportScheduleTest {
    private val day = 86_400_000L

    @Test
    fun dueRules() {
        val now = 100 * day
        assertFalse(ExportSchedule.isDue(false, "/f", 0, now))            // disabled
        assertFalse(ExportSchedule.isDue(true, null, 0, now))             // no folder
        assertTrue(ExportSchedule.isDue(true, "/f", null, now))           // never exported
        assertFalse(ExportSchedule.isDue(true, "/f", now - 6 * day, now))
        assertTrue(ExportSchedule.isDue(true, "/f", now - 7 * day, now))  // boundary
        assertTrue(ExportSchedule.isDue(true, "/f", now + day, now))      // clock went backwards
    }

    @Test fun fileNameIsUtcAndMatchesPattern() {
        val n = ExportSchedule.fileName(0)
        assertEquals("music-player-export-19700101-000000.json", n)
        assertTrue(ExportSchedule.isExportFile(n))
    }

    @Test fun retentionKeepsNewestFiveAndIgnoresForeignFiles() {
        val exports = (1..8).map { "music-player-export-2026120$it-000000.json" }
        val all = exports + listOf("notes.txt", "music-player-export-final.json", ".music-player-export-20261201-000000.json.tmp")
        val del = ExportSchedule.filesToDelete(all, protect = exports.last())
        assertEquals(exports.take(3).toSet(), del.toSet())   // newest 5 kept: 4..8
    }

    @Test fun justWrittenFileIsNeverDeletedEvenIfOldestByName() {
        val newest = "music-player-export-20260101-000000.json"          // clock went backwards
        val others = (1..6).map { "music-player-export-2026120$it-000000.json" }
        val del = ExportSchedule.filesToDelete(others + newest, protect = newest)
        assertFalse(del.contains(newest))
        assertEquals(2, del.size)
    }
}

class ExportRetentionTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test fun deletesOldExportsAndStaleTempsOnly() {
        val dir = tmp.newFolder()
        val keepNames = (3..8).map { "music-player-export-2026120$it-000000.json" }
        keepNames.forEach { File(dir, it).writeText("x") }
        File(dir, "photo.jpg").writeText("x")
        val stale = File(dir, ".music-player-export-20261201-000000.json.tmp").apply { writeText("x"); setLastModified(0) }
        val fresh = File(dir, ".music-player-export-20261209-000000.json.tmp").apply { writeText("x") }

        ExportRetention.prune(dir, keepNames.last(), now = System.currentTimeMillis())

        assertTrue(File(dir, "photo.jpg").exists())
        assertFalse(stale.exists()); assertTrue(fresh.exists())
        assertEquals(5, dir.list()!!.count { ExportSchedule.isExportFile(it) })
    }
}