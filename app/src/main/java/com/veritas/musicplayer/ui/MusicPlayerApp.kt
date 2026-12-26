package com.veritas.musicplayer.ui

import android.os.Environment
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.veritas.musicplayer.AppContainer
import com.veritas.musicplayer.library.EntityResolver
import com.veritas.musicplayer.library.ScanTrigger
import com.veritas.musicplayer.library.export.Exporter
import com.veritas.musicplayer.library.export.ScheduledExporter
import com.veritas.musicplayer.playback.PlaybackEvent
import com.veritas.musicplayer.settings.AppSettings
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.sound.SoundRepository
import com.veritas.musicplayer.stats.RoomStatsRepository
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.ui.library.AlbumDetailScreen
import com.veritas.musicplayer.ui.library.ArtistDetailScreen
import com.veritas.musicplayer.ui.library.GenreDetailScreen
import com.veritas.musicplayer.ui.library.LibraryScreen
import com.veritas.musicplayer.ui.library.LibraryViewModel
import com.veritas.musicplayer.ui.library.PlaylistDetailScreen
import com.veritas.musicplayer.ui.onboarding.FirstRunWizardScreen
import com.veritas.musicplayer.ui.playback.FloatingBottomContainer
import com.veritas.musicplayer.ui.playback.NavBarItem
import com.veritas.musicplayer.ui.playback.NowPlayingScreen
import com.veritas.musicplayer.ui.playback.QueueScreen
import com.veritas.musicplayer.ui.playlists.AddToPlaylistSheet
import com.veritas.musicplayer.ui.playlists.PlaylistsScreen
import com.veritas.musicplayer.ui.search.SearchScreen
import com.veritas.musicplayer.ui.settings.AudioFocusScreen
import com.veritas.musicplayer.ui.settings.DiagnosticsScreen
import com.veritas.musicplayer.ui.settings.FilesWithIssuesScreen
import com.veritas.musicplayer.ui.settings.ScanFoldersScreen
import com.veritas.musicplayer.ui.settings.SettingsScreen
import com.veritas.musicplayer.ui.sound.SoundScreen
import com.veritas.musicplayer.ui.sound.SoundViewModel
import com.veritas.musicplayer.ui.stats.StatsScreen
import com.veritas.musicplayer.ui.stats.StatsViewModel
import com.veritas.musicplayer.ui.tags.TagEditorScreen
import com.veritas.musicplayer.ui.tags.TagEditorViewModel
import com.veritas.musicplayer.ui.theme.MusicPlayerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class TopDestination(val label: String, val icon: ImageVector) {
    LIBRARY("Library", Icons.Default.LibraryMusic),
    PLAYLISTS("Playlists", Icons.AutoMirrored.Filled.QueueMusic),
    STATS("Stats", Icons.Default.BarChart),
    SETTINGS("Settings", Icons.Default.Settings),
}

sealed interface AppRoute {
    data class AlbumDetail(val albumId: Long) : AppRoute
    data class ArtistDetail(val artistId: Long, val statsScope: StatsScope = StatsScope.Default) : AppRoute
    data class GenreDetail(val genreId: Long, val statsScope: StatsScope = StatsScope.Default) : AppRoute
    data object NowPlaying : AppRoute
    data object Queue : AppRoute
    data object Search : AppRoute
    data object ScanFolders : AppRoute
    data object AudioFocus : AppRoute
    data object FilesWithIssues : AppRoute
    data object Diagnostics : AppRoute
    data object Sound : AppRoute
    data class TagEditor(val songIds: List<Long>, val sessionId: Long) : AppRoute
    data class PlaylistDetail(val playlistId: Long) : AppRoute
}

@Composable
fun MusicPlayerApp(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val libraryViewModel: LibraryViewModel = viewModel(
        factory = remember(container) {
            LibraryViewModel.Factory(container.libraryRepository, container.settingsStore)
        },
    )
    val settingsOrNull by libraryViewModel.settings.collectAsStateWithLifecycle()
    val settings = settingsOrNull ?: AppSettings()
    val playbackState by container.playbackActions.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var libraryTabIndex by remember { mutableIntStateOf(0) }

    var hasPermission by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var didInitialScan by remember { mutableStateOf(false) }
    var lastPausedAtMs by remember { mutableLongStateOf(0L) }

    val exporter by lazy { Exporter(container.database) }
    val scheduledExporter by lazy { ScheduledExporter(exporter, container.settingsStore, container.diagnosticsLog) }
    val statsRepository: StatsRepository by lazy {
        RoomStatsRepository(
            dao = container.database.statsDao(),
            artistDao = container.database.artistDao(),
            genreDao = container.database.genreDao(),
        )
    }
    val soundRepository = SoundRepository(container.settingsStore, container.database.eqPresetDao())
    val sleepState by container.sleepTimerHub.state.collectAsStateWithLifecycle()
    var addToPlaylistSongIds by remember { mutableStateOf<List<Long>?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    val granted = Environment.isExternalStorageManager()
                    hasPermission = granted
                    if (granted && lastPausedAtMs > 0L && settings.scanFolders.isNotEmpty()) {
                        val awayMinutes = settings.rescanAfterAwayMinutes
                        val elapsedMs = System.currentTimeMillis() - lastPausedAtMs
                        if (awayMinutes > 0 && elapsedMs >= awayMinutes * 60_000L) {
                            scope.launch { container.libraryRepository.scan(ScanTrigger.RESUME) }
                        }
                    }
                    if (granted) {
                        scope.launch { scheduledExporter.runIfDue() }
                    }
                    lastPausedAtMs = 0L
                }
                Lifecycle.Event.ON_PAUSE -> {
                    lastPausedAtMs = System.currentTimeMillis()
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(hasPermission, settings.scanFolders, settings.firstRunCompleted) {
        if (settings.firstRunCompleted && hasPermission && !didInitialScan && settings.scanFolders.isNotEmpty()) {
            didInitialScan = true
            container.libraryRepository.scan(ScanTrigger.APP_OPEN)
            scheduledExporter.runIfDue()
        }
    }

    var didScheduledExport by remember { mutableStateOf(false) }
    LaunchedEffect(hasPermission, settings.firstRunCompleted) {
        if (settings.firstRunCompleted && hasPermission && !didScheduledExport) {
            didScheduledExport = true
            scheduledExporter.runIfDue()
        }
    }

    LaunchedEffect(container.playbackActions) {
        container.playbackActions.events.collect { event ->
            when (event) {
                PlaybackEvent.AudioFocusDenied -> {
                    snackbarHostState.showSnackbar("Another app is using audio")
                }
                is PlaybackEvent.TrackPlaybackError -> {
                    snackbarHostState.showSnackbar("Couldn't play ${event.title}, skipping to next")
                }
            }
        }
    }

    var currentTop by remember { mutableStateOf(TopDestination.LIBRARY) }
    val backStack = remember { mutableStateListOf<AppRoute>() }
    var tagEditorSessionId by remember { mutableLongStateOf(0L) }

    val showFirstRunWizard = settingsOrNull != null && !settings.firstRunCompleted
    val currentRoute = backStack.lastOrNull()

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun openTagEditor(ids: List<Long>) {
        val validIds = ids.distinct()
        if (validIds.isNotEmpty()) {
            tagEditorSessionId += 1L
            backStack.add(AppRoute.TagEditor(validIds, tagEditorSessionId))
        }
    }

    val openTagEditorForPath: (String) -> Unit = { path ->
        scope.launch {
            val id = container.database.songDao().getByPath(path)?.id
            if (id != null) openTagEditor(listOf(id)) else showMessage("Song not found in the library")
        }
    }
    val showFloatingBar = !showFirstRunWizard && (
            currentRoute == null || currentRoute is AppRoute.AlbumDetail || currentRoute is AppRoute.ArtistDetail ||
                    currentRoute is AppRoute.GenreDetail || currentRoute is AppRoute.PlaylistDetail
            )

    BackHandler(enabled = backStack.isNotEmpty() || currentTop != TopDestination.LIBRARY) {
        if (backStack.isNotEmpty()) {
            backStack.removeAt(backStack.lastIndex)
        } else if (currentTop != TopDestination.LIBRARY) {
            currentTop = TopDestination.LIBRARY
        }
    }

    fun openArtistByName(name: String) {
        scope.launch {
            val targetKey = EntityResolver.normalizeKey(name)
            val artists = container.libraryRepository
                .artists(SortPreference(SortField.NAME, ascending = true))
                .first()
            val match = artists.firstOrNull { EntityResolver.normalizeKey(it.name) == targetKey }
            if (match != null) {
                backStack.add(AppRoute.ArtistDetail(match.id))
            } else {
                showMessage("Artist not found")
            }
        }
    }

    val bottomPadding = when {
        !showFloatingBar -> 0.dp
        playbackState.hasLoadedQueue -> 156.dp
        else -> 88.dp
    }

    MusicPlayerTheme(
        themeMode = settings.themeMode,
        appFont = settings.fontChoice,
    ) {
        if (showFirstRunWizard) {
            FirstRunWizardScreen(
                settings = settings,
                settingsStore = container.settingsStore,
                onFinished = {
                    if (Environment.isExternalStorageManager() && settings.scanFolders.isNotEmpty()) {
                        didInitialScan = true
                        scope.launch { container.libraryRepository.scan(ScanTrigger.APP_OPEN) }
                    }
                },
            )
            return@MusicPlayerTheme
        }

        Scaffold(
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(bottom = if (showFloatingBar) bottomPadding else 8.dp),
                )
            },
            containerColor = MaterialTheme.colorScheme.background,
        ) { innerPadding ->
            val topPad = if (currentRoute is AppRoute.NowPlaying) 0.dp else innerPadding.calculateTopPadding()
            addToPlaylistSongIds?.let { ids ->
                AddToPlaylistSheet(
                    songIds = ids,
                    playlistRepository = container.playlistRepository,
                    onClose = { msg -> addToPlaylistSongIds = null; msg?.let(::showMessage) },
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad),
            ) {
                when (currentRoute) {
                    is AppRoute.AlbumDetail -> AlbumDetailScreen(
                        albumId = currentRoute.albumId,
                        libraryRepository = container.libraryRepository,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onOpenArtistByName = ::openArtistByName,
                        onEditTags = ::openTagEditor,
                        onAddToPlaylist = { addToPlaylistSongIds = it },
                        onShowMessage = ::showMessage,
                        bottomContentPadding = bottomPadding,
                    )

                    is AppRoute.ArtistDetail -> ArtistDetailScreen(
                        artistId = currentRoute.artistId,
                        statsScope = currentRoute.statsScope,
                        libraryRepository = container.libraryRepository,
                        statsRepository = statsRepository,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onOpenAlbum = { backStack.add(AppRoute.AlbumDetail(it)) },
                        onOpenArtistByName = ::openArtistByName,
                        onEditTags = ::openTagEditor,
                        onAddToPlaylist = { addToPlaylistSongIds = it },
                        onShowMessage = ::showMessage,
                        bottomContentPadding = bottomPadding,
                    )

                    is AppRoute.GenreDetail -> GenreDetailScreen(
                        genreId = currentRoute.genreId,
                        statsScope = currentRoute.statsScope,
                        libraryRepository = container.libraryRepository,
                        statsRepository = statsRepository,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onOpenAlbum = { backStack.add(AppRoute.AlbumDetail(it)) },
                        onOpenArtistByName = ::openArtistByName,
                        onEditTags = ::openTagEditor,
                        onAddToPlaylist = { addToPlaylistSongIds = it },
                        onShowMessage = ::showMessage,
                        bottomContentPadding = bottomPadding,
                    )

                    AppRoute.NowPlaying -> NowPlayingScreen(
                        state = playbackState,
                        coverCache = container.coverCache,
                        onCollapse = { backStack.removeAt(backStack.lastIndex) },
                        onOpenQueue = { backStack.add(AppRoute.Queue) },
                        onOpenSound = { backStack.add(AppRoute.Sound) },
                        onOpenAlbum = { albumId ->
                            backStack.removeAt(backStack.lastIndex)
                            backStack.add(AppRoute.AlbumDetail(albumId))
                        },
                        onOpenArtistByName = { name ->
                            backStack.removeAt(backStack.lastIndex)
                            openArtistByName(name)
                        },
                        onTogglePlayPause = container.playbackActions::togglePlayPause,
                        onSeekTo = container.playbackActions::seekTo,
                        onSkipNext = container.playbackActions::skipToNext,
                        onSkipPrevious = container.playbackActions::skipToPrevious,
                        onToggleShuffle = container.playbackActions::toggleShuffle,
                        onCycleRepeat = container.playbackActions::cycleRepeatMode,
                        onSetSpeed = container.playbackActions::setPlaybackSpeed,
                        onShowMessage = ::showMessage,
                        onEditTags = { playbackState.currentSongId?.let { openTagEditor(listOf(it)) } },
                        sleepState = sleepState,
                        onSetSleepTimer = container.sleepTimerHub::set
                    )

                    AppRoute.Queue -> QueueScreen(
                        state = playbackState,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onSelectIndex = container.playbackActions::seekToQueueIndex,
                        onMoveItem = { from, to ->
                            scope.launch { container.playbackActions.moveQueueItem(from, to) }
                        },
                        onRemoveItem = { index ->
                            scope.launch { container.playbackActions.removeQueueItem(index) }
                        },
                        onClearQueue = {
                            scope.launch { container.playbackActions.clearQueue() }
                        },
                        onSaveAsPlaylist = { addToPlaylistSongIds = playbackState.queue.map { it.songId } },
                    )

                    AppRoute.Search -> SearchScreen(
                        libraryRepository = container.libraryRepository,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onOpenAlbum = { backStack.add(AppRoute.AlbumDetail(it)) },
                        onOpenArtist = { backStack.add(AppRoute.ArtistDetail(it)) },
                        onOpenGenre = { backStack.add(AppRoute.GenreDetail(it)) },
                        onOpenArtistByName = ::openArtistByName,
                        onEditTags = ::openTagEditor,
                        onAddToPlaylist = { addToPlaylistSongIds = it },
                        onShowMessage = ::showMessage,
                    )

                    AppRoute.ScanFolders -> ScanFoldersScreen(
                        settingsStore = container.settingsStore,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )

                    AppRoute.AudioFocus -> AudioFocusScreen(
                        settingsStore = container.settingsStore,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )

                    AppRoute.FilesWithIssues -> FilesWithIssuesScreen(
                        libraryRepository = container.libraryRepository,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onShowMessage = ::showMessage,
                        onEditByPath = openTagEditorForPath,
                    )

                    AppRoute.Diagnostics -> DiagnosticsScreen(
                        diagnosticsLog = container.diagnosticsLog,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                    )

                    AppRoute.Sound -> {
                        val vm: SoundViewModel = viewModel(
                            factory = remember(soundRepository) { SoundViewModel.factory(soundRepository) },
                        )
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        SoundScreen(
                            state = uiState,
                            onBack = { backStack.removeAt(backStack.lastIndex) },
                            onEqEnabled = vm::setEqEnabled,
                            onPreamp = vm::setPreamp,
                            onBand = vm::setBand,
                            onApplyPreset = vm::applyPreset,
                            onReset = vm::resetEq,
                            onReplayGainMode = vm::setReplayGainMode,
                            onSavePreset = vm::savePreset,
                            onDeletePreset = vm::deletePreset,
                        )
                    }

                    is AppRoute.TagEditor -> {
                        val vm: TagEditorViewModel = viewModel(
                            key = "tag-editor-${currentRoute.sessionId}-${currentRoute.songIds.joinToString(",")}",
                            factory = TagEditorViewModel.factory(currentRoute.songIds, container),
                        )
                        TagEditorScreen(
                            viewModel = vm,
                            firstSongId = currentRoute.songIds.firstOrNull() ?: return@Box,
                            cover = { songId, path, modifier ->
                                com.veritas.musicplayer.ui.components.SongCoverThumbnail(
                                    songId = songId,
                                    path = path,
                                    fallbackLabel = "Cover",
                                    coverCache = container.coverCache,
                                    modifier = modifier,
                                )
                            },
                            onClose = { if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex) },
                        )
                    }

                    is AppRoute.PlaylistDetail -> PlaylistDetailScreen(
                        playlistId = currentRoute.playlistId,
                        playlistRepository = container.playlistRepository,
                        libraryRepository = container.libraryRepository,
                        statsRepository = statsRepository,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onBack = { backStack.removeAt(backStack.lastIndex) },
                        onOpenAlbum = { backStack.add(AppRoute.AlbumDetail(it)) },
                        onOpenArtistByName = ::openArtistByName,
                        onEditTags = ::openTagEditor,
                        onAddToPlaylist = { addToPlaylistSongIds = it },
                        onShowMessage = ::showMessage,
                        bottomContentPadding = bottomPadding,
                    )

                    null -> when (currentTop) {
                        TopDestination.LIBRARY -> LibraryScreen(
                            viewModel = libraryViewModel,
                            libraryRepository = container.libraryRepository,
                            playbackActions = container.playbackActions,
                            settingsStore = container.settingsStore,
                            coverCache = container.coverCache,
                            hasStoragePermission = hasPermission,
                            initialTabIndex = libraryTabIndex,
                            onTabChanged = { libraryTabIndex = it },
                            onOpenSearch = { backStack.add(AppRoute.Search) },
                            onOpenAlbum = { backStack.add(AppRoute.AlbumDetail(it)) },
                            onOpenArtist = { backStack.add(AppRoute.ArtistDetail(it)) },
                            onOpenGenre = { backStack.add(AppRoute.GenreDetail(it)) },
                            onOpenArtistByName = ::openArtistByName,
                            onOpenScanFoldersSettings = {
                                currentTop = TopDestination.SETTINGS
                                backStack.add(AppRoute.ScanFolders)
                            },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                        )

                        TopDestination.PLAYLISTS -> PlaylistsScreen(
                            playlistRepository = container.playlistRepository,
                            settings = settings,
                            settingsStore = container.settingsStore,
                            coverCache = container.coverCache,
                            onOpenPlaylist = { backStack.add(AppRoute.PlaylistDetail(it)) },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                        )

                        TopDestination.STATS -> StatsScreen(
                            viewModel = viewModel(
                                factory = remember(statsRepository) {
                                    StatsViewModel.factory(statsRepository)
                                },
                            ),
                            coverCache = container.coverCache,
                            bottomContentPadding = bottomPadding,
                            onSongClick = { ids, index ->
                                scope.launch {
                                    container.playbackActions.play(
                                        songIds = ids,
                                        startIndex = index,
                                        sourceLabel = "Stats",
                                    )
                                }
                            },
                            onArtistClick = { id, _, scope -> backStack.add(AppRoute.ArtistDetail(id, scope)) },
                            onGenreClick = { id, _, scope -> backStack.add(AppRoute.GenreDetail(id, scope)) },
                        )

                        TopDestination.SETTINGS -> SettingsScreen(
                            settingsStore = container.settingsStore,
                            libraryRepository = container.libraryRepository,
                            onOpenScanFolders = { backStack.add(AppRoute.ScanFolders) },
                            onOpenAudioFocus = { backStack.add(AppRoute.AudioFocus) },
                            onOpenFilesWithIssues = { backStack.add(AppRoute.FilesWithIssues) },
                            onOpenDiagnostics = { backStack.add(AppRoute.Diagnostics) },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                        )
                    }
                }

                if (showFloatingBar) {
                    val navItems = remember {
                        TopDestination.entries.map { NavBarItem(it, it.label, it.icon) }
                    }
                    FloatingBottomContainer(
                        navItems = navItems,
                        selected = currentTop,
                        onSelectNav = { dest ->
                            backStack.clear()
                            currentTop = dest
                        },
                        playbackState = playbackState,
                        coverCache = container.coverCache,
                        onExpandNowPlaying = { backStack.add(AppRoute.NowPlaying) },
                        onTogglePlayPause = container.playbackActions::togglePlayPause,
                        onSkipNext = container.playbackActions::skipToNext,
                        onSkipPrevious = container.playbackActions::skipToPrevious,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MilestonePlaceholderScreen(
    title: String,
    subtitle: String,
    bottomContentPadding: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .padding(bottom = bottomContentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
