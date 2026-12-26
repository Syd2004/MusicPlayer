package com.veritas.musicplayer.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.sound.ReplayGainTags
import java.io.File
import java.util.UUID

internal object PlaybackMediaHelper {

    const val EXTRA_ENTRY_ID = "entry_id"
    const val EXTRA_SONG_ID = "song_id"
    const val EXTRA_ALBUM_ID = "album_id"
    const val EXTRA_PATH = "path"
    const val EXTRA_ARTIST_RAW = "artist_raw"
    const val EXTRA_DURATION_MS = "duration_ms"
    const val EXTRA_RG_TRACK_GAIN_DB = "rg_track_gain_db"
    const val EXTRA_RG_TRACK_PEAK = "rg_track_peak"
    const val EXTRA_RG_ALBUM_GAIN_DB = "rg_album_gain_db"
    const val EXTRA_RG_ALBUM_PEAK = "rg_album_peak"

    suspend fun loadMediaItemsForSongIds(
        database: MusicDatabase,
        songIds: List<Long>,
        coverAuthority: String,
    ): List<MediaItem> {
        if (songIds.isEmpty()) return emptyList()
        val distinctIds = songIds.distinct()
        val songsById = database.songDao().getByIds(distinctIds).associateBy { it.id }
        val albumIds = songsById.values.mapNotNull { it.albumId }.distinct()
        val albumsById = if (albumIds.isNotEmpty()) {
            database.albumDao().getByIds(albumIds).associateBy { it.id }
        } else {
            emptyMap()
        }

        return songIds.mapNotNull { id ->
            val song = songsById[id] ?: return@mapNotNull null
            val albumTitle = song.albumId?.let { albumsById[it]?.title }.orEmpty()
            buildMediaItem(song = song, albumTitle = albumTitle, coverAuthority = coverAuthority)
        }
    }

    fun buildMediaItem(
        song: SongEntity,
        albumTitle: String,
        coverAuthority: String,
    ): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_ENTRY_ID, UUID.randomUUID().toString())
            putLong(EXTRA_SONG_ID, song.id)
            if (song.albumId != null) {
                putLong(EXTRA_ALBUM_ID, song.albumId)
            }
            putString(EXTRA_PATH, song.path)
            putString(EXTRA_ARTIST_RAW, song.artistRaw.orEmpty())
            putLong(EXTRA_DURATION_MS, song.durationMs)
            song.rgTrackGainDb?.let { putFloat(EXTRA_RG_TRACK_GAIN_DB, it) }
            song.rgTrackPeak?.let { putFloat(EXTRA_RG_TRACK_PEAK, it) }
            song.rgAlbumGainDb?.let { putFloat(EXTRA_RG_ALBUM_GAIN_DB, it) }
            song.rgAlbumPeak?.let { putFloat(EXTRA_RG_ALBUM_PEAK, it) }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artistRaw?.takeIf { it.isNotBlank() } ?: "Unknown Artist")
            .setAlbumTitle(albumTitle.ifBlank { null })
            .setDurationMs(song.durationMs.takeIf { it > 0L })
            .setArtworkUri(Uri.parse("content://$coverAuthority/${song.id}"))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(song.id.toString())
            .setUri(Uri.fromFile(File(song.path)))
            .setMediaMetadata(metadata)
            .build()
    }
}

internal fun readReplayGain(mediaItem: MediaItem): ReplayGainTags? {
    val extras = mediaItem.mediaMetadata.extras ?: return null
    val trackGain = if (extras.containsKey(PlaybackMediaHelper.EXTRA_RG_TRACK_GAIN_DB)) extras.getFloat(PlaybackMediaHelper.EXTRA_RG_TRACK_GAIN_DB) else null
    val trackPeak = if (extras.containsKey(PlaybackMediaHelper.EXTRA_RG_TRACK_PEAK)) extras.getFloat(PlaybackMediaHelper.EXTRA_RG_TRACK_PEAK) else null
    val albumGain = if (extras.containsKey(PlaybackMediaHelper.EXTRA_RG_ALBUM_GAIN_DB)) extras.getFloat(PlaybackMediaHelper.EXTRA_RG_ALBUM_GAIN_DB) else null
    val albumPeak = if (extras.containsKey(PlaybackMediaHelper.EXTRA_RG_ALBUM_PEAK)) extras.getFloat(PlaybackMediaHelper.EXTRA_RG_ALBUM_PEAK) else null
    if (trackGain == null && trackPeak == null && albumGain == null && albumPeak == null) return null
    return ReplayGainTags(
        trackGainDb = trackGain,
        trackPeak = trackPeak,
        albumGainDb = albumGain,
        albumPeak = albumPeak,
    )
}

