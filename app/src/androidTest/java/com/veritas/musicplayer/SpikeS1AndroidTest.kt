package com.veritas.musicplayer

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kyant.taglib.TagLib
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.SafeTagWriter
import com.veritas.musicplayer.tags.TagEdit
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.tags.TagLibTagService
import com.veritas.musicplayer.tags.TagWriteResult
import kotlinx.coroutines.runBlocking
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

@RunWith(AndroidJUnit4::class)
class SpikeS1AndroidTest {

    companion object {
        private const val TAG = "SpikeS1Android"
    }

    @Test
    fun spikeS1_tagLibAndRenameOnAndroid14SharedStorage() {
        assertTrue(
            "Expected MANAGE_EXTERNAL_STORAGE to be granted for Spike S1",
            Environment.isExternalStorageManager()
        )

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "SpikeS1"
        )
        val mp3Files = sharedDir.listFiles { f -> f.isFile && f.extension.equals("mp3", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?: emptyList()
        assertTrue("Expected MP3 files pushed to ${sharedDir.absolutePath}", mp3Files.isNotEmpty())

        val workDir = File(sharedDir, "work").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            var allHashesMatch = true
            var allMetadataOk = true
            var allRenamesOk = true

            for (original in mp3Files) {
                val copy = File(workDir, original.name)
                original.copyTo(copy, overwrite = true)

                val beforeHash = sha256AudioOnly(copy)
                val beforeDurationUs = readDurationUs(copy)

                val beforeMeta = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    TagLib.getMetadata(pfd.dup().detachFd(), readPictures = true)
                }
                assertNotNull("TagLib.getMetadata returned null for ${copy.name}", beforeMeta)
                beforeMeta!!

                val beforePics = beforeMeta.pictures.size
                val beforeKeys = beforeMeta.propertyMap.keys.toList()

                // Write to temp copy in same shared storage dir
                val tempFile = File(workDir, "${original.name}.tmp")
                copy.copyTo(tempFile, overwrite = true)

                val testSongId = beforeMeta.propertyMap["SONG_ID"]?.firstOrNull()
                    ?: UUID.randomUUID().toString()
                val testRg = beforeMeta.propertyMap["REPLAYGAIN_TRACK_GAIN"]?.firstOrNull()
                    ?: "-5.25 dB"

                val newMap = HashMap(beforeMeta.propertyMap).apply {
                    this["SONG_ID"] = arrayOf(testSongId)
                    this["REPLAYGAIN_TRACK_GAIN"] = arrayOf(testRg)
                    this["COMMENT"] = arrayOf("SpikeS1TagLib")
                }

                val saved = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                    TagLib.savePropertyMap(pfd.dup().detachFd(), newMap)
                }
                assertTrue("TagLib.savePropertyMap returned false for ${tempFile.name}", saved)

                // Verify playability & duration with MediaExtractor (C6)
                val tempDurationUs = readDurationUs(tempFile)
                val durationDeltaMs = kotlin.math.abs(tempDurationUs - beforeDurationUs) / 1000
                assertTrue(
                    "Large duration mismatch after TagLib write for ${original.name}: before=$beforeDurationUs, after=$tempDurationUs",
                    durationDeltaMs < 1000
                )

                // Test File.renameTo over existing file on Android 14 shared storage
                val renamed = tempFile.renameTo(copy)
                if (!renamed) allRenamesOk = false

                // Also test Files.move(REPLACE_EXISTING) on a second copy
                val copy2 = File(workDir, "move_${original.name}")
                original.copyTo(copy2, overwrite = true)
                val temp2 = File(workDir, "move_${original.name}.tmp")
                copy2.copyTo(temp2, overwrite = true)
                Files.move(temp2.toPath(), copy2.toPath(), StandardCopyOption.REPLACE_EXISTING)

                val afterHash = sha256AudioOnly(copy)
                if (afterHash != beforeHash) allHashesMatch = false

                val afterMeta = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    TagLib.getMetadata(pfd.dup().detachFd(), readPictures = true)
                }!!

                val songIdOk = afterMeta.propertyMap["SONG_ID"]?.firstOrNull() == testSongId
                val rgOk = afterMeta.propertyMap["REPLAYGAIN_TRACK_GAIN"]?.firstOrNull() == testRg
                val commentOk = afterMeta.propertyMap["COMMENT"]?.firstOrNull() == "SpikeS1TagLib"
                val picsOk = afterMeta.pictures.size == beforePics
                if (!songIdOk || !rgOk || !commentOk || !picsOk) allMetadataOk = false

                Log.i(
                    TAG,
                    "TagLib ${original.name}: keys=$beforeKeys pics=$beforePics->${afterMeta.pictures.size} " +
                        "durDeltaMs=$durationDeltaMs rename=$renamed songIdOk=$songIdOk rgOk=$rgOk commentOk=$commentOk hashMatch=${afterHash == beforeHash}"
                )
            }

            // Also test JAudioTagger on Android 14 ART with one MP3 copy
            Logger.getLogger("org.jaudiotagger").level = Level.OFF
            val jtCopy = File(workDir, "jt_${mp3Files.first().name}")
            mp3Files.first().copyTo(jtCopy, overwrite = true)
            val jtBeforeHash = sha256AudioOnly(jtCopy)
            val jtFile = AudioFileIO.read(jtCopy) as MP3File
            jtFile.iD3v2TagAsv24.setField(FieldKey.COMMENT, "SpikeS1JAudioTaggerAndroid")
            jtFile.commit()
            val jtAfterHash = sha256AudioOnly(jtCopy)
            Log.i(TAG, "JAudioTagger on Android 14 ART succeeded! hashMatch=${jtBeforeHash == jtAfterHash}")

            assertTrue("Rename failed on Android 14 shared storage", allRenamesOk)
            assertTrue("Audio hash changed after TagLib write!", allHashesMatch)
            assertTrue("Metadata or artwork did not survive TagLib write!", allMetadataOk)
            assertEquals("Audio hash changed after JAudioTagger write on Android!", jtBeforeHash, jtAfterHash)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun spikeS1_tagLibM4aOnAndroid14() {
        assertTrue(
            "Expected MANAGE_EXTERNAL_STORAGE to be granted for Spike S1",
            Environment.isExternalStorageManager()
        )

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "SpikeS1_M4A"
        )
        val m4a = sharedDir.listFiles { f -> f.isFile && f.extension.equals("m4a", ignoreCase = true) }
            ?.firstOrNull()
            ?: error("Expected .m4a file in ${sharedDir.absolutePath}")

        val workDir = File(sharedDir, "work").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val copy = File(workDir, m4a.name)
            m4a.copyTo(copy, overwrite = true)

            val beforeMdatHash = sha256Mp4MdatOnly(copy)
            val beforeDurationUs = readDurationUs(copy)

            val beforeMeta = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                TagLib.getMetadata(pfd.dup().detachFd(), readPictures = true)
            }!!
            val beforePics = beforeMeta.pictures.size
            val beforeKeys = beforeMeta.propertyMap.keys.toList()

            val tempFile = File(workDir, "${m4a.name}.tmp")
            copy.copyTo(tempFile, overwrite = true)

            val testSongId = beforeMeta.propertyMap["SONG_ID"]?.firstOrNull()
                ?: UUID.randomUUID().toString()
            val testRg = beforeMeta.propertyMap["REPLAYGAIN_TRACK_GAIN"]?.firstOrNull()
                ?: "-4.80 dB"

            val newMap = HashMap(beforeMeta.propertyMap).apply {
                this["SONG_ID"] = arrayOf(testSongId)
                this["REPLAYGAIN_TRACK_GAIN"] = arrayOf(testRg)
                this["COMMENT"] = arrayOf("SpikeS1M4A")
                this["ARTIST"] = arrayOf("Artist One", "Artist Two")
            }

            val saved = ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                TagLib.savePropertyMap(pfd.dup().detachFd(), newMap)
            }
            assertTrue("TagLib.savePropertyMap returned false for M4A", saved)

            val tempDurationUs = readDurationUs(tempFile)
            val durationDeltaMs = kotlin.math.abs(tempDurationUs - beforeDurationUs) / 1000
            assertTrue(
                "Large duration mismatch after M4A write: before=$beforeDurationUs, after=$tempDurationUs",
                durationDeltaMs < 1000
            )

            val renamed = tempFile.renameTo(copy)
            assertTrue("Rename failed for M4A on Android 14 shared storage", renamed)

            val afterMdatHash = sha256Mp4MdatOnly(copy)
            val afterMeta = ParcelFileDescriptor.open(copy, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                TagLib.getMetadata(pfd.dup().detachFd(), readPictures = true)
            }!!

            val songIdOk = afterMeta.propertyMap["SONG_ID"]?.firstOrNull() == testSongId
            val rgOk = afterMeta.propertyMap["REPLAYGAIN_TRACK_GAIN"]?.firstOrNull() == testRg
            val commentOk = afterMeta.propertyMap["COMMENT"]?.firstOrNull() == "SpikeS1M4A"
            val artistsRead = afterMeta.propertyMap["ARTIST"]?.toList() ?: emptyList()
            val picsOk = afterMeta.pictures.size == beforePics
            val hashMatch = (beforeMdatHash == afterMdatHash)

            Log.i(
                TAG,
                "TagLib M4A ${m4a.name}: beforeKeys=$beforeKeys pics=$beforePics->${afterMeta.pictures.size} " +
                    "durDeltaMs=$durationDeltaMs artistsRead=$artistsRead songIdOk=$songIdOk rgOk=$rgOk commentOk=$commentOk mdatHashMatch=$hashMatch"
            )

            assertTrue("M4A mdat audio hash changed after TagLib write!", hashMatch)
            assertTrue("M4A custom fields or artwork did not survive!", songIdOk && rgOk && commentOk && picsOk)
        } finally {
            workDir.deleteRecursively()
        }
    }

    @Test
    fun spikeS1_safeTagWriterRealTagLib_allMp3AndM4aEdits() = runBlocking {
        assertTrue("Expected MANAGE_EXTERNAL_STORAGE to be granted for Spike S1", Environment.isExternalStorageManager())
        val music = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC)
        val mp3Dir = File(music, "SpikeS1")
        val mp3Files = mp3Dir.listFiles { f -> f.isFile && f.extension.equals("mp3", true) }
            ?.sortedBy { it.name }.orEmpty()
        assertEquals("Expected all 15 MP3 Spike fixtures in ${mp3Dir.absolutePath}", 15, mp3Files.size)
        val m4aDir = File(music, "SpikeS1_M4A")
        val m4aFiles = m4aDir.listFiles { f -> f.isFile && f.extension.equals("m4a", true) }.orEmpty()
        assertEquals("Expected the single M4A Spike fixture in ${m4aDir.absolutePath}", 1, m4aFiles.size)

        val writer = SafeTagWriter(TagLibTagService())
        val workDir = File(mp3Dir, "safe_writer_work").apply { deleteRecursively(); mkdirs() }
        // A valid 1x1 PNG makes cover-preservation assertions meaningful even for bare fixtures.
        val coverPng = android.util.Base64.decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/pWQAAAAASUVORK5CYII=",
            android.util.Base64.DEFAULT,
        )
        val edits = listOf(
            mapOf(TagField.Artist to "A, B"),
            mapOf(TagField.Genre to "Pop"),
            mapOf(TagField.Genre to "Hip-Hop"),
            mapOf(TagField.Genre to "Rock, Pop"),
            mapOf(TagField.Year to "2024"),
            mapOf(TagField.TrackNo to "3/12"),
            mapOf(TagField.DiscNo to "2"),
            mapOf(TagField.Album to null),
        )
        try {
            for (original in mp3Files + m4aFiles) {
                val seed = File(workDir, "seed_${original.name}")
                original.copyTo(seed, overwrite = true)
                val originalAudioHash = if (original.extension.equals("m4a", true)) sha256Mp4MdatOnly(seed) else sha256AudioOnly(seed)
                val seedMeta = readTagLibMetadata(seed)
                val seedProperties = HashMap(seedMeta.propertyMap).apply {
                    this["SONG_ID"] = arrayOf("spike-s1-${original.name.hashCode()}")
                    this["REPLAYGAIN_TRACK_GAIN"] = arrayOf("-5.25 dB")
                    this["REPLAYGAIN_TRACK_PEAK"] = arrayOf("0.987654")
                }
                val saved = ParcelFileDescriptor.open(seed, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                    TagLib.savePropertyMap(pfd.dup().detachFd(), seedProperties)
                }
                assertTrue("Could not seed custom properties for ${original.name}", saved)
                if (TagLib.getPictures(ParcelFileDescriptor.open(seed, ParcelFileDescriptor.MODE_READ_ONLY).use { it.dup().detachFd() }).isEmpty()) {
                    val seededCover = ParcelFileDescriptor.open(seed, ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
                        TagLib.savePictures(pfd.dup().detachFd(), arrayOf(com.kyant.taglib.Picture(coverPng, "", "Front Cover", "image/png")))
                    }
                    assertTrue("Could not seed cover for ${original.name}", seededCover)
                }
                val seededRaw = requireNotNull(TagLibTagService().readRaw(seed.path))
                assertTrue("SONG_ID seed missing for ${original.name}", seededRaw.properties.entries.any { it.key.equals("SONG_ID", true) && it.value == listOf("spike-s1-${original.name.hashCode()}") })
                assertTrue("ReplayGain seed missing for ${original.name}", seededRaw.properties.entries.any { it.key.equals("REPLAYGAIN_TRACK_GAIN", true) && it.value == listOf("-5.25 dB") })
                val audioHash = if (original.extension.equals("m4a", true)) sha256Mp4MdatOnly(seed) else sha256AudioOnly(seed)
                assertEquals("Audio hash changed while seeding custom tags in ${original.name}", originalAudioHash, audioHash)
                val seededCoverHashes = seededRaw.pictureSha256
                val cases = edits.map { fields -> fields to CoverChange.Keep } +
                    listOf(emptyMap<TagField, String?>() to CoverChange.Remove, emptyMap<TagField, String?>() to CoverChange.Replace(coverPng))
                for ((index, case) in cases.withIndex()) {
                    val (fields, cover) = case
                    val copy = File(workDir, "case_${index}_${original.name}")
                    seed.copyTo(copy, overwrite = true)
                    val before = requireNotNull(TagLibTagService().readRaw(copy.path))
                    val expected = FileFingerprint(copy.length(), copy.lastModified())
                    val result = writer.write(TagEdit(copy.path, expected, fields, cover))
                    assertTrue("SafeTagWriter failed for ${original.name} case $index: $result", result is TagWriteResult.Success)
                    val after = requireNotNull(TagLibTagService().readRaw(copy.path))
                    val changedKeys = fields.keys.flatMapTo(mutableSetOf()) { field ->
                        when (field) {
                            TagField.Title -> listOf("TITLE")
                            TagField.Artist -> listOf("ARTIST")
                            TagField.Album -> listOf("ALBUM")
                            TagField.AlbumArtist -> listOf("ALBUMARTIST", "ALBUM ARTIST")
                            TagField.Genre -> listOf("GENRE")
                            TagField.Year -> listOf("DATE", "YEAR")
                            TagField.TrackNo -> listOf("TRACKNUMBER", "TRACK")
                            TagField.DiscNo -> listOf("DISCNUMBER", "DISC")
                        }
                    }
                    val beforeUntouched = before.properties.filterKeys { it.uppercase() !in changedKeys }.mapValues { it.value }
                    val afterUntouched = after.properties.filterKeys { it.uppercase() !in changedKeys }.mapValues { it.value }
                    assertEquals("Non-edited tags changed in ${original.name} case $index", beforeUntouched, afterUntouched)
                    assertEquals("SONG_ID changed in ${original.name} case $index",
                        before.properties.entries.first { it.key.equals("SONG_ID", true) }.value,
                        after.properties.entries.first { it.key.equals("SONG_ID", true) }.value)
                    assertEquals("ReplayGain changed in ${original.name} case $index",
                        before.properties.entries.first { it.key.equals("REPLAYGAIN_TRACK_GAIN", true) }.value,
                        after.properties.entries.first { it.key.equals("REPLAYGAIN_TRACK_GAIN", true) }.value)
                    when (cover) {
                        CoverChange.Keep -> assertEquals("Cover changed in ${original.name}", seededCoverHashes, after.pictureSha256)
                        CoverChange.Remove -> assertTrue("Cover was not removed in ${original.name}", after.pictureSha256.isEmpty())
                        is CoverChange.Replace -> assertEquals("Cover was not replaced in ${original.name}", listOf(sha256(cover.bytes)), after.pictureSha256)
                    }
                    val actualHash = if (original.extension.equals("m4a", true)) sha256Mp4MdatOnly(copy) else sha256AudioOnly(copy)
                    assertEquals("Audio hash changed in ${original.name} case $index", audioHash, actualHash)
                }
                seed.delete()
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun readTagLibMetadata(file: File) =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
            requireNotNull(TagLib.getMetadata(pfd.dup().detachFd(), readPictures = true))
        }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun readDurationUs(file: File): Long {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    return format.getLong(MediaFormat.KEY_DURATION)
                }
            }
            error("No audio track found in ${file.name}")
        } finally {
            extractor.release()
        }
    }

    private fun sha256AudioOnly(file: File): String {
        val bytes = file.readBytes()
        var start = 0
        if (bytes.size >= 10 &&
            bytes[0] == 'I'.code.toByte() &&
            bytes[1] == 'D'.code.toByte() &&
            bytes[2] == '3'.code.toByte()
        ) {
            val flags = bytes[5].toInt() and 0xFF
            val hasFooter = (flags and 0x10) != 0
            val size = ((bytes[6].toInt() and 0x7F) shl 21) or
                ((bytes[7].toInt() and 0x7F) shl 14) or
                ((bytes[8].toInt() and 0x7F) shl 7) or
                (bytes[9].toInt() and 0x7F)
            start = 10 + size + (if (hasFooter) 10 else 0)
        }
        var end = bytes.size
        if (end - start >= 128 &&
            bytes[end - 128] == 'T'.code.toByte() &&
            bytes[end - 127] == 'A'.code.toByte() &&
            bytes[end - 126] == 'G'.code.toByte()
        ) {
            end -= 128
        }
        val md = MessageDigest.getInstance("SHA-256")
        md.update(bytes, start.coerceAtMost(end), (end - start).coerceAtLeast(0))
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Mp4MdatOnly(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        var mdatCount = 0
        file.inputStream().buffered().use { input ->
            val lenBytes = ByteArray(4)
            val typeBytes = ByteArray(4)
            val extLenBytes = ByteArray(8)
            while (input.read(lenBytes) == 4) {
                if (input.read(typeBytes) != 4) break
                val size32 = ((lenBytes[0].toInt() and 0xFF) shl 24) or
                    ((lenBytes[1].toInt() and 0xFF) shl 16) or
                    ((lenBytes[2].toInt() and 0xFF) shl 8) or
                    (lenBytes[3].toInt() and 0xFF)
                val type = String(typeBytes, Charsets.US_ASCII)
                val (headerSize, boxSize) = if (size32 == 1) {
                    if (input.read(extLenBytes) != 8) break
                    var s = 0L
                    for (b in extLenBytes) s = (s shl 8) or (b.toLong() and 0xFF)
                    16L to s
                } else {
                    8L to size32.toLong()
                }
                val payloadSize = (boxSize - headerSize).coerceAtLeast(0L)
                if (type == "mdat") {
                    mdatCount++
                    val buf = ByteArray(8192)
                    var remaining = payloadSize
                    while (remaining > 0) {
                        val toRead = minOf(buf.size.toLong(), remaining).toInt()
                        val read = input.read(buf, 0, toRead)
                        if (read <= 0) break
                        md.update(buf, 0, read)
                        remaining -= read
                    }
                } else {
                    var remaining = payloadSize
                    while (remaining > 0) {
                        val skipped = input.skip(remaining)
                        if (skipped <= 0) {
                            if (input.read() == -1) break
                            remaining--
                        } else {
                            remaining -= skipped
                        }
                    }
                }
            }
        }
        require(mdatCount > 0) { "No mdat box found in ${file.name}" }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Test
    fun spikeS1_basicFileAttributesCreationTimeOnSharedStorage() {
        assertTrue(
            "Expected MANAGE_EXTERNAL_STORAGE to be granted for Spike S1",
            Environment.isExternalStorageManager()
        )

        val sharedDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
            "SpikeS1"
        )
        val workDir = File(sharedDir, "creation_time_work").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val target = File(workDir, "sample.mp3")
            target.writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00))

            // Backdate lastModified by 10 days to see if creationTime() is independent of lastModifiedTime()
            val tenDaysAgoMs = System.currentTimeMillis() - 10L * 24 * 60 * 60 * 1000
            assertTrue("setLastModified failed", target.setLastModified(tenDaysAgoMs))

            val attrsBefore = Files.readAttributes(target.toPath(), BasicFileAttributes::class.java)
            val createdBeforeMs = attrsBefore.creationTime().toMillis()
            val modifiedBeforeMs = attrsBefore.lastModifiedTime().toMillis()
            val createdEqualsModifiedBefore = createdBeforeMs == modifiedBeforeMs

            // Wait briefly and simulate a tag-edit rename-over write
            Thread.sleep(1500)
            val temp = File(workDir, "sample.mp3.tmp")
            temp.writeBytes(byteArrayOf(0x49, 0x44, 0x33, 0x04, 0x00, 0x01))
            assertTrue("renameTo failed", temp.renameTo(target))

            val attrsAfter = Files.readAttributes(target.toPath(), BasicFileAttributes::class.java)
            val createdAfterMs = attrsAfter.creationTime().toMillis()
            val modifiedAfterMs = attrsAfter.lastModifiedTime().toMillis()
            val createdEqualsModifiedAfter = createdAfterMs == modifiedAfterMs

            Log.i(
                TAG,
                "CREATION_TIME_TEST createdBeforeMs=$createdBeforeMs modifiedBeforeMs=$modifiedBeforeMs " +
                    "eqBefore=$createdEqualsModifiedBefore createdAfterMs=$createdAfterMs " +
                    "modifiedAfterMs=$modifiedAfterMs eqAfter=$createdEqualsModifiedAfter"
            )
            assertTrue("Expected positive creationTime", createdBeforeMs > 0L && createdAfterMs > 0L)
        } finally {
            workDir.deleteRecursively()
        }
    }
}
