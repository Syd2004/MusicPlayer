package com.veritas.musicplayer.ui.components

import androidx.compose.runtime.Immutable

/**
 * Shared song overflow / context actions across Library, Search, and Detail screens.
 */
@Immutable
data class SongActions(
    val playNext: (Long) -> Unit,
    val addToQueue: (Long) -> Unit,
    val addToPlaylist: (List<Long>) -> Unit,
    val editTags: (List<Long>) -> Unit,
    val showInfo: (Long) -> Unit,
    val goToAlbum: (Long) -> Unit,
    val goToArtist: (String) -> Unit,
)
