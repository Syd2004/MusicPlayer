package com.veritas.musicplayer.ui.tagedit

import com.veritas.musicplayer.data.AlbumEntity
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.ui.tags.EditorForm
import com.veritas.musicplayer.ui.tags.EntityTextTools
import com.veritas.musicplayer.ui.tags.FieldError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagEditorFormTest {

    private fun song(
        id: Long,
        title: String = "Song $id",
        artist: String? = "Daddy Yankee",
        genre: String? = "Reggaeton",
        albumId: Long? = 10,
        year: Int? = 2018,
        track: Int? = 1,
        disc: Int? = null,
    ) = SongEntity(
        uuid = "u$id", path = "/m/$id.mp3", folder = "/m", fileSize = 1, fileModified = 1, format = "mp3",
        durationMs = 1000, title = title, albumId = albumId, trackNo = track, discNo = disc, year = year,
        artistRaw = artist, genreRaw = genre,
        rgTrackGainDb = null, rgTrackPeak = null, rgAlbumGainDb = null, rgAlbumPeak = null,
        coverHash = null, searchText = "", sortKey = title.lowercase(), dateAdded = 1,
        isMissing = false, missingSince = null,
    ).copy(id = id)

    private val albums = mapOf(
        10L to AlbumEntity(title = "Legacy", albumArtist = "Various", key = "k", searchText = "", sortKey = "legacy").copy(id = 10),
    )

    private fun single() = EditorForm.from(listOf(song(1)), albums)
    private fun batch() = EditorForm.from(listOf(song(1), song(2, artist = "Snow", track = 2)), albums)

    // ---- single song ----

    @Test
    fun single_showsStoredValues_andIsUnchangedUntilEdited() {
        val form = single()
        assertFalse(form.batch)
        assertEquals("Song 1", form.fields.getValue(TagField.Title).text)
        assertEquals("Legacy", form.fields.getValue(TagField.Album).text)
        assertEquals("Various", form.fields.getValue(TagField.AlbumArtist).text)
        assertEquals("2018", form.fields.getValue(TagField.Year).text)
        assertEquals("", form.fields.getValue(TagField.DiscNo).text)
        assertTrue(form.changedFields().isEmpty())
        assertFalse(form.hasChanges(CoverChange.Keep))
    }

    @Test
    fun single_onlyEditedFieldsAreSent_andValuesAreTrimmed() {
        val form = single().withText(TagField.Artist, "  Daddy Yankee, Snow ")
        assertEquals(mapOf(TagField.Artist to "Daddy Yankee, Snow"), form.changedFields())
    }

    @Test
    fun single_trailingWhitespaceOnlyIsNotAChange() {
        assertTrue(single().withText(TagField.Title, "Song 1  ").changedFields().isEmpty())
    }

    @Test
    fun single_emptyingAFieldClearsIt() {
        val form = single().withText(TagField.Genre, "")
        assertEquals(mapOf(TagField.Genre to null), form.changedFields())
    }

    @Test
    fun coverChangeCountsAsAChange() {
        assertTrue(single().hasChanges(CoverChange.Remove))
    }

    @Test
    fun songWithNoTitleTag_showsFileNameTitle_butNothingIsWrittenUntilEdited() {
        val form = EditorForm.from(listOf(song(1, title = "track01")), albums)
        assertTrue(form.changedFields().isEmpty())
    }

    // ---- batch ----

    @Test
    fun batch_showsSharedValues_andMarksDifferingOnesMixed() {
        val form = batch()
        assertTrue(form.batch)
        assertEquals("Reggaeton", form.fields.getValue(TagField.Genre).text)
        assertFalse(form.fields.getValue(TagField.Genre).mixed)
        val artist = form.fields.getValue(TagField.Artist)
        assertTrue(artist.mixed)
        assertEquals("", artist.text)
        assertTrue(form.changedFields().isEmpty())
    }

    @Test
    fun batch_hidesTitleAndTrack_andNeverSendsThem() {
        val form = batch().withText(TagField.Title, "Hacked").withText(TagField.TrackNo, "9")
        assertFalse(TagField.Title in form.visibleFields)
        assertFalse(TagField.TrackNo in form.visibleFields)
        assertTrue(form.changedFields().isEmpty())
    }

    @Test
    fun batch_typingIntoAMixedFieldSetsIt_andClearAllClearsIt() {
        val typed = batch().withText(TagField.Artist, "Drake")
        assertEquals(mapOf(TagField.Artist to "Drake"), typed.changedFields())

        val cleared = batch().toggleClearAll(TagField.Artist)
        assertEquals(mapOf(TagField.Artist to null), cleared.changedFields())

        val undone = cleared.toggleClearAll(TagField.Artist)
        assertTrue(undone.changedFields().isEmpty())

        val typedAfterClear = cleared.withText(TagField.Artist, "Snow")
        assertEquals(mapOf(TagField.Artist to "Snow"), typedAfterClear.changedFields())
    }

    // ---- validation ----

    @Test
    fun validation_year() {
        assertEquals(FieldError.BadYear, single().withText(TagField.Year, "abc").errors()[TagField.Year])
        assertEquals(FieldError.BadYear, single().withText(TagField.Year, "999").errors()[TagField.Year])
        assertTrue(single().withText(TagField.Year, "2020").errors().isEmpty())
        assertTrue(single().withText(TagField.Year, "").errors().isEmpty()) // clearing is fine
    }

    @Test
    fun validation_trackAndDisc() {
        assertEquals(FieldError.BadNumber, single().withText(TagField.TrackNo, "0").errors()[TagField.TrackNo])
        assertEquals(FieldError.BadNumber, single().withText(TagField.DiscNo, "x").errors()[TagField.DiscNo])
        assertTrue(single().withText(TagField.TrackNo, "12").errors().isEmpty())
    }

    @Test
    fun validation_ignoresUntouchedFields() {
        val odd = EditorForm.from(listOf(song(1, year = 12)), albums) // a bad stored value is not an error until edited
        assertTrue(odd.errors().isEmpty())
    }

    // ---- chips and autocomplete ----

    @Test
    fun chips_showHowTheTextSplits_andFlagNewNames() {
        val chips = EntityTextTools.chips("Daddy Yankee,  Snow , , daddy yankee", setOf("daddy yankee"))
        assertEquals(listOf("Daddy Yankee", "Snow"), chips.map { it.name })
        assertEquals(listOf(false, true), chips.map { it.isNew })
    }

    @Test
    fun suggestions_matchTheTokenBeingTyped_ignoringAccentsAndCase() {
        val names = listOf("Beyoncé", "Bad Bunny", "Drake", "Snow")
        assertEquals(listOf("Beyoncé"), EntityTextTools.suggestions("beyon", names))
        assertEquals(listOf("Bad Bunny"), EntityTextTools.suggestions("Drake, bad", names))
    }

    @Test
    fun suggestions_skipNamesAlreadyInTheField_andEmptyTokens() {
        val names = listOf("Drake", "Drake Bell", "Snow")
        assertEquals(listOf("Drake Bell"), EntityTextTools.suggestions("Drake, Dra", names))
        assertTrue(EntityTextTools.suggestions("Drake, ", names).isEmpty())
        assertTrue(EntityTextTools.suggestions("", names).isEmpty())
    }

    @Test
    fun suggestions_putPrefixMatchesFirst_andRespectTheLimit() {
        val names = listOf("Big Snow", "Snow", "Snowy", "Snowman", "Snowdon", "Snowflake", "Snowden")
        val result = EntityTextTools.suggestions("sno", names, limit = 3)
        assertEquals(3, result.size)
        assertTrue(result.all { it.lowercase().startsWith("sno") })
    }

    @Test
    fun applySuggestion_replacesOnlyTheTokenBeingTyped() {
        assertEquals("Snow", EntityTextTools.applySuggestion("sn", "Snow"))
        assertEquals("Daddy Yankee, Snow", EntityTextTools.applySuggestion("Daddy Yankee, sn", "Snow"))
        assertEquals("A, B, Snow", EntityTextTools.applySuggestion("A, B, sn", "Snow"))
    }

    @Test
    fun clearForAll_onASingleSongField_clearsIt() {
        val f = single().toggleClearAll(TagField.Genre)
        assertTrue(TagField.Genre in f.changedFields())
        assertNull(f.changedFields().getValue(TagField.Genre))
        assertTrue(f.fields.getValue(TagField.Genre).text.isEmpty())
    }
}
