package com.veritas.musicplayer.tags

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TagLibPropertyParserTest {

    @Test
    fun parsesMultiValueArtistsReplayGainAndTrackNumbers() {
        val map = mapOf(
            "SONG_ID" to arrayOf("550e8400-e29b-41d4-a716-446655440000"),
            "TITLE" to arrayOf("Con Calma"),
            "ARTIST" to arrayOf("Daddy Yankee", "Snow"),
            "ALBUM" to arrayOf("Single"),
            "ALBUMARTIST" to arrayOf("Daddy Yankee"),
            "GENRE" to arrayOf("Reggaeton, Pop"),
            "DATE" to arrayOf("2019-01-24"),
            "TRACKNUMBER" to arrayOf("3/12"),
            "DISCNUMBER" to arrayOf("1/2"),
            "REPLAYGAIN_TRACK_GAIN" to arrayOf("-6.42 dB"),
            "REPLAYGAIN_TRACK_PEAK" to arrayOf("0.988123"),
        )

        val tags = TagLibTagService.parsePropertyMap(map, durationMs = 193_000L)

        assertEquals("550e8400-e29b-41d4-a716-446655440000", tags.uuid)
        assertEquals("Con Calma", tags.title)
        assertEquals("Daddy Yankee, Snow", tags.artistRaw)
        assertEquals("Single", tags.album)
        assertEquals("Daddy Yankee", tags.albumArtist)
        assertEquals("Reggaeton, Pop", tags.genreRaw)
        assertEquals(2019, tags.year)
        assertEquals(3, tags.trackNo)
        assertEquals(1, tags.discNo)
        assertEquals(193_000L, tags.durationMs)
        assertEquals(-6.42f, tags.rgTrackGainDb!!, 0.001f)
        assertEquals(0.988123f, tags.rgTrackPeak!!, 0.0001f)
        assertNull(tags.rgAlbumGainDb)
    }
}
