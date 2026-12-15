package com.veritas.musicplayer.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScanCrashGuardTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun staleMarkerQuarantinesFileUntilModified() {
        val guard = ScanCrashGuard(tempFolder.newFolder("state"))
        val path = "/storage/emulated/0/Music/corrupt.mp3"

        // Simulate crash mid-read
        guard.markReading(path, fileSize = 1024L, fileModified = 1000L)

        val recovered = guard.recoverStaleMarker()
        assertNotNull(recovered)
        assertEquals(path, recovered!!.path)

        // Same size and modified -> still quarantined
        assertNotNull(guard.isQuarantined(path, fileSize = 1024L, fileModified = 1000L))

        // File changed -> quarantine cleared so scan retries
        assertNull(guard.isQuarantined(path, fileSize = 2048L, fileModified = 2000L))
        assertNull(guard.isQuarantined(path, fileSize = 2048L, fileModified = 2000L))
    }
}
