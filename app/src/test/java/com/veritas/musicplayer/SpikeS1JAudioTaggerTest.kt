package com.veritas.musicplayer

import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.mp3.MP3File
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodyTXXX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger

class SpikeS1JAudioTaggerTest {

    @Test
    fun spikeS1_jaudiotagger_realMp3Copies() {
        // Silence verbose jaudiotagger JUL logging
        Logger.getLogger("org.jaudiotagger").level = Level.OFF

        val fixturesDir = locateTestAudiosDir()
        val mp3Files = fixturesDir.listFiles { f -> f.isFile && f.extension.equals("mp3", ignoreCase = true) }
            ?.sortedBy { it.name }
            ?: emptyList()
        assertTrue("Expected MP3 files in ${fixturesDir.absolutePath}", mp3Files.isNotEmpty())

        val workDir = Files.createTempDirectory("spike_s1_jaudiotagger_").toFile()
        try {
            var allAudioHashesMatch = true
            var allCustomFieldsSurvived = true
            val summaryLines = mutableListOf<String>()

            for (original in mp3Files) {
                try {
                    val copy = File(workDir, original.name)
                    original.copyTo(copy, overwrite = true)

                    val beforeAudioHash = sha256AudioOnly(copy)
                    val beforeAudioFile = AudioFileIO.read(copy) as MP3File
                    val beforeTag = beforeAudioFile.iD3v2Tag
                    val beforeVersion = beforeTag?.let { it::class.simpleName } ?: "None"
                    val beforeTxxx = extractTxxx(beforeTag)
                    val beforeArtworkCount = beforeTag?.artworkList?.size ?: 0
                    val beforeArtists = beforeTag?.getAll(FieldKey.ARTIST) ?: emptyList()

                    // Write to temp copy, verify, and rename over copy
                    val tempFile = File(workDir, "${original.name}.tmp")
                    copy.copyTo(tempFile, overwrite = true)

                    val audioFile = AudioFileIO.readAs(tempFile, "mp3") as MP3File
                    val tag = audioFile.iD3v2TagAsv24 ?: ID3v24Tag().also { audioFile.iD3v2Tag = it }

                    val existingSongId = beforeTxxx.entries
                        .firstOrNull { it.key.equals("SONG_ID", ignoreCase = true) }?.value
                    val testSongId = existingSongId ?: UUID.randomUUID().toString()
                    if (existingSongId == null) {
                        setTxxx(tag, "SONG_ID", testSongId)
                    }

                    // Also ensure an rsgain-style TXXX is present or preserved
                    val existingRg = beforeTxxx.entries
                        .firstOrNull { it.key.equals("replaygain_track_gain", ignoreCase = true) }?.value
                    val testRg = existingRg ?: "-5.25 dB"
                    if (existingRg == null) {
                        setTxxx(tag, "replaygain_track_gain", testRg)
                    }

                    // Edit a standard field and a multi-value field
                    tag.setField(FieldKey.COMMENT, "SpikeS1Test")
                    audioFile.commit()

                    // Rename temp over target
                    Files.move(
                        tempFile.toPath(),
                        copy.toPath(),
                        StandardCopyOption.REPLACE_EXISTING
                    )

                    val afterAudioHash = sha256AudioOnly(copy)
                    val afterAudioFile = AudioFileIO.read(copy) as MP3File
                    val afterTag = afterAudioFile.iD3v2Tag
                    val afterVersion = afterTag?.let { it::class.simpleName } ?: "None"
                    val afterTxxx = extractTxxx(afterTag)
                    val afterArtworkCount = afterTag?.artworkList?.size ?: 0
                    val afterComment = afterTag?.getFirst(FieldKey.COMMENT)

                    val hashMatch = (beforeAudioHash == afterAudioHash)
                    if (!hashMatch) allAudioHashesMatch = false

                    val songIdSurvived = afterTxxx.entries
                        .firstOrNull { it.key.equals("SONG_ID", ignoreCase = true) }?.value == testSongId
                    val rgSurvived = afterTxxx.entries
                        .firstOrNull { it.key.equals("replaygain_track_gain", ignoreCase = true) }?.value == testRg
                    val artworkSurvived = (afterArtworkCount == beforeArtworkCount)
                    if (!songIdSurvived || !rgSurvived || !artworkSurvived) {
                        allCustomFieldsSurvived = false
                    }

                    summaryLines.add(
                        "${original.name} | beforeVer=$beforeVersion -> afterVer=$afterVersion | " +
                            "beforeTxxx=${beforeTxxx.keys} | artists=${beforeArtists.size} | " +
                            "art=$beforeArtworkCount->$afterArtworkCount | comment=$afterComment | " +
                            "songIdOk=$songIdSurvived | rgOk=$rgSurvived | audioHashMatch=$hashMatch"
                    )
                } catch (e: Exception) {
                    val headerHex = original.inputStream().use {
                        val buf = ByteArray(16)
                        val n = it.read(buf)
                        buf.take(n.coerceAtLeast(0)).joinToString(" ") { b -> "%02X".format(b) }
                    }
                    summaryLines.add(
                        "ERROR ${original.name} | ${e::class.simpleName}: ${e.message} | header=[$headerHex]"
                    )
                    allAudioHashesMatch = false
                }
            }

            println("=== SPIKE S1 JAUDIOTAGGER SUMMARY (${mp3Files.size} files) ===")
            summaryLines.forEach { println(it) }

            assertTrue("Some audio hashes changed after write!", allAudioHashesMatch)
            assertTrue("Some custom fields or artwork did not survive!", allCustomFieldsSurvived)
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun locateTestAudiosDir(): File {
        val candidates = listOf(
            File("src/test/java/com/veritas/musicplayer/testAudios"),
            File("app/src/test/java/com/veritas/musicplayer/testAudios")
        )
        return candidates.firstOrNull { it.exists() && it.isDirectory }
            ?: error("Could not find testAudios dir from ${File(".").absolutePath}")
    }

    private fun extractTxxx(tag: AbstractID3v2Tag?): Map<String, String> {
        if (tag == null) return emptyMap()
        val result = linkedMapOf<String, String>()
        val frames = tag.getFields("TXXX")
        for (field in frames) {
            val frame = field as? AbstractID3v2Frame ?: continue
            val body = frame.body as? FrameBodyTXXX ?: continue
            result[body.description] = body.text
        }
        return result
    }

    private fun setTxxx(tag: AbstractID3v2Tag, description: String, value: String) {
        val frame = tag.createFrame("TXXX")
        val body = frame.body as FrameBodyTXXX
        body.description = description
        body.text = value
        tag.addField(frame)
    }

    private fun sha256AudioOnly(file: File): String {
        val bytes = file.readBytes()
        var start = 0
        // Skip ID3v2 header if present ("ID3")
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
        // Skip ID3v1 trailing 128-byte tag if present ("TAG")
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
}
