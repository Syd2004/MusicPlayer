package com.veritas.musicplayer.tags

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class SafeTagWriterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val baseTags = RawTags(
        properties = mapOf(
            "TITLE" to listOf("Old"),
            "SONG_ID" to listOf("u1"),
            "REPLAYGAIN_TRACK_GAIN" to listOf("-7.5 dB"),
        ),
        pictureSha256 = listOf("pic1"),
    )

    /** Pretends to be TagLib: "writes" by applying the pure editor and appending one byte to the file. */
    private inner class FakeTags : TagService {
        val written = HashMap<String, RawTags>()
        var failWith: Exception? = null
        var tamper: (RawTags) -> RawTags = { it }

        override suspend fun read(path: String) = TagReadResult.Error("unused")
        override suspend fun readCover(path: String): ByteArray? = null
        override suspend fun readRaw(path: String): RawTags? = written[path] ?: baseTags
        override suspend fun writeInPlace(path: String, fields: Map<TagField, String?>, cover: CoverChange) {
            failWith?.let { throw it }
            File(path).appendBytes(byteArrayOf(1))
            val props = TagPropertyEditor.apply(baseTags.properties, fields)
            val pics = when (cover) {
                CoverChange.Keep -> baseTags.pictureSha256
                CoverChange.Remove -> emptyList()
                is CoverChange.Replace -> listOf(sha256Hex(cover.bytes))
            }
            written[path] = tamper(RawTags(props, pics))
        }
    }

    private class FakePlayability(var original: Long? = 180_000, var afterWrite: Long? = 180_008) : PlayabilityChecker {
        override fun durationMs(path: String): Long? =
            if (File(path).name.contains(SafeTagWriter.TEMP_MARKER)) afterWrite else original
    }

    private fun song(name: String = "a.mp3"): File =
        tmp.newFile(name).also { it.writeBytes(ByteArray(1000) { i -> (i % 251).toByte() }) }

    private fun editFor(file: File, fields: Map<TagField, String?> = mapOf(TagField.Artist to "A, B"), cover: CoverChange = CoverChange.Keep) =
        TagEdit(file.path, FileFingerprint(file.length(), file.lastModified()), fields, cover)

    private fun writer(tags: FakeTags, play: FakePlayability = FakePlayability(), space: Long = Long.MAX_VALUE) =
        SafeTagWriter(tags, play) { space }

    private fun tempFilesIn(dir: File) = dir.listFiles().orEmpty().filter { SafeTagWriter.TEMP_MARKER in it.name }

    @Test
    fun success_replacesOriginal_returnsNewFingerprint_leavesNoTemp() = runTest {
        val file = song()
        val result = writer(FakeTags()).write(editFor(file))
        assertTrue(result is TagWriteResult.Success)
        assertEquals(1001L, file.length()) // the fake's marker byte proves the rename happened
        assertEquals(FileFingerprint(file.length(), file.lastModified()), (result as TagWriteResult.Success).fingerprint)
        assertTrue(tempFilesIn(tmp.root).isEmpty())
    }

    @Test
    fun staleFingerprint_writesNothing() = runTest {
        val file = song()
        val edit = editFor(file).copy(expected = FileFingerprint(1, 1))
        val before = file.readBytes()
        val result = writer(FakeTags()).write(edit)
        assertTrue(result is TagWriteResult.StaleFile)
        assertArrayEquals(before, file.readBytes())
        assertTrue(tempFilesIn(tmp.root).isEmpty())
    }

    @Test
    fun verifyFailure_keepsOriginalByteIdentical_andDeletesTemp() = runTest {
        val file = song()
        val before = file.readBytes()
        val tags = FakeTags().apply { tamper = { it.copy(properties = it.properties - "SONG_ID") } }
        val result = writer(tags).write(editFor(file))
        assertTrue(result is TagWriteResult.VerifyFailed)
        assertArrayEquals(before, file.readBytes())
        assertTrue(tempFilesIn(tmp.root).isEmpty())
    }

    @Test
    fun coverMismatch_failsVerification() = runTest {
        val file = song()
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9, 9)
        val tags = FakeTags().apply { tamper = { it.copy(pictureSha256 = listOf("wrong")) } }
        val result = writer(tags).write(editFor(file, fields = emptyMap(), cover = CoverChange.Replace(jpeg)))
        assertTrue(result is TagWriteResult.VerifyFailed)
    }

    @Test
    fun durationShiftBeyondTolerance_failsVerification() = runTest {
        val file = song()
        val result = writer(FakeTags(), FakePlayability(original = 180_000, afterWrite = 181_500)).write(editFor(file))
        assertTrue(result is TagWriteResult.VerifyFailed)
    }

    @Test
    fun tempThatPlatformCannotParse_failsVerification() = runTest {
        val file = song()
        val result = writer(FakeTags(), FakePlayability(afterWrite = null)).write(editFor(file))
        assertTrue(result is TagWriteResult.VerifyFailed)
    }

    @Test
    fun originalPlatformCannotParse_isRefusedUntouched() = runTest {
        val file = song()
        val before = file.readBytes()
        val result = writer(FakeTags(), FakePlayability(original = null)).write(editFor(file))
        assertTrue(result is TagWriteResult.VerifyFailed)
        assertArrayEquals(before, file.readBytes())
    }

    @Test
    fun ioFailureMidWrite_mapsErrors_andLeavesOriginalAndNoTemp() = runTest {
        val file = song()
        val before = file.readBytes()

        val noSpace = FakeTags().apply { failWith = IOException("write failed: ENOSPC (No space left on device)") }
        assertEquals(TagWriteResult.NotEnoughSpace, writer(noSpace).write(editFor(file)))

        val denied = FakeTags().apply { failWith = IOException("open failed: EACCES (Permission denied)") }
        assertEquals(TagWriteResult.PermissionDenied, writer(denied).write(editFor(file)))

        val other = FakeTags().apply { failWith = IOException("boom") }
        assertTrue(writer(other).write(editFor(file)) is TagWriteResult.IoError)

        assertArrayEquals(before, file.readBytes())
        assertTrue(tempFilesIn(tmp.root).isEmpty())
    }

    @Test
    fun notEnoughFreeSpace_isCheckedBeforeAnyCopy() = runTest {
        val file = song()
        val result = writer(FakeTags(), space = 10).write(editFor(file))
        assertEquals(TagWriteResult.NotEnoughSpace, result)
        assertTrue(tempFilesIn(tmp.root).isEmpty())
    }

    @Test
    fun unsupportedExtension_andMissingFile() = runTest {
        val flac = song("a.flac")
        assertEquals(TagWriteResult.UnsupportedFormat, writer(FakeTags()).write(editFor(flac)))
        val gone = File(tmp.root, "gone.mp3")
        val edit = TagEdit(gone.path, FileFingerprint(1, 1), mapOf(TagField.Title to "x"))
        assertEquals(TagWriteResult.FileMissing, writer(FakeTags()).write(edit))
    }

    @Test
    fun invalidCover_isRejectedBeforeAnyWork() = runTest {
        val file = song()
        val notAnImage = CoverChange.Replace(byteArrayOf(1, 2, 3))
        assertEquals(TagWriteResult.InvalidCover, writer(FakeTags()).write(editFor(file, cover = notAnImage)))
    }

    @Test
    fun cleanupStaleTemps_removesOnlyOldMatchingFiles() {
        val old = tmp.newFile(".a${SafeTagWriter.TEMP_MARKER}1.mp3").also { it.setLastModified(1_000) }
        val fresh = tmp.newFile(".b${SafeTagWriter.TEMP_MARKER}2.mp3")
        val normalHidden = tmp.newFile(".nomedia")
        val removed = SafeTagWriter.cleanupStaleTemps(tmp.root, olderThanMs = 60_000, now = fresh.lastModified() + 1)
        assertEquals(1, removed)
        assertTrue(!old.exists() && fresh.exists() && normalHidden.exists())
    }
}
