package com.veritas.musicplayer.library.export

import com.veritas.musicplayer.data.ExportSongRow
import com.veritas.musicplayer.data.ListenEntity
import com.veritas.musicplayer.data.PlaylistEntity
import com.veritas.musicplayer.data.PlaylistItemEntity
import junit.framework.TestCase.assertEquals
import junit.framework.TestCase.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test

class ExportMapperTest {
    private fun song(id: Long) = ExportSongRow(id, "u$id", "/m/$id.mp3", "T$id", "A$id")

    @Test
    fun listensAndItemsPointIntoSongsByPosition() {
        val file = ExportMapper.build(
            1L, listOf(song(10), song(42)),
            listOf(ListenEntity(1, 42, 1000, 1000, 60, 0, 5000, 0)),
            listOf(PlaylistEntity(7, "Gym", 5, 6)),
            listOf(PlaylistItemEntity(1, 7, 10, 0, 111), PlaylistItemEntity(2, 7, 42, 1, 112)),
            emptyList(),
        )
        assertEquals(1, file.listens.single().song)            // song id 42 -> index 1
        assertEquals(listOf(0, 1), file.playlists.single().items.map { it.song })
        assertEquals(listOf(111L, 112L), file.playlists.single().items.map { it.addedAt })
    }

    @Test fun bandGainsParseBothFormats() {
        assertEquals(listOf(1f, -2.5f), ExportMapper.parseBandGains("1, -2.5"))
        assertEquals(listOf(1f, -2.5f), ExportMapper.parseBandGains("[1,-2.5]"))
    }

    @Test fun jsonUsesSnakeCaseAndOmitsNulls() {
        val file = ExportMapper.build(1L, listOf(ExportSongRow(1, null, "/a", null, null)),
            emptyList(), emptyList(), emptyList(), emptyList())
        val text = Json { explicitNulls = false }.encodeToString(ExportFile.serializer(), file)
        assertTrue("exported_at" in text && "\"uuid\"" !in text)
    }
}