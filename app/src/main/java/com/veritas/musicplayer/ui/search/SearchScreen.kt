package com.veritas.musicplayer.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.SearchResults
import com.veritas.musicplayer.library.SongDetail
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.QueuePosition
import com.veritas.musicplayer.ui.components.CollageCoverThumbnail
import com.veritas.musicplayer.ui.components.SongCoverThumbnail
import com.veritas.musicplayer.ui.components.SongInfoDialog
import com.veritas.musicplayer.ui.components.SongListTile
import com.veritas.musicplayer.ui.components.verticalScrollbar
import kotlinx.coroutines.launch

enum class SearchFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    GENRES("Genres"),
}

internal const val ALL_SECTION_LIMIT = 5

internal fun SearchResults.isEmptyFor(filter: SearchFilter): Boolean = when (filter) {
    SearchFilter.ALL -> isEmpty
    SearchFilter.SONGS -> songs.isEmpty()
    SearchFilter.ALBUMS -> albums.isEmpty()
    SearchFilter.ARTISTS -> artists.isEmpty()
    SearchFilter.GENRES -> genres.isEmpty()
}

internal fun <T> sectionItemsForFilter(items: List<T>, filter: SearchFilter): List<T> =
    if (filter == SearchFilter.ALL && items.size > ALL_SECTION_LIMIT) {
        items.take(ALL_SECTION_LIMIT)
    } else {
        items
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    libraryRepository: LibraryRepository,
    playbackActions: PlaybackActions,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenGenre: (Long) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    val focusRequester = remember { FocusRequester() }
    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }

    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    val rawResults by remember(query) { libraryRepository.search(query) }
        .collectAsStateWithLifecycle(initialValue = null)
    val results = rawResults?.takeIf { it.query == query }

    LaunchedEffect(Unit) {
        if (query.isEmpty()) {
            focusRequester.requestFocus()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            title = {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search songs, albums, artists, genres") },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            },
            actions = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear search")
                    }
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchFilter.entries.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter.label) },
                )
            }
        }

        if (query.isBlank()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Type to search your library",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (results == null) {
            Box(modifier = Modifier.fillMaxSize())
        } else if (results.isEmptyFor(selectedFilter)) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (selectedFilter == SearchFilter.ALL) "No results" else "No matching ${selectedFilter.label.lowercase()}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            val showSongs = (selectedFilter == SearchFilter.ALL || selectedFilter == SearchFilter.SONGS) && results.songs.isNotEmpty()
            val showAlbums = (selectedFilter == SearchFilter.ALL || selectedFilter == SearchFilter.ALBUMS) && results.albums.isNotEmpty()
            val showArtists = (selectedFilter == SearchFilter.ALL || selectedFilter == SearchFilter.ARTISTS) && results.artists.isNotEmpty()
            val showGenres = (selectedFilter == SearchFilter.ALL || selectedFilter == SearchFilter.GENRES) && results.genres.isNotEmpty()

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = 24.dp),
            ) {
                if (showSongs) {
                    val displayedSongs = sectionItemsForFilter(results.songs, selectedFilter)
                    val hasMore = selectedFilter == SearchFilter.ALL && results.songs.size > ALL_SECTION_LIMIT
                    item(key = "header_songs") {
                        SectionHeader(
                            title = "Songs (${results.songs.size})",
                            showAll = hasMore,
                            onShowAll = { selectedFilter = SearchFilter.SONGS },
                        )
                    }
                    items(displayedSongs, key = { "song_${it.id}" }) { song ->
                        SongListTile(
                            song = song,
                            coverCache = coverCache,
                            selected = false,
                            selectionOrder = null,
                            isPlaying = currentSongId == song.id,
                            onClick = {
                                val songIds = results.songs.map { it.id }
                                val index = songIds.indexOf(song.id).coerceAtLeast(0)
                                scope.launch {
                                    playbackActions.play(
                                        songIds = songIds,
                                        startIndex = index,
                                        shuffle = false,
                                        sourceLabel = "Search",
                                    )
                                }
                            },
                            onLongClick = {},
                            onGoToAlbum = song.albumId?.let { aid -> { onOpenAlbum(aid) } },
                            onGoToArtist = onOpenArtistByName,
                            onShowInfo = { scope.launch { songInfoDetail = libraryRepository.song(song.id) } },
                            onEditTags = { onEditTags(listOf(song.id)) },
                            onAddToPlaylist = { onAddToPlaylist(listOf(song.id)) },
                            onPlayNext = {
                                scope.launch {
                                    playbackActions.enqueue(listOf(song.id), QueuePosition.NEXT)
                                    onShowMessage("Playing next")
                                }
                            },
                            onAddToQueue = {
                                scope.launch {
                                    playbackActions.enqueue(listOf(song.id), QueuePosition.END)
                                    onShowMessage("Added to queue")
                                }
                            },
                        )
                    }
                }

                if (showAlbums) {
                    val displayedAlbums = sectionItemsForFilter(results.albums, selectedFilter)
                    val hasMore = selectedFilter == SearchFilter.ALL && results.albums.size > ALL_SECTION_LIMIT
                    item(key = "header_albums") {
                        SectionHeader(
                            title = "Albums (${results.albums.size})",
                            showAll = hasMore,
                            onShowAll = { selectedFilter = SearchFilter.ALBUMS },
                        )
                    }
                    items(displayedAlbums, key = { "album_${it.id}" }) { album ->
                        SearchEntityRow(
                            title = album.title,
                            subtitle = buildString {
                                album.albumArtist?.let { append(it).append(" · ") }
                                append(if (album.songCount == 1) "1 song" else "${album.songCount} songs")
                            },
                            onClick = { onOpenAlbum(album.id) },
                            cover = {
                                SongCoverThumbnail(
                                    songId = album.representativeSongId,
                                    path = album.representativeSongPath,
                                    fallbackLabel = album.title,
                                    coverCache = coverCache,
                                    modifier = Modifier.size(44.dp),
                                    cornerRadius = 8.dp,
                                )
                            },
                        )
                    }
                }

                if (showArtists) {
                    val displayedArtists = sectionItemsForFilter(results.artists, selectedFilter)
                    val hasMore = selectedFilter == SearchFilter.ALL && results.artists.size > ALL_SECTION_LIMIT
                    item(key = "header_artists") {
                        SectionHeader(
                            title = "Artists (${results.artists.size})",
                            showAll = hasMore,
                            onShowAll = { selectedFilter = SearchFilter.ARTISTS },
                        )
                    }
                    items(displayedArtists, key = { "artist_${it.id}" }) { artist ->
                        SearchEntityRow(
                            title = artist.name,
                            subtitle = if (artist.songCount == 1) "1 song" else "${artist.songCount} songs",
                            onClick = { onOpenArtist(artist.id) },
                            cover = {
                                CollageCoverThumbnail(
                                    entityKey = "artist_${artist.id}",
                                    sampleSongs = artist.sampleSongs,
                                    fallbackLabel = artist.name,
                                    coverCache = coverCache,
                                    modifier = Modifier.size(44.dp),
                                    cornerRadius = 8.dp,
                                )
                            },
                        )
                    }
                }

                if (showGenres) {
                    val displayedGenres = sectionItemsForFilter(results.genres, selectedFilter)
                    val hasMore = selectedFilter == SearchFilter.ALL && results.genres.size > ALL_SECTION_LIMIT
                    item(key = "header_genres") {
                        SectionHeader(
                            title = "Genres (${results.genres.size})",
                            showAll = hasMore,
                            onShowAll = { selectedFilter = SearchFilter.GENRES },
                        )
                    }
                    items(displayedGenres, key = { "genre_${it.id}" }) { genre ->
                        SearchEntityRow(
                            title = genre.name,
                            subtitle = if (genre.songCount == 1) "1 song" else "${genre.songCount} songs",
                            onClick = { onOpenGenre(genre.id) },
                            cover = {
                                CollageCoverThumbnail(
                                    entityKey = "genre_${genre.id}",
                                    sampleSongs = genre.sampleSongs,
                                    fallbackLabel = genre.name,
                                    coverCache = coverCache,
                                    modifier = Modifier.size(44.dp),
                                    cornerRadius = 8.dp,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    songInfoDetail?.let { SongInfoDialog(detail = it, onDismiss = { songInfoDetail = null }) }
}

@Composable
private fun SectionHeader(
    title: String,
    showAll: Boolean = false,
    onShowAll: () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        if (showAll) {
            TextButton(onClick = onShowAll) {
                Text("Show all")
            }
        }
    }
}

@Composable
private fun SearchEntityRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    cover: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
