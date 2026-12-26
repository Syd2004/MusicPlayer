package com.veritas.musicplayer.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.veritas.musicplayer.library.AlbumRow
import com.veritas.musicplayer.library.EntityRow
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.SongFilter
import com.veritas.musicplayer.library.SongRow
import com.veritas.musicplayer.library.playlist.PlaylistDetail
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.stats.SongStat
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.stats.Totals
import com.veritas.musicplayer.stats.Within
import com.veritas.musicplayer.ui.stats.AllTimeResult
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumDetailUiState(
    val album: AlbumRow?,
    val songs: List<SongRow>,
)

class AlbumDetailViewModel(
    albumId: Long,
    libraryRepository: LibraryRepository,
) : ViewModel() {

    val uiState: StateFlow<AlbumDetailUiState?> = combine(
        flow { emit(libraryRepository.album(albumId)) },
        libraryRepository.songs(
            SortPreference(SortField.TITLE, ascending = true),
            SongFilter.Album(albumId),
        ),
    ) { album, songs ->
        AlbumDetailUiState(album = album, songs = songs)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    companion object {
        fun factory(
            albumId: Long,
            libraryRepository: LibraryRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AlbumDetailViewModel(albumId, libraryRepository) as T
            }
        }
    }
}

data class ArtistDetailUiState(
    val artist: EntityRow?,
    val albums: List<AlbumRow>,
    val songs: List<SongRow>,
    val allTime: AllTimeResult,
    val topSongs: List<SongStat>,
)

class ArtistDetailViewModel(
    artistId: Long,
    statsScope: StatsScope,
    libraryRepository: LibraryRepository,
    statsRepository: StatsRepository,
) : ViewModel() {

    val uiState: StateFlow<ArtistDetailUiState?> = combine(
        flow { emit(libraryRepository.artist(artistId)) },
        libraryRepository.albums(SortPreference(SortField.TITLE, ascending = true), artistId = artistId),
        libraryRepository.songs(SortPreference(SortField.TITLE, ascending = true), SongFilter.Artist(artistId)),
        statsRepository.artistAllTime(artistId).map(::AllTimeResult),
        statsRepository.topSongs(statsScope.range, statsScope.metric, limit = 10, within = Within.Artist(artistId)),
    ) { artist, albums, songs, allTime, topSongs ->
        ArtistDetailUiState(
            artist = artist,
            albums = albums,
            songs = songs,
            allTime = allTime,
            topSongs = topSongs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    companion object {
        fun factory(
            artistId: Long,
            statsScope: StatsScope,
            libraryRepository: LibraryRepository,
            statsRepository: StatsRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ArtistDetailViewModel(artistId, statsScope, libraryRepository, statsRepository) as T
            }
        }
    }
}

data class GenreDetailUiState(
    val genre: EntityRow?,
    val songs: List<SongRow>,
    val allTime: AllTimeResult,
    val topSongs: List<SongStat>,
)

class GenreDetailViewModel(
    genreId: Long,
    statsScope: StatsScope,
    libraryRepository: LibraryRepository,
    statsRepository: StatsRepository,
) : ViewModel() {

    val uiState: StateFlow<GenreDetailUiState?> = combine(
        flow { emit(libraryRepository.genre(genreId)) },
        libraryRepository.songs(SortPreference(SortField.TITLE, ascending = true), SongFilter.Genre(genreId)),
        statsRepository.genreAllTime(genreId).map(::AllTimeResult),
        statsRepository.topSongs(statsScope.range, statsScope.metric, limit = 10, within = Within.Genre(genreId)),
    ) { genre, songs, allTime, topSongs ->
        GenreDetailUiState(
            genre = genre,
            songs = songs,
            allTime = allTime,
            topSongs = topSongs,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    companion object {
        fun factory(
            genreId: Long,
            statsScope: StatsScope,
            libraryRepository: LibraryRepository,
            statsRepository: StatsRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return GenreDetailViewModel(genreId, statsScope, libraryRepository, statsRepository) as T
            }
        }
    }
}

data class PlaylistDetailUiState(
    val detail: PlaylistDetail?,
    val sort: SortPreference,
    val totals: Totals?,
)

class PlaylistDetailViewModel(
    private val playlistId: Long,
    playlistRepository: PlaylistRepository,
    statsRepository: StatsRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    val uiState: StateFlow<PlaylistDetailUiState?> = combine(
        playlistRepository.playlist(playlistId, SortPreference(SortField.PLAYLIST_ORDER, true)),
        settingsStore.playlistSort(playlistId),
        statsRepository.playlistTotals(playlistId),
    ) { detail, sort, totals ->
        PlaylistDetailUiState(
            detail = detail,
            sort = sort,
            totals = totals,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    fun setSort(preference: SortPreference) {
        viewModelScope.launch {
            settingsStore.updatePlaylistSort(playlistId, preference)
        }
    }

    companion object {
        fun factory(
            playlistId: Long,
            playlistRepository: PlaylistRepository,
            statsRepository: StatsRepository,
            settingsStore: SettingsStore,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return PlaylistDetailViewModel(
                    playlistId = playlistId,
                    playlistRepository = playlistRepository,
                    statsRepository = statsRepository,
                    settingsStore = settingsStore,
                ) as T
            }
        }
    }
}
