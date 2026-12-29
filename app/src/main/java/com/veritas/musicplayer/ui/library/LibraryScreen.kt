package com.veritas.musicplayer.ui.library

import android.content.Intent
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.veritas.musicplayer.ui.components.GridFastScroller
import com.veritas.musicplayer.ui.components.ListFastScroller
import com.veritas.musicplayer.ui.components.LocatePlayingButton
import com.veritas.musicplayer.ui.components.fastScrollerLetter
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.library.AlbumRow
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.EntityRow
import com.veritas.musicplayer.library.FolderRow
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.ScanState
import com.veritas.musicplayer.library.ScanTrigger
import com.veritas.musicplayer.library.SongDetail
import com.veritas.musicplayer.library.SongFilter
import com.veritas.musicplayer.library.SongRow
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.QueuePosition
import com.veritas.musicplayer.settings.LibraryViewMode
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.settings.SortTab
import com.veritas.musicplayer.ui.components.CollageCoverThumbnail
import com.veritas.musicplayer.ui.components.MediaGridCard
import com.veritas.musicplayer.ui.components.SelectionBottomBar
import com.veritas.musicplayer.ui.components.SelectionTopBar
import com.veritas.musicplayer.ui.components.SongCoverThumbnail
import com.veritas.musicplayer.ui.components.SongInfoDialog
import com.veritas.musicplayer.ui.components.SongListTile
import com.veritas.musicplayer.ui.components.SortBottomSheet
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class LibraryTab(val title: String, val sortTab: SortTab) {
    SONGS("Songs", SortTab.SONGS),
    ALBUMS("Albums", SortTab.ALBUMS),
    ARTISTS("Artists", SortTab.ARTISTS),
    GENRES("Genres", SortTab.GENRES),
    FOLDERS("Folders", SortTab.FOLDERS),
}

enum class SelectionType {
    SONG,
    ALBUM,
    ARTIST,
    GENRE,
}

data class SelectionItem(
    val type: SelectionType,
    val id: Long,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    libraryRepository: LibraryRepository,
    playbackActions: PlaybackActions,
    settingsStore: SettingsStore,
    coverCache: CoverCache,
    hasStoragePermission: Boolean,
    initialTabIndex: Int = 0,
    onTabChanged: (Int) -> Unit = {},
    onOpenSearch: () -> Unit,
    onOpenAlbum: (Long) -> Unit,
    onOpenArtist: (Long) -> Unit,
    onOpenGenre: (Long) -> Unit,
    onOpenArtistByName: (String) -> Unit,
    onOpenScanFoldersSettings: () -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
    onEditTags: (List<Long>) -> Unit,
    onAddToPlaylist: (List<Long>) -> Unit,
    onSelectionActiveChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsOrNull by viewModel.settings.collectAsStateWithLifecycle()
    val scanState by viewModel.scanState.collectAsStateWithLifecycle()

    val pagerState = rememberPagerState(initialPage = initialTabIndex, pageCount = { LibraryTab.entries.size })
    val currentTab = LibraryTab.entries[pagerState.currentPage]
    androidx.compose.runtime.LaunchedEffect(pagerState.currentPage) {
        onTabChanged(pagerState.currentPage)
    }

    var showSortSheet by remember { mutableStateOf(false) }
    var dismissedUnreadableBanner by rememberSaveable { mutableStateOf(false) }
    val currentFolderPath by viewModel.currentFolderPath.collectAsStateWithLifecycle()
    val selectedItems by viewModel.selectedItems.collectAsStateWithLifecycle()
    var songInfoDetail by remember { mutableStateOf<SongDetail?>(null) }

    val selectionActive = selectedItems.isNotEmpty()
    LaunchedEffect(selectionActive) { onSelectionActiveChange(selectionActive) }
    DisposableEffect(Unit) { onDispose { onSelectionActiveChange(false) } }

    BackHandler(enabled = selectionActive) {
        viewModel.clearSelection()
    }

    fun toggleSelection(item: SelectionItem) = viewModel.toggleSelection(item)

    fun selectionOrder(item: SelectionItem): Int? {
        val idx = selectedItems.indexOf(item)
        return if (idx >= 0) idx + 1 else null
    }

    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val albums by viewModel.albums.collectAsStateWithLifecycle()
    val artists by viewModel.artists.collectAsStateWithLifecycle()
    val genres by viewModel.genres.collectAsStateWithLifecycle()
    val folderContents by viewModel.folderContents.collectAsStateWithLifecycle()
    val currentSongId by playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)

    BackHandler(enabled = !selectionActive && currentTab == LibraryTab.FOLDERS && currentFolderPath.isNotEmpty()) {
        viewModel.navigateUpFolder()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (selectionActive) {
                val currentTabSelectionItems = when (currentTab) {
                    LibraryTab.SONGS -> songs?.map { SelectionItem(SelectionType.SONG, it.id) }.orEmpty()
                    LibraryTab.ALBUMS -> albums?.map { SelectionItem(SelectionType.ALBUM, it.id) }.orEmpty()
                    LibraryTab.ARTISTS -> artists?.map { SelectionItem(SelectionType.ARTIST, it.id) }.orEmpty()
                    LibraryTab.GENRES -> genres?.map { SelectionItem(SelectionType.GENRE, it.id) }.orEmpty()
                    LibraryTab.FOLDERS -> folderContents?.songs?.map { SelectionItem(SelectionType.SONG, it.id) }.orEmpty()
                }
                val allTabSelected = currentTabSelectionItems.isNotEmpty() &&
                    currentTabSelectionItems.all { it in selectedItems }

                SelectionTopBar(
                    count = selectedItems.size,
                    allSelected = allTabSelected,
                    showSelectAll = currentTabSelectionItems.isNotEmpty(),
                    onClear = { viewModel.clearSelection() },
                    onSelectAll = { viewModel.selectAll(currentTabSelectionItems) },
                )
            } else {
            TopAppBar(
                title = { Text("Library") },
                actions = {
                    if (hasStoragePermission && settingsOrNull?.scanFolders?.isNotEmpty() == true) {
                        IconButton(
                            onClick = {
                                dismissedUnreadableBanner = false
                                viewModel.triggerScan(ScanTrigger.MANUAL)
                            },
                            enabled = scanState !is ScanState.Running,
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rescan library")
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = { showSortSheet = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort")
                    }
                },
            )
        }

        if (scanState is ScanState.Running) {
            val running = scanState as ScanState.Running
            if (running.totalCount > 0) {
                LinearProgressIndicator(
                    progress = { running.scannedCount.toFloat() / running.totalCount.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        val completedReport = (scanState as? ScanState.Completed)?.report
        if (completedReport != null &&
            completedReport.unreadableFolders.isNotEmpty() &&
            !dismissedUnreadableBanner
        ) {
            UnreadableFolderBanner(
                folders = completedReport.unreadableFolders,
                onDismiss = { dismissedUnreadableBanner = true },
            )
        }

        if (!hasStoragePermission) {
            PermissionPrompt(
                onGrantClick = {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        "package:${context.packageName}".toUri(),
                    )
                    context.startActivity(intent)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomContentPadding),
            )
            return@Column
        }

        val settings = settingsOrNull
        if (settings == null) {
            Box(modifier = Modifier.fillMaxSize())
            return@Column
        }

        val loadedSongs = songs
        if (settings.scanFolders.isEmpty() && loadedSongs != null && loadedSongs.isEmpty()) {
            EmptyScanFoldersPrompt(
                onUseMusicFolder = {
                    val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
                    scope.launch {
                        settingsStore.updateScanFolders(setOf(musicDir), settings.excludeFolders)
                        libraryRepository.scan(ScanTrigger.MANUAL)
                    }
                },
                onChooseFolders = onOpenScanFoldersSettings,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = bottomContentPadding),
            )
            return@Column
        }

        SecondaryTabRow(
            selectedTabIndex = pagerState.currentPage,
        ) {
            LibraryTab.entries.forEachIndexed { index, tab ->
                Tab(
                    selected = pagerState.currentPage == index,
                    onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                    text = {
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.weight(1f),
        ) { page ->
            when (LibraryTab.entries[page]) {
                LibraryTab.SONGS -> SongsTabContent(
                    songs = songs,
                    currentSongId = currentSongId,
                    sortField = (settings.tabSorts[SortTab.SONGS] ?: SortPreference.defaultFor(SortTab.SONGS)).field,
                    viewMode = settings.libraryViewMode,
                    columns = settings.gridColumnCount,
                    coverCache = coverCache,
                    selectionActive = selectionActive,
                    selectionOrder = { selectionOrder(SelectionItem(SelectionType.SONG, it)) },
                    onSongClick = { song ->
                        if (selectionActive) {
                            toggleSelection(SelectionItem(SelectionType.SONG, song.id))
                        } else {
                            val songIds = songs?.map { it.id }.orEmpty()
                            val index = songIds.indexOf(song.id).coerceAtLeast(0)
                            if (songIds.isNotEmpty()) {
                                scope.launch {
                                    playbackActions.play(
                                        songIds = songIds,
                                        startIndex = index,
                                        shuffle = false,
                                        sourceLabel = "Library",
                                    )
                                }
                            }
                        }
                    },
                    onSongLongClick = { song ->
                        toggleSelection(SelectionItem(SelectionType.SONG, song.id))
                    },
                    onGoToAlbum = onOpenAlbum,
                    onGoToArtist = onOpenArtistByName,
                    onShowInfo = { song ->
                        scope.launch { songInfoDetail = libraryRepository.song(song.id) }
                    },
                    onEditTags = { song -> onEditTags(listOf(song.id)) },
                    onAddToPlaylist = { song -> onAddToPlaylist(listOf(song.id)) },
                    onPlayNext = { song ->
                        scope.launch {
                            playbackActions.enqueue(listOf(song.id), QueuePosition.NEXT)
                            onShowMessage("Playing next")
                        }
                    },
                    onAddToQueue = { song ->
                        scope.launch {
                            playbackActions.enqueue(listOf(song.id), QueuePosition.END)
                            onShowMessage("Added to queue")
                        }
                    },
                    bottomPadding = bottomContentPadding,
                )

                LibraryTab.ALBUMS -> AlbumsTabContent(
                    albums = albums,
                    sortField = (settings.tabSorts[SortTab.ALBUMS] ?: SortPreference.defaultFor(SortTab.ALBUMS)).field,
                    viewMode = settings.libraryViewMode,
                    columns = settings.gridColumnCount,
                    coverCache = coverCache,
                    selectionOrder = { selectionOrder(SelectionItem(SelectionType.ALBUM, it)) },
                    onAlbumClick = { album ->
                        if (selectionActive) {
                            toggleSelection(SelectionItem(SelectionType.ALBUM, album.id))
                        } else {
                            onOpenAlbum(album.id)
                        }
                    },
                    onAlbumLongClick = { album ->
                        toggleSelection(SelectionItem(SelectionType.ALBUM, album.id))
                    },
                    bottomPadding = bottomContentPadding,
                )

                LibraryTab.ARTISTS -> EntitiesTabContent(
                    entities = artists,
                    prefix = "artist",
                    sortField = (settings.tabSorts[SortTab.ARTISTS] ?: SortPreference.defaultFor(SortTab.ARTISTS)).field,
                    viewMode = settings.libraryViewMode,
                    columns = settings.gridColumnCount,
                    coverCache = coverCache,
                    selectionOrder = { selectionOrder(SelectionItem(SelectionType.ARTIST, it)) },
                    onEntityClick = { entity ->
                        if (selectionActive) {
                            toggleSelection(SelectionItem(SelectionType.ARTIST, entity.id))
                        } else {
                            onOpenArtist(entity.id)
                        }
                    },
                    onEntityLongClick = { entity ->
                        toggleSelection(SelectionItem(SelectionType.ARTIST, entity.id))
                    },
                    bottomPadding = bottomContentPadding,
                )

                LibraryTab.GENRES -> EntitiesTabContent(
                    entities = genres,
                    prefix = "genre",
                    sortField = (settings.tabSorts[SortTab.GENRES] ?: SortPreference.defaultFor(SortTab.GENRES)).field,
                    viewMode = settings.libraryViewMode,
                    columns = settings.gridColumnCount,
                    coverCache = coverCache,
                    selectionOrder = { selectionOrder(SelectionItem(SelectionType.GENRE, it)) },
                    onEntityClick = { entity ->
                        if (selectionActive) {
                            toggleSelection(SelectionItem(SelectionType.GENRE, entity.id))
                        } else {
                            onOpenGenre(entity.id)
                        }
                    },
                    onEntityLongClick = { entity ->
                        toggleSelection(SelectionItem(SelectionType.GENRE, entity.id))
                    },
                    bottomPadding = bottomContentPadding,
                )

                LibraryTab.FOLDERS -> FoldersTabContent(
                    contents = folderContents,
                    currentSongId = currentSongId,
                    sortField = (settings.tabSorts[SortTab.FOLDERS] ?: SortPreference.defaultFor(SortTab.FOLDERS)).field,
                    viewMode = settings.libraryViewMode,
                    columns = settings.gridColumnCount,
                    coverCache = coverCache,
                    selectionActive = selectionActive,
                    selectionOrder = { selectionOrder(SelectionItem(SelectionType.SONG, it)) },
                    onFolderClick = { folder -> viewModel.setFolderPath(folder.path) },
                    onNavigateUp = { viewModel.navigateUpFolder() },
                    onSongClick = { song ->
                        if (selectionActive) {
                            toggleSelection(SelectionItem(SelectionType.SONG, song.id))
                        } else {
                            val folderSongs = folderContents?.songs.orEmpty()
                            val songIds = folderSongs.map { it.id }
                            val index = songIds.indexOf(song.id).coerceAtLeast(0)
                            val folderLabel = folderContents?.displayName?.ifBlank { "Folder" } ?: "Folder"
                            scope.launch {
                                playbackActions.play(
                                    songIds = songIds,
                                    startIndex = index,
                                    shuffle = false,
                                    sourceLabel = folderLabel,
                                )
                            }
                        }
                    },
                    onSongLongClick = { song ->
                        toggleSelection(SelectionItem(SelectionType.SONG, song.id))
                    },
                    onGoToAlbum = onOpenAlbum,
                    onGoToArtist = onOpenArtistByName,
                    onShowInfo = { song ->
                        scope.launch { songInfoDetail = libraryRepository.song(song.id) }
                    },
                    onEditTags = { song -> onEditTags(listOf(song.id)) },
                    onAddToPlaylist = { song -> onAddToPlaylist(listOf(song.id)) },
                    onPlayNext = { song ->
                        scope.launch {
                            playbackActions.enqueue(listOf(song.id), QueuePosition.NEXT)
                            onShowMessage("Playing next")
                        }
                    },
                    onAddToQueue = { song ->
                        scope.launch {
                            playbackActions.enqueue(listOf(song.id), QueuePosition.END)
                            onShowMessage("Added to queue")
                        }
                    },
                    bottomPadding = bottomContentPadding,
                )
            }
        }
        }

        if (selectionActive) {
            val allSongsSelected = selectedItems.all { it.type == SelectionType.SONG }
            val singleSongId = selectedItems.singleOrNull()?.takeIf { it.type == SelectionType.SONG }?.id
            SelectionBottomBar(
                canEditTags = allSongsSelected,
                canShowInfo = singleSongId != null,
                onPlayNext = {
                    val items = selectedItems.toList()
                    viewModel.clearSelection()
                    scope.launch {
                        val ids = resolveSelectedSongIds(items, libraryRepository)
                        if (ids.isNotEmpty()) {
                            playbackActions.enqueue(ids, QueuePosition.NEXT)
                            onShowMessage("Playing next (${ids.size})")
                        }
                    }
                },
                onAddToQueue = {
                    val items = selectedItems.toList()
                    viewModel.clearSelection()
                    scope.launch {
                        val ids = resolveSelectedSongIds(items, libraryRepository)
                        if (ids.isNotEmpty()) {
                            playbackActions.enqueue(ids, QueuePosition.END)
                            onShowMessage("Added ${ids.size} to queue")
                        }
                    }
                },
                onAddToPlaylist = {
                    val items = selectedItems.toList()
                    viewModel.clearSelection()
                    scope.launch {
                        val ids = resolveSelectedSongIds(items, libraryRepository)
                        if (ids.isNotEmpty()) onAddToPlaylist(ids)
                    }
                },
                onPlay = {
                    val items = selectedItems.toList()
                    viewModel.clearSelection()
                    scope.launch {
                        val ids = resolveSelectedSongIds(items, libraryRepository)
                        if (ids.isNotEmpty()) {
                            playbackActions.play(ids, startIndex = 0, shuffle = false, sourceLabel = "Selection")
                        }
                    }
                },
                onEditTags = {
                    val ids = selectedItems.map { it.id }
                    viewModel.clearSelection()
                    onEditTags(ids)
                },
                onShowInfo = {
                    val id = singleSongId
                    viewModel.clearSelection()
                    if (id != null) scope.launch { songInfoDetail = libraryRepository.song(id) }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    val settingsForSheet = settingsOrNull
    if (showSortSheet && settingsForSheet != null) {
        val tab = currentTab.sortTab
        val currentPref = settingsForSheet.tabSorts[tab] ?: SortPreference.defaultFor(tab)
        SortBottomSheet(
            tab = tab,
            current = currentPref,
            onSelect = { newPref ->
                scope.launch { settingsStore.updateTabSort(tab, newPref) }
            },
            onDismiss = { showSortSheet = false },
        )
    }

    songInfoDetail?.let { detail ->
        SongInfoDialog(
            detail = detail,
            onDismiss = { songInfoDetail = null },
        )
    }
}

@Composable
private fun SongsTabContent(
    songs: List<SongRow>?,
    currentSongId: Long?,
    sortField: SortField,
    viewMode: LibraryViewMode,
    columns: Int,
    coverCache: CoverCache,
    selectionActive: Boolean,
    selectionOrder: (Long) -> Int?,
    onSongClick: (SongRow) -> Unit,
    onSongLongClick: (SongRow) -> Unit,
    onGoToAlbum: (Long) -> Unit,
    onGoToArtist: (String) -> Unit,
    onShowInfo: (SongRow) -> Unit,
    onEditTags: (SongRow) -> Unit,
    onAddToPlaylist: (SongRow) -> Unit,
    onPlayNext: (SongRow) -> Unit,
    onAddToQueue: (SongRow) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    if (songs == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }
    if (songs.isEmpty()) {
        EmptyLibraryMessage("No songs found", Modifier.fillMaxSize())
        return
    }
    val currentSongIdx = remember(songs, currentSongId) {
        if (currentSongId == null) -1 else songs.indexOfFirst { it.id == currentSongId }
    }
    val bubbleForIndex: ((Int) -> String?)? = when (sortField) {
        SortField.TITLE, SortField.NAME -> { idx -> songs.getOrNull(idx)?.let { fastScrollerLetter(it.title) } }
        SortField.ARTIST -> { idx -> songs.getOrNull(idx)?.let { fastScrollerLetter(it.artistDisplay) } }
        SortField.ALBUM -> { idx -> songs.getOrNull(idx)?.let { fastScrollerLetter(it.albumTitle) } }
        else -> null
    }
    if (viewMode == LibraryViewMode.GRID) {
        val gridState = rememberLazyGridState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomPadding + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(songs, key = { it.id }) { song ->
                    val order = selectionOrder(song.id)
                    MediaGridCard(
                        title = song.title,
                        subtitle = song.artistDisplay,
                        selected = order != null,
                        selectionOrder = order,
                        isPlaying = currentSongId == song.id,
                        onClick = { onSongClick(song) },
                        onLongClick = { onSongLongClick(song) },
                        cover = {
                            SongCoverThumbnail(
                                songId = song.id,
                                path = song.path,
                                fallbackLabel = song.title,
                                coverCache = coverCache,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 10.dp,
                            )
                        },
                    )
                }
            }
            GridFastScroller(
                state = gridState,
                itemCount = songs.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 8.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
            LocatePlayingButton(
                gridState = gridState,
                targetIndex = currentSongIdx,
                bottomPadding = bottomPadding,
            )
        }
    } else {
        val listState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(songs, key = { it.id }) { song ->
                    val order = selectionOrder(song.id)
                    SongListTile(
                        song = song,
                        coverCache = coverCache,
                        selected = order != null,
                        selectionOrder = order,
                        isPlaying = currentSongId == song.id,
                        onClick = { onSongClick(song) },
                        onLongClick = { onSongLongClick(song) },
                        onGoToAlbum = song.albumId?.let { albumId -> { onGoToAlbum(albumId) } },
                        onGoToArtist = if (selectionActive) null else onGoToArtist,
                        onShowInfo = { onShowInfo(song) },
                        onEditTags = { onEditTags(song) },
                        onAddToPlaylist = { onAddToPlaylist(song) },
                        onPlayNext = { onPlayNext(song) },
                        onAddToQueue = { onAddToQueue(song) },
                    )
                }
            }
            ListFastScroller(
                state = listState,
                itemCount = songs.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 4.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
            LocatePlayingButton(
                listState = listState,
                targetIndex = currentSongIdx,
                bottomPadding = bottomPadding,
            )
        }
    }
}

@Composable
private fun AlbumsTabContent(
    albums: List<AlbumRow>?,
    sortField: SortField,
    viewMode: LibraryViewMode,
    columns: Int,
    coverCache: CoverCache,
    selectionOrder: (Long) -> Int?,
    onAlbumClick: (AlbumRow) -> Unit,
    onAlbumLongClick: (AlbumRow) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    if (albums == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }
    if (albums.isEmpty()) {
        EmptyLibraryMessage("No albums found", Modifier.fillMaxSize())
        return
    }
    val bubbleForIndex: ((Int) -> String?)? = when (sortField) {
        SortField.TITLE, SortField.NAME -> { idx -> albums.getOrNull(idx)?.let { fastScrollerLetter(it.title) } }
        SortField.ALBUM_ARTIST -> { idx -> albums.getOrNull(idx)?.let { fastScrollerLetter(it.albumArtist ?: it.title) } }
        else -> null
    }
    if (viewMode == LibraryViewMode.GRID) {
        val gridState = rememberLazyGridState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomPadding + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(albums, key = { it.id }) { album ->
                    val order = selectionOrder(album.id)
                    MediaGridCard(
                        title = album.title,
                        subtitle = songCountLabel(album.songCount),
                        selected = order != null,
                        selectionOrder = order,
                        onClick = { onAlbumClick(album) },
                        onLongClick = { onAlbumLongClick(album) },
                        cover = {
                            SongCoverThumbnail(
                                songId = album.representativeSongId,
                                path = album.representativeSongPath,
                                fallbackLabel = album.title,
                                coverCache = coverCache,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 10.dp,
                            )
                        },
                    )
                }
            }
            GridFastScroller(
                state = gridState,
                itemCount = albums.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 8.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
        }
    } else {
        val listState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(albums, key = { it.id }) { album ->
                    val order = selectionOrder(album.id)
                    EntityListRow(
                        title = album.title,
                        subtitle = buildString {
                            album.albumArtist?.let { append(it).append(" · ") }
                            append(songCountLabel(album.songCount))
                        },
                        selected = order != null,
                        selectionOrder = order,
                        onClick = { onAlbumClick(album) },
                        onLongClick = { onAlbumLongClick(album) },
                        cover = {
                            SongCoverThumbnail(
                                songId = album.representativeSongId,
                                path = album.representativeSongPath,
                                fallbackLabel = album.title,
                                coverCache = coverCache,
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 8.dp,
                            )
                        },
                    )
                }
            }
            ListFastScroller(
                state = listState,
                itemCount = albums.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 4.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
        }
    }
}

@Composable
private fun EntitiesTabContent(
    entities: List<EntityRow>?,
    prefix: String,
    sortField: SortField,
    viewMode: LibraryViewMode,
    columns: Int,
    coverCache: CoverCache,
    selectionOrder: (Long) -> Int?,
    onEntityClick: (EntityRow) -> Unit,
    onEntityLongClick: (EntityRow) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    if (entities == null) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }
    if (entities.isEmpty()) {
        EmptyLibraryMessage("Nothing here yet", Modifier.fillMaxSize())
        return
    }
    val bubbleForIndex: ((Int) -> String?)? = if (sortField == SortField.NAME || sortField == SortField.TITLE) {
        { idx -> entities.getOrNull(idx)?.let { fastScrollerLetter(it.name) } }
    } else {
        null
    }
    if (viewMode == LibraryViewMode.GRID) {
        val gridState = rememberLazyGridState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomPadding + 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(entities, key = { it.id }) { entity ->
                    val order = selectionOrder(entity.id)
                    MediaGridCard(
                        title = entity.name,
                        subtitle = songCountLabel(entity.songCount),
                        selected = order != null,
                        selectionOrder = order,
                        onClick = { onEntityClick(entity) },
                        onLongClick = { onEntityLongClick(entity) },
                        cover = {
                            CollageCoverThumbnail(
                                entityKey = "${prefix}_${entity.id}",
                                sampleSongs = entity.sampleSongs,
                                fallbackLabel = entity.name,
                                coverCache = coverCache,
                                modifier = Modifier.fillMaxSize(),
                                cornerRadius = 10.dp,
                            )
                        },
                    )
                }
            }
            GridFastScroller(
                state = gridState,
                itemCount = entities.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 8.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
        }
    } else {
        val listState = rememberLazyListState()
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 8.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(entities, key = { it.id }) { entity ->
                    val order = selectionOrder(entity.id)
                    EntityListRow(
                        title = entity.name,
                        subtitle = songCountLabel(entity.songCount),
                        selected = order != null,
                        selectionOrder = order,
                        onClick = { onEntityClick(entity) },
                        onLongClick = { onEntityLongClick(entity) },
                        cover = {
                            CollageCoverThumbnail(
                                entityKey = "${prefix}_${entity.id}",
                                sampleSongs = entity.sampleSongs,
                                fallbackLabel = entity.name,
                                coverCache = coverCache,
                                modifier = Modifier.size(48.dp),
                                cornerRadius = 8.dp,
                            )
                        },
                    )
                }
            }
            ListFastScroller(
                state = listState,
                itemCount = entities.size,
                bubbleTextForIndex = bubbleForIndex,
                topPadding = 4.dp,
                bottomPadding = bottomPadding + 8.dp,
            )
        }
    }
}

@Composable
private fun FoldersTabContent(
    contents: com.veritas.musicplayer.library.FolderContents?,
    currentSongId: Long?,
    sortField: SortField,
    viewMode: LibraryViewMode,
    columns: Int,
    coverCache: CoverCache,
    selectionActive: Boolean,
    selectionOrder: (Long) -> Int?,
    onFolderClick: (FolderRow) -> Unit,
    onNavigateUp: () -> Unit,
    onSongClick: (SongRow) -> Unit,
    onSongLongClick: (SongRow) -> Unit,
    onGoToAlbum: (Long) -> Unit,
    onGoToArtist: (String) -> Unit,
    onShowInfo: (SongRow) -> Unit,
    onEditTags: (SongRow) -> Unit,
    onAddToPlaylist: (SongRow) -> Unit,
    onPlayNext: (SongRow) -> Unit,
    onAddToQueue: (SongRow) -> Unit,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    if (contents == null || (contents.subfolders.isEmpty() && contents.songs.isEmpty())) {
        EmptyLibraryMessage("No folders found", Modifier.fillMaxSize())
        return
    }

    val folderCount = contents.subfolders.size
    val currentSongIdx = remember(contents.songs, currentSongId) {
        if (currentSongId == null) -1 else contents.songs.indexOfFirst { it.id == currentSongId }
    }
    val isNameSort = sortField == SortField.NAME || sortField == SortField.TITLE
    val folderBubble: ((Int) -> String?)? = if (isNameSort) {
        { idx ->
            if (idx < folderCount) {
                fastScrollerLetter(contents.subfolders.getOrNull(idx)?.name)
            } else {
                fastScrollerLetter(contents.songs.getOrNull(idx - folderCount)?.title)
            }
        }
    } else {
        null
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (contents.currentPath.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onNavigateUp)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Up",
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = contents.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (viewMode == LibraryViewMode.GRID && contents.songs.isEmpty()) {
            val gridState = rememberLazyGridState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = bottomPadding + 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(contents.subfolders, key = { it.path }) { folder ->
                        MediaGridCard(
                            title = folder.name,
                            subtitle = songCountLabel(folder.songCount),
                            selected = false,
                            selectionOrder = null,
                            onClick = { onFolderClick(folder) },
                            onLongClick = {},
                            cover = {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            modifier = Modifier.size(44.dp),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
                GridFastScroller(
                    state = gridState,
                    itemCount = contents.subfolders.size,
                    bubbleTextForIndex = folderBubble,
                    topPadding = 8.dp,
                    bottomPadding = bottomPadding + 8.dp,
                )
            }
        } else {
            val listState = rememberLazyListState()
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 4.dp, bottom = bottomPadding + 8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(contents.subfolders, key = { it.path }) { folder ->
                        EntityListRow(
                            title = folder.name,
                            subtitle = songCountLabel(folder.songCount),
                            selected = false,
                            selectionOrder = null,
                            onClick = { onFolderClick(folder) },
                            onLongClick = {},
                            cover = {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            },
                        )
                    }
                    items(contents.songs, key = { it.id }) { song ->
                        val order = selectionOrder(song.id)
                        SongListTile(
                            song = song,
                            coverCache = coverCache,
                            selected = order != null,
                            selectionOrder = order,
                            isPlaying = currentSongId == song.id,
                            onClick = { onSongClick(song) },
                            onLongClick = { onSongLongClick(song) },
                            onGoToAlbum = song.albumId?.let { albumId -> { onGoToAlbum(albumId) } },
                            onGoToArtist = if (selectionActive) null else onGoToArtist,
                            onShowInfo = { onShowInfo(song) },
                            onEditTags = { onEditTags(song) },
                            onAddToPlaylist = { onAddToPlaylist(song) },
                            onPlayNext = { onPlayNext(song) },
                            onAddToQueue = { onAddToQueue(song) },
                        )
                    }
                }
                ListFastScroller(
                    state = listState,
                    itemCount = contents.subfolders.size + contents.songs.size,
                    bubbleTextForIndex = folderBubble,
                    topPadding = 4.dp,
                    bottomPadding = bottomPadding + 8.dp,
                )
                LocatePlayingButton(
                    listState = listState,
                    targetIndex = if (currentSongIdx >= 0) folderCount + currentSongIdx else -1,
                    bottomPadding = bottomPadding,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EntityListRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    selectionOrder: Int?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    cover: @Composable () -> Unit,
) {
    val bg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.background
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            cover()
            if (selectionOrder != null) {
                com.veritas.musicplayer.ui.components.SelectionBadge(
                    order = selectionOrder,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PermissionPrompt(
    onGrantClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "All-files access required",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "To read and edit your music files, the app needs all-files access.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(onClick = onGrantClick) {
            Text("Open system settings")
        }
    }
}

@Composable
private fun EmptyScanFoldersPrompt(
    onUseMusicFolder: () -> Unit,
    onChooseFolders: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Where is your music?",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Choose folders to scan for audio files.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(onClick = onUseMusicFolder) {
            Text("Scan Music folder")
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onChooseFolders) {
            Text("Choose folders in Settings")
        }
    }
}

@Composable
private fun UnreadableFolderBanner(
    folders: List<String>,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Couldn't read folder ${folders.first()}, library unchanged",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) {
                Text("Dismiss")
            }
        }
    }
}

@Composable
private fun EmptyLibraryMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun songCountLabel(count: Int): String =
    if (count == 1) "1 song" else "$count songs"

private suspend fun resolveSelectedSongIds(
    items: List<SelectionItem>,
    libraryRepository: LibraryRepository,
): List<Long> {
    val result = mutableListOf<Long>()
    val defaultSort = SortPreference(SortField.TITLE, ascending = true)
    for (item in items) {
        when (item.type) {
            SelectionType.SONG -> result.add(item.id)
            SelectionType.ALBUM -> {
                val albumSongs = libraryRepository.songs(defaultSort, SongFilter.Album(item.id)).first()
                albumSongs.forEach { result.add(it.id) }
            }
            SelectionType.ARTIST -> {
                val artistSongs = libraryRepository.songs(defaultSort, SongFilter.Artist(item.id)).first()
                artistSongs.forEach { result.add(it.id) }
            }
            SelectionType.GENRE -> {
                val genreSongs = libraryRepository.songs(defaultSort, SongFilter.Genre(item.id)).first()
                genreSongs.forEach { result.add(it.id) }
            }
        }
    }
    return result
}
