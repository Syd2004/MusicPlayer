package com.veritas.musicplayer.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiagnosticsLogTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun log_keepsRollingMaxEventsAndSanitizesNewlines() {
        var now = 1_700_000_000_000L
        val logFile = File(tempFolder.root, "diagnostics.log")
        val log = DiagnosticsLog(logFile = logFile, maxEvents = 500, clockMs = { now++ })

        repeat(550) { i ->
            log.log(DiagnosticCategory.SCAN, "event-$i\nline2")
        }

        val events = log.readEvents()
        assertEquals(500, events.size)
        assertEquals("event-50 line2", events.first().message)
        assertEquals("event-549 line2", events.last().message)
        assertEquals(DiagnosticCategory.SCAN, events.last().category)
        assertTrue(log.exportText().isNotBlank())

        log.clear()
        assertEquals(emptyList<DiagnosticEvent>(), log.readEvents())
    }
}
