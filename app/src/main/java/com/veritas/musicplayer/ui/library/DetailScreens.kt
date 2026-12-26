package com.veritas.musicplayer.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.veritas.musicplayer.ui.components.formatDuration
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.SelectAll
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.library.AlbumRow
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.EntityRow
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.SongDetail
import com.veritas.musicplayer.library.SongFilter
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.QueuePosition
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.stats.Metric
import com.veritas.musicplayer.stats.SongStat
import com.veritas.musicplayer.stats.StatsRange
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.stats.Within
import com.veritas.musicplayer.stats.label
import com.veritas.musicplayer.ui.components.DetailHeaderArt
import com.veritas.musicplayer.ui.components.SongCoverThumbnail
import com.veritas.musicplayer.ui.components.SongInfoDialog
import com.veritas.musicplayer.ui.components.SongListTile
import com.veritas.musicplayer.ui.stats.AllTimeResult
import com.veritas.musicplayer.ui.stats.EntityStatsBlock
import com.veritas.musicplayer.ui.stats.StatListRow
import com.veritas.musicplayer.ui.stats.StatRow
import com.veritas.musicplayer.ui.stats.StatsEntity
import kotlinx.coroutines.flow.map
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
) {
    val scope = rememberCoroutineScope()
    val album by produceState<AlbumRow?>(initialValue = null, key1 = albumId) {
        value = libraryRepository.album(albumId)
    }
    val songs by remember(albumId) {
        libraryRepository.songs(
            SortPreference(SortField.TITLE, ascending = true),
            SongFilter.Album(albumId),
        )
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopAppBar(
            title = album?.title ?: "Album",
            selectedIds = selectedSongIds,
            allSongIds = songs.map { it.id },
            onBack = onBack,
            onClearSelection = { selectedSongIds = emptyList() },
            onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            onPlaySelected = { ids ->
                scope.launch { playbackActions.play(ids, startIndex = 0, shuffle = false, sourceLabel = album?.title ?: "Album") }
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
        )

        val listState = rememberLazyListState()
        val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = bottomContentPadding + 16.dp),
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
    statsScope: StatsScope = StatsScope.Default
) {
    val scope = rememberCoroutineScope()
    val artist by produceState<EntityRow?>(initialValue = null, key1 = artistId) {
        value = libraryRepository.artist(artistId)
    }
    val albums by remember(artistId) {
        libraryRepository.albums(SortPreference(SortField.TITLE, ascending = true), artistId = artistId)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val songs by remember(artistId) {
        libraryRepository.songs(
            SortPreference(SortField.TITLE, ascending = true),
            SongFilter.Artist(artistId),
        )
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }
    val allTime by remember(artistId) { statsRepository.artistAllTime(artistId).map(::AllTimeResult) }
        .collectAsStateWithLifecycle(initialValue = null)
    val topSongs by remember(artistId, statsScope) {
        statsRepository.topSongs(statsScope.range, statsScope.metric, limit = 10, within = Within.Artist(artistId))
    }.collectAsStateWithLifecycle(initialValue = null)

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopAppBar(
            title = artist?.name ?: "Artist",
            selectedIds = selectedSongIds,
            allSongIds = songs.map { it.id },
            onBack = onBack,
            onClearSelection = { selectedSongIds = emptyList() },
            onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            onPlaySelected = { ids ->
                scope.launch { playbackActions.play(ids, startIndex = 0, shuffle = false, sourceLabel = artist?.name ?: "Artist") }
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
        )

        val listState = rememberLazyListState()
        val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = bottomContentPadding + 16.dp),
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

            topSongsSection(statsScope, topSongs, coverCache) { ids, i ->
                scope.launch { playbackActions.play(ids, i, shuffle = false, sourceLabel = artist?.name ?: "Artist") }
            }

            item {
                Text(
                    text = "Songs",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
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
) {
    val scope = rememberCoroutineScope()
    val genre by produceState<EntityRow?>(initialValue = null, key1 = genreId) {
        value = libraryRepository.genre(genreId)
    }
    val songs by remember(genreId) {
        libraryRepository.songs(
            SortPreference(SortField.TITLE, ascending = true),
            SongFilter.Genre(genreId),
        )
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }
    var selectedSongIds by remember { mutableStateOf<List<Long>>(emptyList()) }
    val selectionActive = selectedSongIds.isNotEmpty()
    BackHandler(enabled = selectionActive) { selectedSongIds = emptyList() }
    val genreAllTime by remember(genreId) { statsRepository.genreAllTime(genreId).map(::AllTimeResult) }
        .collectAsStateWithLifecycle(initialValue = null)
    val topSongs by remember(genreId, statsScope) {
        statsRepository.topSongs(statsScope.range, statsScope.metric, limit = 10, within = Within.Genre(genreId))
    }.collectAsStateWithLifecycle(initialValue = null)

    Column(modifier = Modifier.fillMaxSize()) {
        DetailTopAppBar(
            title = genre?.name ?: "Genre",
            selectedIds = selectedSongIds,
            allSongIds = songs.map { it.id },
            onBack = onBack,
            onClearSelection = { selectedSongIds = emptyList() },
            onSelectAll = { ids -> selectedSongIds = toggleSelectAllIds(selectedSongIds, ids) },
            onPlaySelected = { ids ->
                scope.launch { playbackActions.play(ids, startIndex = 0, shuffle = false, sourceLabel = genre?.name ?: "Genre") }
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
        )

        val listState = rememberLazyListState()
        val totalDurationMs = remember(songs) { songs.sumOf { it.durationMs.coerceAtLeast(0L) } }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = bottomContentPadding + 16.dp),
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

            topSongsSection(statsScope, topSongs, coverCache) { ids, i ->
                scope.launch { playbackActions.play(ids, i, shuffle = false, sourceLabel = genre?.name ?: "Genre") }
            }

            items(songs, key = { it.id }) { song ->
                val orderIdx = selectedSongIds.indexOf(song.id)
                val order = if (orderIdx >= 0) orderIdx + 1 else null
                SongListTile(
                    song = song,
                    coverCache = coverCache,
                    selected = order != null,
                    selectionOrder = order,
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
    onPlay: (songIds: List<Long>, index: Int) -> Unit,
) {
    if (songs == null) return
    item(key = "top-songs-header") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text("Top songs", style = MaterialTheme.typography.titleMedium)
            Text(
                "${scope.range.label()} · by ${if (scope.metric == Metric.Plays) "plays" else "listen time"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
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
    onPlaySelected: (List<Long>) -> Unit,
    onPlayNextSelected: (List<Long>) -> Unit,
    onAddToQueueSelected: (List<Long>) -> Unit,
    onAddToPlaylistSelected: (List<Long>) -> Unit,
    onEditTagsSelected: (List<Long>) -> Unit,
) {
    if (selectedIds.isNotEmpty()) {
        val allSelected = allSongIds.isNotEmpty() && allSongIds.all { it in selectedIds }
        TopAppBar(
            title = { Text("${selectedIds.size} selected", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            navigationIcon = {
                IconButton(onClick = onClearSelection) {
                    Icon(Icons.Default.Close, contentDescription = "Clear selection")
                }
            },
            actions = {
                if (allSongIds.isNotEmpty()) {
                    IconButton(onClick = { onSelectAll(allSongIds) }) {
                        Icon(
                            imageVector = Icons.Default.SelectAll,
                            contentDescription = if (allSelected) "Deselect all" else "Select all",
                        )
                    }
                }
                IconButton(onClick = {
                    val ids = selectedIds.toList()
                    onClearSelection()
                    onPlaySelected(ids)
                }) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play")
                }
                IconButton(onClick = {
                    val ids = selectedIds.toList()
                    onClearSelection()
                    onPlayNextSelected(ids)
                }) {
                    Icon(Icons.Default.QueuePlayNext, contentDescription = "Play next")
                }
                IconButton(onClick = {
                    val ids = selectedIds.toList()
                    onClearSelection()
                    onAddToQueueSelected(ids)
                }) {
                    Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Add to queue")
                }
                IconButton(onClick = {
                    val ids = selectedIds.toList()
                    onClearSelection()
                    onAddToPlaylistSelected(ids)
                }) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to playlist")
                }
                IconButton(onClick = {
                    val ids = selectedIds.toList()
                    onClearSelection()
                    onEditTagsSelected(ids)
                }) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit tags")
                }
            },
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