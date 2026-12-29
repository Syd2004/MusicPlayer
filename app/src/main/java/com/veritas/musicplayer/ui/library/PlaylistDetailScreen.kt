package com.veritas.musicplayer.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.SongDetail
import com.veritas.musicplayer.library.playlist.PlaylistEntryRow
import com.veritas.musicplayer.library.playlist.PlaylistLogic
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.QueuePosition
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.formatListenTime
import com.veritas.musicplayer.ui.components.ListFastScroller
import com.veritas.musicplayer.ui.components.LocatePlayingButton
import com.veritas.musicplayer.ui.components.SongInfoDialog
import com.veritas.musicplayer.ui.components.SongListTile
import com.veritas.musicplayer.ui.components.SortBottomSheet
import com.veritas.musicplayer.ui.components.UndoController
import com.veritas.musicplayer.ui.components.fastScrollerLetter
import com.veritas.musicplayer.ui.components.formatDuration
import com.veritas.musicplayer.ui.playlists.PlaylistNameDialog
import com.veritas.musicplayer.ui.playlists.songsLabel
import com.veritas.musicplayer.ui.stats.Figure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private val PAGE_SORT_FIELDS = listOf(
    SortField.PLAYLIST_ORDER, SortField.ORDER_ADDED, SortField.TITLE, SortField.ARTIST,
    SortField.ALBUM, SortField.YEAR, SortField.DURATION, SortField.DATE_CREATED, SortField.DATE_MODIFIED,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistRepository: PlaylistRepository,
    libraryRepository: LibraryRepository,
    statsRepository: StatsRepository,
    settingsStore: SettingsStore,
    playbackActions: PlaybackActions,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onShowMessage: (String) -> Unit,
    undoController: UndoController,
    appScope: CoroutineScope,
    bottomContentPadding: Dp,
) {
    val scope = rememberCoroutineScope()
    val vm: PlaylistDetailViewModel = viewModel(
        key = "playlist-$playlistId",
        factory = remember(playlistId, playlistRepository, statsRepository, settingsStore) {
            PlaylistDetailViewModel.factory(playlistId, playlistRepository, statsRepository, settingsStore)
        },
    )
    val loaded by vm.uiState.collectAsStateWithLifecycle()
    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    val isFiltering = searchActive && searchQuery.isNotBlank()

    val sort = loaded?.sort ?: SortPreference(SortField.PLAYLIST_ORDER, ascending = true)
    val reorderable = sort.field == SortField.PLAYLIST_ORDER && sort.ascending && !isFiltering
    val d = loaded?.detail
    val allEntries = remember(d, sort) { d?.let { PlaylistLogic.sortEntries(it.entries, sort) }.orEmpty() }
    val entries = remember(allEntries, searchQuery, searchActive) {
        if (searchActive && searchQuery.isNotBlank()) PlaylistLogic.filterEntries(allEntries, searchQuery)
        else allEntries
    }
    val playlistTotals = loaded?.totals

    LaunchedEffect(searchActive) {
        if (searchActive) searchFocusRequester.requestFocus()
    }

    // The playlist was deleted from elsewhere: leave once. Our own delete sets `leaving` first.
    var leaving by remember { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded != null && loaded?.detail == null && !leaving) { leaving = true; onBack() }
    }

    var showSort by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var showDedupe by remember { mutableStateOf(false) }
    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }

    fun play(tappedItemId: Long?, shuffle: Boolean) {
        val plan = PlaylistLogic.playbackPlan(allEntries, tappedItemId)
        if (plan == null) {
            onShowMessage(if (tappedItemId != null) "File missing" else "No playable songs")
            return
        }
        scope.launch {
            playbackActions.play(plan.songIds, plan.startIndex, shuffle = shuffle, sourceLabel = d?.name ?: "Playlist")
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = {
                if (searchActive) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search playlist") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                    )
                } else {
                    Text(d?.name ?: "Playlist", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            },
            navigationIcon = {
                IconButton(onClick = {
                    if (searchActive) {
                        searchActive = false
                        searchQuery = ""
                    } else {
                        onBack()
                    }
                }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            },
            actions = {
                if (searchActive) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                } else {
                    IconButton(onClick = { searchActive = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Search playlist")
                    }
                    IconButton(onClick = { showSort = true }) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort") }
                    Box {
                        IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Playlist actions") }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { showMenu = false; showRename = true })
                            DropdownMenuItem(
                                text = { Text(if ((d?.duplicateCount ?: 0) > 0) "Remove duplicates (${d?.duplicateCount})" else "Remove duplicates") },
                                enabled = (d?.duplicateCount ?: 0) > 0,
                                onClick = { showMenu = false; showDedupe = true },
                            )
                            DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { showMenu = false; showDelete = true })
                        }
                    }
                }
            },
        )
        if (d == null) return@Column

        val listState = rememberLazyListState()
        val totalDurationMs = remember(d) {
            d.entries.filter { !it.isMissing }.sumOf { it.song.durationMs.coerceAtLeast(0L) }
        }
        val currentIdxInList = remember(entries, currentSongId) {
            if (currentSongId == null) -1
            else entries.indexOfFirst { it.song.id == currentSongId }
        }
        val headerOffset = if (isFiltering) 0 else 1
        val isNameSort = sort.field == SortField.TITLE || sort.field == SortField.ARTIST || sort.field == SortField.ALBUM
        val bubbleForIndex: ((Int) -> String?)? = if (isNameSort) {
            { idx ->
                val entryIdx = idx - headerOffset
                entries.getOrNull(entryIdx)?.let { entry ->
                    when (sort.field) {
                        SortField.ARTIST -> fastScrollerLetter(entry.song.artistDisplay)
                        SortField.ALBUM -> fastScrollerLetter(entry.song.albumTitle)
                        else -> fastScrollerLetter(entry.song.title)
                    }
                }
            }
        } else {
            null
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (!isFiltering) {
                    item(key = "header") {
                        DetailHeader(
                            artPath = d.entries.filter { !it.isMissing }.minByOrNull { it.position }?.song?.path,
                            title = d.name,
                            subtitle = buildString {
                                append(songsLabel(d.playableCount))
                                if (d.playableCount > 0) append(" · ").append(formatDuration(totalDurationMs))
                                if (d.missingCount > 0) append(" · ${d.missingCount} missing")
                            },
                            coverCache = coverCache,
                            onPlay = { play(null, shuffle = false) },
                            onShuffle = { play(null, shuffle = true) },
                            playEnabled = d.playableCount > 0,
                        )
                        playlistTotals?.let { totals ->
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                Figure("Total listen time", formatListenTime(totals.listenedMs))
                                Figure("Plays", totals.plays.toString())
                            }
                        }
                    }
                }
                if (entries.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            if (isFiltering) "No matching songs" else "This playlist is empty. Add songs from the Library.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
                itemsIndexed(entries, key = { _, e -> e.itemId }) { index, e ->
                    PlaylistEntryItem(
                        entry = e,
                        isPlaying = currentSongId == e.song.id,
                        canMoveUp = reorderable && index > 0,
                        canMoveDown = reorderable && index < entries.lastIndex,
                        showMove = reorderable,
                        coverCache = coverCache,
                        onClick = { play(e.itemId, shuffle = false) },
                        onMoveUp = { scope.launch { playlistRepository.move(playlistId, e.itemId, index - 1) } },
                        onMoveDown = { scope.launch { playlistRepository.move(playlistId, e.itemId, index + 1) } },
                        onRemove = {
                            appScope.launch {
                                val snapshot = playlistRepository.snapshotItems(playlistId)
                                playlistRepository.remove(playlistId, listOf(e.itemId))
                                undoController.showSnapshotBatchedUndo(
                                    batchKey = "playlist_remove_$playlistId",
                                    firstMessage = "Removed \"${e.song.title}\"",
                                    batchedMessage = { count -> "Removed $count songs" },
                                    onUndoFirstSnapshot = {
                                        playlistRepository.restoreItems(playlistId, snapshot)
                                    },
                                )
                            }
                        },
                        onGoToAlbum = e.song.albumId?.let { aid -> { onOpenAlbum(aid) } },
                        onGoToArtist = onOpenArtistByName,
                        onShowInfo = { scope.launch { songInfoDetail = libraryRepository.song(e.song.id) } },
                        onEditTags = { onEditTags(listOf(e.song.id)) },
                        onAddToPlaylist = { onAddToPlaylist(listOf(e.song.id)) },
                        onPlayNext = {
                            scope.launch {
                                playbackActions.enqueue(listOf(e.song.id), QueuePosition.NEXT)
                                onShowMessage("Playing next")
                            }
                        },
                        onAddToQueue = {
                            scope.launch {
                                playbackActions.enqueue(listOf(e.song.id), QueuePosition.END)
                                onShowMessage("Added to queue")
                            }
                        },
                    )
                }
            }
            ListFastScroller(
                state = listState,
                itemCount = entries.size + headerOffset,
                bubbleTextForIndex = bubbleForIndex,
                bottomPadding = bottomContentPadding + 16.dp,
            )
            LocatePlayingButton(
                listState = listState,
                targetIndex = if (currentIdxInList >= 0) currentIdxInList + headerOffset else -1,
                bottomPadding = bottomContentPadding,
            )
        }
    }

    if (showSort) {
        SortBottomSheet(
            fields = PAGE_SORT_FIELDS, current = sort,
            onSelect = { vm.setSort(it) },
            onDismiss = { showSort = false },
        )
    }
    if (showRename && d != null) {
        PlaylistNameDialog(
            title = "Rename playlist", confirmLabel = "Rename", initialName = d.name,
            onDismiss = { showRename = false },
            onSubmit = { playlistRepository.rename(playlistId, it) },
            onSaved = { showRename = false },
        )
    }
    if (showDedupe && d != null) {
        AlertDialog(
            onDismissRequest = { showDedupe = false },
            title = { Text("Remove duplicates?") },
            text = { Text("${d.duplicateCount} repeated entries will be removed. The first copy of each song stays.") },
            confirmButton = {
                TextButton(onClick = {
                    showDedupe = false
                    appScope.launch {
                        val snapshot = playlistRepository.snapshotItems(playlistId)
                        val n = playlistRepository.removeDuplicates(playlistId)
                        if (n > 0) {
                            undoController.showUndo(
                                message = "Removed $n duplicate ${if (n == 1) "entry" else "entries"}",
                                onUndo = {
                                    playlistRepository.restoreItems(playlistId, snapshot)
                                },
                            )
                        } else {
                            onShowMessage("No duplicates found")
                        }
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { showDedupe = false }) { Text("Cancel") } },
        )
    }
    if (showDelete && d != null) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete \"${d.name}\"?") },
            text = { Text("The songs stay in your library.") },
            confirmButton = {
                TextButton(onClick = {
                    showDelete = false
                    leaving = true
                    appScope.launch {
                        val snapshot = playlistRepository.snapshotPlaylist(playlistId)
                        playlistRepository.delete(playlistId)
                        onBack()
                        if (snapshot != null) {
                            undoController.showUndo(
                                message = "Deleted \"${snapshot.playlist.name}\"",
                                onUndo = {
                                    playlistRepository.restorePlaylist(snapshot)
                                },
                            )
                        }
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } },
        )
    }
    songInfoDetail?.let { SongInfoDialog(detail = it, onDismiss = { songInfoDetail = null }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistEntryItem(
    entry: PlaylistEntryRow,
    isPlaying: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    showMove: Boolean,
    coverCache: CoverCache,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (String) -> Unit,
    onShowInfo: () -> Unit,
    onEditTags: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
) {
    val currentOnRemove by rememberUpdatedState(onRemove)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            if (v == SwipeToDismissBoxValue.EndToStart) { currentOnRemove(); true } else false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            // Only draw while a swipe is in progress, and match SongListTile's outer padding
            if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.errorContainer),
                )
            }
        },
    ) {
        SongListTile(
            song = entry.song,
            coverCache = coverCache,
            selected = false,
            selectionOrder = null,
            isPlaying = isPlaying,
            missing = entry.isMissing,
            onClick = onClick,
            onLongClick = {},
            onGoToAlbum = onGoToAlbum,
            onGoToArtist = onGoToArtist,
            onShowInfo = onShowInfo,
            onEditTags = onEditTags,
            onAddToPlaylist = onAddToPlaylist,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            extraMenuItems = { close ->
                if (showMove) {
                    DropdownMenuItem(text = { Text("Move up") }, enabled = canMoveUp, onClick = { close(); onMoveUp() })
                    DropdownMenuItem(text = { Text("Move down") }, enabled = canMoveDown, onClick = { close(); onMoveDown() })
                }
                DropdownMenuItem(text = { Text("Remove from playlist") }, onClick = { close(); onRemove() })
            },
        )
    }
}