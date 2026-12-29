package com.veritas.musicplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.veritas.musicplayer.ui.components.ListFastScroller
import com.veritas.musicplayer.ui.components.LocatePlayingButton
import com.veritas.musicplayer.ui.components.SelectionBottomBar
import com.veritas.musicplayer.ui.components.SelectionTopBar
import com.veritas.musicplayer.ui.components.fastScrollerLetter
import com.veritas.musicplayer.ui.components.formatDuration
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.SongDetail
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.QueuePosition
import com.veritas.musicplayer.stats.Metric
import com.veritas.musicplayer.stats.SongStat
import com.veritas.musicplayer.stats.StatsRange
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.stats.label
import com.veritas.musicplayer.ui.components.DetailHeaderArt
import com.veritas.musicplayer.ui.components.SongCoverThumbnail
import com.veritas.musicplayer.ui.components.SongInfoDialog
import com.veritas.musicplayer.ui.components.SongListTile
import com.veritas.musicplayer.ui.stats.EntityStatsBlock
import com.veritas.musicplayer.ui.stats.StatListRow
import com.veritas.musicplayer.ui.stats.StatRow
import com.veritas.musicplayer.ui.stats.StatsEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    albumId: Long,
    libraryRepository: LibraryRepository,
    playbackActions: PlaybackActions,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: Dp,
    onSelectionActiveChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val vm: AlbumDetailViewModel = viewModel(
        key = "album-$albumId",
        factory = remember(albumId, libraryRepository) {
            AlbumDetailViewModel.factory(albumId, libraryRepository)
        },
    )
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    val album = uiState?.album
    val songs = uiState?.songs.orEmpty()

    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    LaunchedEffect(selectionActive) { onSelectionActiveChange(selectionActive) }
    DisposableEffect(Unit) { onDispose { onSelectionActiveChange(false) } }
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            DetailTopAppBar(
                title = album?.title ?: "Album",
                selectedIds = selectedSongIds,
                allSongIds = songs.map { it.id },
                onBack = onBack,
                onClearSelection = { selectedSongIds = emptyList() },
                onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            )

            if (uiState == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@Column
            }

            val listState = rememberLazyListState()
            val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
            val currentIdxInList = remember(songs, currentSongId) {
                if (currentSongId == null) -1 else songs.indexOfFirst { it.id == currentSongId }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        DetailHeader(
                            artPath = album?.representativeSongPath ?: songs.firstOrNull()?.path,
                            title = album?.title ?: "",
                            subtitle = buildString {
                                album?.albumArtist?.let { append(it).append(" · ") }
                                val count = album?.songCount ?: songs.size
                                append(if (count == 1) "1 song" else "$count songs")
                                if (songs.isNotEmpty()) append(" · ").append(formatDuration(totalDurationMs))
                            },
                            coverCache = coverCache,
                            onPlay = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = false, sourceLabel = album?.title ?: "Album")
                                    }
                                }
                            },
                            onShuffle = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = true, sourceLabel = album?.title ?: "Album")
                                    }
                                }
                            },
                        )
                    }

                    items(songs, key = { it.id }) { song ->
                        val orderIdx = selectedSongIds.indexOf(song.id)
                        val order = if (orderIdx >= 0) orderIdx + 1 else null
                        SongListTile(
                            song = song,
                            coverCache = coverCache,
                            selected = order != null,
                            selectionOrder = order,
                            isPlaying = currentSongId == song.id,
                            showTrackNumber = true,
                            onClick = {
                                if (selectionActive) {
                                    selectedSongIds = toggleIdSelection(selectedSongIds, song.id)
                                } else {
                                    val ids = songs.map { it.id }
                                    val idx = ids.indexOf(song.id).coerceAtLeast(0)
                                    scope.launch {
                                        playbackActions.play(ids, idx, shuffle = false, sourceLabel = album?.title ?: "Album")
                                    }
                                }
                            },
                            onLongClick = { selectedSongIds = toggleIdSelection(selectedSongIds, song.id) },
                            onGoToAlbum = null,
                            onGoToArtist = if (selectionActive) null else onOpenArtistByName,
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
                ListFastScroller(
                    state = listState,
                    itemCount = songs.size + 1,
                    bottomPadding = bottomContentPadding + 16.dp,
                )
                LocatePlayingButton(
                    listState = listState,
                    targetIndex = if (currentIdxInList >= 0) currentIdxInList + 1 else -1,
                    bottomPadding = bottomContentPadding,
                )
            }
        }

        if (selectionActive) {
            DetailSelectionBottomBar(
                selectedIds = selectedSongIds,
                onClearSelection = { selectedSongIds = emptyList() },
                onPlaySelected = { ids ->
                    scope.launch { playbackActions.play(ids, 0, shuffle = false, sourceLabel = album?.title ?: "Album") }
                },
                onPlayNextSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.NEXT)
                        onShowMessage("Playing next (${ids.size})")
                    }
                },
                onAddToQueueSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.END)
                        onShowMessage("Added ${ids.size} to queue")
                    }
                },
                onAddToPlaylistSelected = onAddToPlaylist,
                onEditTagsSelected = onEditTags,
                onShowInfoSelected = { id -> scope.launch { songInfoDetail = libraryRepository.song(id) } },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    songInfoDetail?.let { SongInfoDialog(detail = it, onDismiss = { songInfoDetail = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistDetailScreen(
    artistId: Long,
    libraryRepository: LibraryRepository,
    statsRepository : StatsRepository,
    playbackActions: PlaybackActions,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: Dp,
    statsScope: StatsScope = StatsScope.Default,
    initialTopSongsExpanded: Boolean = false,
    onSelectionActiveChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val vm: ArtistDetailViewModel = viewModel(
        key = "artist-$artistId-${statsScope.range}-${statsScope.metric}",
        factory = remember(artistId, statsScope, libraryRepository, statsRepository) {
            ArtistDetailViewModel.factory(artistId, statsScope, libraryRepository, statsRepository)
        },
    )
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    val artist = uiState?.artist
    val albums = uiState?.albums.orEmpty()
    val songs = uiState?.songs.orEmpty()
    val allTime = uiState?.allTime
    val topSongs = uiState?.topSongs

    var topSongsExpanded by rememberSaveable(artistId, initialTopSongsExpanded) {
        mutableStateOf(initialTopSongsExpanded)
    }
    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    LaunchedEffect(selectionActive) { onSelectionActiveChange(selectionActive) }
    DisposableEffect(Unit) { onDispose { onSelectionActiveChange(false) } }
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            DetailTopAppBar(
                title = artist?.name ?: "Artist",
                selectedIds = selectedSongIds,
                allSongIds = songs.map { it.id },
                onBack = onBack,
                onClearSelection = { selectedSongIds = emptyList() },
                onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            )

            if (uiState == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@Column
            }

            val listState = rememberLazyListState()
            val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
            val topSongsItemCount = when {
                topSongs == null -> 0
                !topSongsExpanded -> 1
                topSongs.isEmpty() -> 2
                else -> 1 + topSongs.size
            }
            val artistSongsHeaderOffset = 1 +
                (if (albums.isNotEmpty()) 1 else 0) +
                topSongsItemCount +
                1
            val currentArtistSongIdx = remember(songs, currentSongId) {
                if (currentSongId == null) -1 else songs.indexOfFirst { it.id == currentSongId }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        val count = artist?.songCount ?: songs.size
                        DetailHeader(
                            artPath = artist?.sampleSongs?.firstOrNull()?.second ?: songs.firstOrNull()?.path,
                            title = artist?.name ?: "",
                            subtitle = buildString {
                                append(if (count == 1) "1 song" else "$count songs")
                                if (songs.isNotEmpty()) append(" · ").append(formatDuration(totalDurationMs))
                            },
                            coverCache = coverCache,
                            onPlay = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = false, sourceLabel = artist?.name ?: "Artist")
                                    }
                                }
                            },
                            onShuffle = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = true, sourceLabel = artist?.name ?: "Artist")
                                    }
                                }
                            },
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        EntityStatsBlock(allTime)
                    }

                    if (albums.isNotEmpty()) {
                        item {
                            Text(
                                text = "Albums",
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(albums, key = { it.id }) { album ->
                                    Column(
                                        modifier = Modifier
                                            .width(120.dp)
                                            .clickable { onOpenAlbum(album.id) },
                                    ) {
                                        SongCoverThumbnail(
                                            songId = album.representativeSongId,
                                            path = album.representativeSongPath,
                                            fallbackLabel = album.title,
                                            coverCache = coverCache,
                                            modifier = Modifier.size(120.dp),
                                            cornerRadius = 10.dp,
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = album.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (album.songCount == 1) "1 song" else "${album.songCount} songs",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }

                    topSongsSection(
                        scope = statsScope,
                        songs = topSongs,
                        coverCache = coverCache,
                        expanded = topSongsExpanded,
                        onToggleExpanded = { topSongsExpanded = !topSongsExpanded },
                    ) { ids, i ->
                        scope.launch { playbackActions.play(ids, i, shuffle = false, sourceLabel = artist?.name ?: "Artist") }
                    }

                    item(key = "all-songs-header") {
                        Text(
                            text = "All songs (${songs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    items(songs, key = { it.id }) { song ->
                        val orderIdx = selectedSongIds.indexOf(song.id)
                        val order = if (orderIdx >= 0) orderIdx + 1 else null
                        SongListTile(
                            song = song,
                            coverCache = coverCache,
                            selected = order != null,
                            selectionOrder = order,
                            isPlaying = currentSongId == song.id,
                            onClick = {
                                if (selectionActive) {
                                    selectedSongIds = toggleIdSelection(selectedSongIds, song.id)
                                } else {
                                    val ids = songs.map { it.id }
                                    val idx = ids.indexOf(song.id).coerceAtLeast(0)
                                    scope.launch {
                                        playbackActions.play(ids, idx, shuffle = false, sourceLabel = artist?.name ?: "Artist")
                                    }
                                }
                            },
                            onLongClick = { selectedSongIds = toggleIdSelection(selectedSongIds, song.id) },
                            onGoToAlbum = if (selectionActive) null else song.albumId?.let { aid -> { onOpenAlbum(aid) } },
                            onGoToArtist = if (selectionActive) null else onOpenArtistByName,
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
                ListFastScroller(
                    state = listState,
                    itemCount = artistSongsHeaderOffset + songs.size,
                    bubbleTextForIndex = { idx ->
                        val songIdx = idx - artistSongsHeaderOffset
                        songs.getOrNull(songIdx)?.let { fastScrollerLetter(it.title) }
                    },
                    bottomPadding = bottomContentPadding + 16.dp,
                )
                LocatePlayingButton(
                    listState = listState,
                    targetIndex = if (currentArtistSongIdx >= 0) artistSongsHeaderOffset + currentArtistSongIdx else -1,
                    bottomPadding = bottomContentPadding,
                )
            }
        }

        if (selectionActive) {
            DetailSelectionBottomBar(
                selectedIds = selectedSongIds,
                onClearSelection = { selectedSongIds = emptyList() },
                onPlaySelected = { ids ->
                    scope.launch { playbackActions.play(ids, 0, shuffle = false, sourceLabel = artist?.name ?: "Artist") }
                },
                onPlayNextSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.NEXT)
                        onShowMessage("Playing next (${ids.size})")
                    }
                },
                onAddToQueueSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.END)
                        onShowMessage("Added ${ids.size} to queue")
                    }
                },
                onAddToPlaylistSelected = onAddToPlaylist,
                onEditTagsSelected = onEditTags,
                onShowInfoSelected = { id -> scope.launch { songInfoDetail = libraryRepository.song(id) } },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    songInfoDetail?.let { SongInfoDialog(detail = it, onDismiss = { songInfoDetail = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GenreDetailScreen(
    genreId: Long,
    libraryRepository: LibraryRepository,
    statsRepository: StatsRepository,
    playbackActions: PlaybackActions,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: Dp,
    statsScope: StatsScope = StatsScope.Default,
    initialTopSongsExpanded: Boolean = false,
    onSelectionActiveChange: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val vm: GenreDetailViewModel = viewModel(
        key = "genre-$genreId-${statsScope.range}-${statsScope.metric}",
        factory = remember(genreId, statsScope, libraryRepository, statsRepository) {
            GenreDetailViewModel.factory(genreId, statsScope, libraryRepository, statsRepository)
        },
    )
    val uiState by vm.uiState.collectAsStateWithLifecycle()
    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    val genre = uiState?.genre
    val songs = uiState?.songs.orEmpty()
    val genreAllTime = uiState?.allTime
    val topSongs = uiState?.topSongs

    var topSongsExpanded by rememberSaveable(genreId, initialTopSongsExpanded) {
        mutableStateOf(initialTopSongsExpanded)
    }
    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    LaunchedEffect(selectionActive) { onSelectionActiveChange(selectionActive) }
    DisposableEffect(Unit) { onDispose { onSelectionActiveChange(false) } }
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            DetailTopAppBar(
                title = genre?.name ?: "Genre",
                selectedIds = selectedSongIds,
                allSongIds = songs.map { it.id },
                onBack = onBack,
                onClearSelection = { selectedSongIds = emptyList() },
                onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            )

            if (uiState == null) {
                Box(modifier = Modifier.fillMaxSize())
                return@Column
            }

            val listState = rememberLazyListState()
            val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
            val topSongsItemCount = when {
                topSongs == null -> 0
                !topSongsExpanded -> 1
                topSongs.isEmpty() -> 2
                else -> 1 + topSongs.size
            }
            val genreSongsHeaderOffset = 1 + topSongsItemCount + 1
            val currentGenreSongIdx = remember(songs, currentSongId) {
                if (currentSongId == null) -1 else songs.indexOfFirst { it.id == currentSongId }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        val count = genre?.songCount ?: songs.size
                        DetailHeader(
                            artPath = genre?.sampleSongs?.firstOrNull()?.second ?: songs.firstOrNull()?.path,
                            title = genre?.name ?: "",
                            subtitle = buildString {
                                append(if (count == 1) "1 song" else "$count songs")
                                if (songs.isNotEmpty()) append(" · ").append(formatDuration(totalDurationMs))
                            },
                            coverCache = coverCache,
                            onPlay = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = false, sourceLabel = genre?.name ?: "Genre")
                                    }
                                }
                            },
                            onShuffle = {
                                val ids = songs.map { it.id }
                                if (ids.isNotEmpty()) {
                                    scope.launch {
                                        playbackActions.play(ids, 0, shuffle = true, sourceLabel = genre?.name ?: "Genre")
                                    }
                                }
                            },
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        EntityStatsBlock(genreAllTime)
                    }

                    topSongsSection(
                        scope = statsScope,
                        songs = topSongs,
                        coverCache = coverCache,
                        expanded = topSongsExpanded,
                        onToggleExpanded = { topSongsExpanded = !topSongsExpanded },
                    ) { ids, i ->
                        scope.launch { playbackActions.play(ids, i, shuffle = false, sourceLabel = genre?.name ?: "Genre") }
                    }

                    item(key = "all-songs-header") {
                        Text(
                            text = "All songs (${songs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    items(songs, key = { it.id }) { song ->
                        val orderIdx = selectedSongIds.indexOf(song.id)
                        val order = if (orderIdx >= 0) orderIdx + 1 else null
                        SongListTile(
                            song = song,
                            coverCache = coverCache,
                            selected = order != null,
                            selectionOrder = order,
                            isPlaying = currentSongId == song.id,
                            onClick = {
                                if (selectionActive) {
                                    selectedSongIds = toggleIdSelection(selectedSongIds, song.id)
                                } else {
                                    val ids = songs.map { it.id }
                                    val idx = ids.indexOf(song.id).coerceAtLeast(0)
                                    scope.launch {
                                        playbackActions.play(ids, idx, shuffle = false, sourceLabel = genre?.name ?: "Genre")
                                    }
                                }
                            },
                            onLongClick = { selectedSongIds = toggleIdSelection(selectedSongIds, song.id) },
                            onGoToAlbum = if (selectionActive) null else song.albumId?.let { aid -> { onOpenAlbum(aid) } },
                            onGoToArtist = if (selectionActive) null else onOpenArtistByName,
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
                ListFastScroller(
                    state = listState,
                    itemCount = genreSongsHeaderOffset + songs.size,
                    bubbleTextForIndex = { idx ->
                        val songIdx = idx - genreSongsHeaderOffset
                        songs.getOrNull(songIdx)?.let { fastScrollerLetter(it.title) }
                    },
                    bottomPadding = bottomContentPadding + 16.dp,
                )
                LocatePlayingButton(
                    listState = listState,
                    targetIndex = if (currentGenreSongIdx >= 0) genreSongsHeaderOffset + currentGenreSongIdx else -1,
                    bottomPadding = bottomContentPadding,
                )
            }
        }

        if (selectionActive) {
            DetailSelectionBottomBar(
                selectedIds = selectedSongIds,
                onClearSelection = { selectedSongIds = emptyList() },
                onPlaySelected = { ids ->
                    scope.launch { playbackActions.play(ids, 0, shuffle = false, sourceLabel = genre?.name ?: "Genre") }
                },
                onPlayNextSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.NEXT)
                        onShowMessage("Playing next (${ids.size})")
                    }
                },
                onAddToQueueSelected = { ids ->
                    scope.launch {
                        playbackActions.enqueue(ids, QueuePosition.END)
                        onShowMessage("Added ${ids.size} to queue")
                    }
                },
                onAddToPlaylistSelected = onAddToPlaylist,
                onEditTagsSelected = onEditTags,
                onShowInfoSelected = { id -> scope.launch { songInfoDetail = libraryRepository.song(id) } },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    songInfoDetail?.let { SongInfoDialog(detail = it, onDismiss = { songInfoDetail = null }) }
}

@Composable
internal fun DetailHeader(
    artPath: String?,
    title: String,
    subtitle: String,
    coverCache: CoverCache,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    playEnabled: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        DetailHeaderArt(
            path = artPath,
            fallbackLabel = title,
            coverCache = coverCache,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onPlay,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Play")
            }
            OutlinedButton(
                onClick = onShuffle,
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.Shuffle, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Shuffle")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

fun LazyListScope.topSongsSection(
    scope: StatsScope,
    songs: List<SongStat>?,                       // null = still loading
    coverCache: CoverCache,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onPlay: (songIds: List<Long>, index: Int) -> Unit,
) {
    if (songs == null) return
    item(key = "top-songs-header") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Top songs", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${scope.range.label()} · by ${if (scope.metric == Metric.Plays) "plays" else "listen time"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse top songs" else "Expand top songs",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (!expanded) return
    if (songs.isEmpty()) {
        item(key = "top-songs-empty") {
            Text(
                if (scope.range is StatsRange.AllTime) "Not played yet" else "Nothing played in this period",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    } else {
        val ids = songs.map { it.songId }
        itemsIndexed(songs, key = { _, s -> "top-${s.songId}" }) { i, s ->
            StatListRow(
                rank = i + 1,
                row = StatRow(
                    s.songId,
                    s.title ?: "Unknown",
                    s.artistRaw?.takeIf { it.isNotBlank() },
                    s.path,
                    s.listenedMs,
                    s.plays
                ),
                metric = scope.metric, entity = StatsEntity.Songs, coverCache = coverCache,
            ) { onPlay(ids, i) }
        }
    }
}

private fun toggleIdSelection(current: List<Long>, id: Long): List<Long> =
    if (id in current) current - id else current + id

private fun toggleSelectAllIds(current: List<Long>, allIds: List<Long>): List<Long> {
    if (allIds.isEmpty()) return current
    return if (allIds.all { it in current }) emptyList()
    else current + allIds.filter { it !in current }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailTopAppBar(
    title: String,
    selectedIds: List<Long>,
    allSongIds: List<Long>,
    onBack: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: (List<Long>) -> Unit,
) {
    if (selectedIds.isNotEmpty()) {
        val allSelected = allSongIds.isNotEmpty() && allSongIds.all { it in selectedIds }
        SelectionTopBar(
            count = selectedIds.size,
            allSelected = allSelected,
            showSelectAll = allSongIds.isNotEmpty(),
            onClear = onClearSelection,
            onSelectAll = { onSelectAll(allSongIds) },
        )
    } else {
        TopAppBar(
            title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
    }
}

@Composable
private fun DetailSelectionBottomBar(
    selectedIds: List<Long>,
    onClearSelection: () -> Unit,
    onPlaySelected: (List<Long>) -> Unit,
    onPlayNextSelected: (List<Long>) -> Unit,
    onAddToQueueSelected: (List<Long>) -> Unit,
    onAddToPlaylistSelected: (List<Long>) -> Unit,
    onEditTagsSelected: (List<Long>) -> Unit,
    onShowInfoSelected: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectionBottomBar(
        canEditTags = true,
        canShowInfo = selectedIds.size == 1,
        onPlayNext = {
            val ids = selectedIds.toList()
            onClearSelection()
            onPlayNextSelected(ids)
        },
        onAddToQueue = {
            val ids = selectedIds.toList()
            onClearSelection()
            onAddToQueueSelected(ids)
        },
        onAddToPlaylist = {
            val ids = selectedIds.toList()
            onClearSelection()
            onAddToPlaylistSelected(ids)
        },
        onPlay = {
            val ids = selectedIds.toList()
            onClearSelection()
            onPlaySelected(ids)
        },
        onEditTags = {
            val ids = selectedIds.toList()
            onClearSelection()
            onEditTagsSelected(ids)
        },
        onShowInfo = {
            val id = selectedIds.singleOrNull()
            onClearSelection()
            if (id != null) onShowInfoSelected(id)
        },
        modifier = modifier,
    )
}