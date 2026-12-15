package com.veritas.musicplayer.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TagPropertyEditorTest {

    private val base = mapOf(
        "TITLE" to listOf("Con Calma"),
        "ARTIST" to listOf("Daddy Yankee"),
        "SONG_ID" to listOf("3f2b8c1e-5a7d-4e9b-b1c2-9d0e4f6a7b81"),
        "REPLAYGAIN_TRACK_GAIN" to listOf("-7.5 dB"),
        "ENCODER" to listOf("LAME"),
    )

    @Test
    fun apply_changesOnlyRequestedKeys_andKeepsEverythingElse() {
        val out = TagPropertyEditor.apply(base, mapOf(TagField.Artist to "Daddy Yankee, Snow"))
        assertEquals(listOf("Daddy Yankee, Snow"), out["ARTIST"])
        assertEquals(base["SONG_ID"], out["SONG_ID"])
        assertEquals(base["REPLAYGAIN_TRACK_GAIN"], out["REPLAYGAIN_TRACK_GAIN"])
        assertEquals(base["ENCODER"], out["ENCODER"])
        assertEquals(base["TITLE"], out["TITLE"])
    }

    @Test
    fun apply_nullOrBlankClearsTheField() {
        val out = TagPropertyEditor.apply(base, mapOf(TagField.Title to null, TagField.Artist to "   "))
        assertFalse("TITLE" in out)
        assertFalse("ARTIST" in out)
    }

    @Test
    fun apply_removesAliasesAndOtherCasesOfEditedField() {
        val withAliases = base + mapOf("Album Artist" to listOf("Old"), "year" to listOf("1999"))
        val out = TagPropertyEditor.apply(
            withAliases,
            mapOf(TagField.AlbumArtist to "New", TagField.Year to "2020"),
        )
        assertEquals(listOf("New"), out["ALBUMARTIST"])
        assertEquals(listOf("2020"), out["DATE"])
        assertFalse("Album Artist" in out)
        assertFalse("year" in out)
    }

    @Test
    fun apply_trimsEdgeWhitespace_butKeepsInnerText() {
        val out = TagPropertyEditor.apply(base, mapOf(TagField.Genre to "  Reggaeton,  Pop "))
        assertEquals(listOf("Reggaeton,  Pop"), out["GENRE"])
    }

    @Test
    fun verify_passesWhenSavedMapComesBackAsRequested() {
        val fields = mapOf(TagField.Artist to "Daddy Yankee, Snow", TagField.Genre to null)
        val saved = TagPropertyEditor.apply(base, fields)
        assertNull(TagPropertyEditor.verifyTags(base, saved, fields))
    }

    @Test
    fun verify_failsWhenEditedFieldDiffers() {
        val fields = mapOf(TagField.Artist to "Snow")
        val after = base + ("ARTIST" to listOf("Something else"))
        assertNotNull(TagPropertyEditor.verifyTags(base, after, fields))
    }

    @Test
    fun verify_failsWhenSongIdIsDroppedOrChanged() {
        val fields = mapOf(TagField.Title to "New")
        val saved = TagPropertyEditor.apply(base, fields)
        assertNotNull(TagPropertyEditor.verifyTags(base, saved - "SONG_ID", fields))
        assertNotNull(TagPropertyEditor.verifyTags(base, saved + ("SONG_ID" to listOf("other")), fields))
    }

    @Test
    fun verify_failsWhenAnyUnrelatedFrameIsLost() {
        val fields = mapOf(TagField.Title to "New")
        val saved = TagPropertyEditor.apply(base, fields) - "ENCODER"
        assertNotNull(TagPropertyEditor.verifyTags(base, saved, fields))
    }

    @Test
    fun verify_reasonNeverContainsTagValues() {
        val fields = mapOf(TagField.Title to "Secret Title")
        val reason = TagPropertyEditor.verifyTags(base, base, fields)!!
        assertFalse("Secret Title" in reason)
        assertFalse("Con Calma" in reason)
    }

    @Test
    fun verifyCover_coversKeepRemoveReplace() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1, 2, 3)
        val hash = sha256Hex(bytes)
        assertNull(TagPropertyEditor.verifyCover(listOf("a"), listOf("a"), CoverChange.Keep))
        assertNotNull(TagPropertyEditor.verifyCover(listOf("a"), listOf("b"), CoverChange.Keep))
        assertNull(TagPropertyEditor.verifyCover(listOf("a"), emptyList(), CoverChange.Remove))
        assertNotNull(TagPropertyEditor.verifyCover(listOf("a"), listOf("a"), CoverChange.Remove))
        assertNull(TagPropertyEditor.verifyCover(listOf("a"), listOf(hash), CoverChange.Replace(bytes)))
        assertNotNull(TagPropertyEditor.verifyCover(listOf("a"), listOf("a", hash), CoverChange.Replace(bytes)))
    }

    @Test
    fun detectImageMime_recognisesJpegAndPngOnly() {
        assertEquals("image/jpeg", detectImageMime(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0)))
        assertEquals(
            "image/png",
            detectImageMime(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)),
        )
        assertNull(detectImageMime("RIFFxxxxWEBP".toByteArray()))
        assertNull(detectImageMime(ByteArray(0)))
    }
}
