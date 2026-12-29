package com.veritas.musicplayer.ui

import android.os.Environment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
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
import com.veritas.musicplayer.ui.components.SongCoverThumbnail
import com.veritas.musicplayer.ui.components.UndoController
import com.veritas.musicplayer.ui.library.AlbumDetailScreen
import com.veritas.musicplayer.ui.library.ArtistDetailScreen
import com.veritas.musicplayer.ui.library.GenreDetailScreen
import com.veritas.musicplayer.ui.library.LibraryScreen
import com.veritas.musicplayer.ui.library.LibraryViewModel
import com.veritas.musicplayer.ui.library.PlaylistDetailScreen
import com.veritas.musicplayer.ui.navigation.AlbumDetailRoute
import com.veritas.musicplayer.ui.navigation.ArtistDetailRoute
import com.veritas.musicplayer.ui.navigation.AudioFocusRoute
import com.veritas.musicplayer.ui.navigation.DiagnosticsRoute
import com.veritas.musicplayer.ui.navigation.FilesWithIssuesRoute
import com.veritas.musicplayer.ui.navigation.GenreDetailRoute
import com.veritas.musicplayer.ui.navigation.LibraryRoute
import com.veritas.musicplayer.ui.navigation.NowPlayingRoute
import com.veritas.musicplayer.ui.navigation.PlaylistDetailRoute
import com.veritas.musicplayer.ui.navigation.PlaylistsRoute
import com.veritas.musicplayer.ui.navigation.QueueRoute
import com.veritas.musicplayer.ui.navigation.ScanFoldersRoute
import com.veritas.musicplayer.ui.navigation.SearchRoute
import com.veritas.musicplayer.ui.navigation.SettingsRoute
import com.veritas.musicplayer.ui.navigation.SoundRoute
import com.veritas.musicplayer.ui.navigation.StatsRoute
import com.veritas.musicplayer.ui.navigation.TagEditorRoute
import com.veritas.musicplayer.ui.navigation.statsScopeFromRouteArgs
import com.veritas.musicplayer.ui.navigation.toRouteArgs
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

private fun TopDestination.toRoute(): Any = when (this) {
    TopDestination.LIBRARY -> LibraryRoute
    TopDestination.PLAYLISTS -> PlaylistsRoute
    TopDestination.STATS -> StatsRoute
    TopDestination.SETTINGS -> SettingsRoute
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
    val currentSongId by container.playbackActions.currentSongId.collectAsStateWithLifecycle(initialValue = null)
    val hasLoadedQueue by container.playbackActions.hasLoadedQueue.collectAsStateWithLifecycle(initialValue = false)
    val snackbarHostState = remember { SnackbarHostState() }
    val undoController = remember(snackbarHostState, scope) {
        UndoController(snackbarHostState = snackbarHostState, appScope = scope)
    }
    var libraryTabIndex by rememberSaveable { mutableIntStateOf(0) }

    var hasPermission by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    var didInitialScan by remember { mutableStateOf(false) }
    var lastPausedAtMs by remember { mutableLongStateOf(0L) }

    val exporter = remember(container) { Exporter(container.database) }
    val scheduledExporter = remember(container, exporter) {
        ScheduledExporter(exporter, container.settingsStore, container.diagnosticsLog)
    }
    val statsRepository: StatsRepository = remember(container) {
        RoomStatsRepository(
            dao = container.database.statsDao(),
            artistDao = container.database.artistDao(),
            genreDao = container.database.genreDao(),
        )
    }
    val soundRepository = remember(container) {
        SoundRepository(container.settingsStore, container.database.eqPresetDao())
    }
    val sleepState by container.sleepTimerHub.state.collectAsStateWithLifecycle()
    var addToPlaylistSongIds by remember { mutableStateOf<List<Long>?>(null) }
    var selectionBarActive by remember { mutableStateOf(false) }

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

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination
    var selectedTop by rememberSaveable { mutableStateOf(TopDestination.LIBRARY) }
    var tagEditorSessionId by rememberSaveable { mutableLongStateOf(0L) }

    LaunchedEffect(currentDest) {
        when {
            currentDest?.hasRoute<LibraryRoute>() == true -> selectedTop = TopDestination.LIBRARY
            currentDest?.hasRoute<PlaylistsRoute>() == true -> selectedTop = TopDestination.PLAYLISTS
            currentDest?.hasRoute<StatsRoute>() == true -> selectedTop = TopDestination.STATS
            currentDest?.hasRoute<SettingsRoute>() == true -> selectedTop = TopDestination.SETTINGS
        }
    }

    val showFirstRunWizard = settingsOrNull != null && !settings.firstRunCompleted

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun openTagEditor(ids: List<Long>) {
        val validIds = ids.distinct()
        if (validIds.isNotEmpty()) {
            tagEditorSessionId += 1L
            navController.navigate(TagEditorRoute(validIds, tagEditorSessionId))
        }
    }

    val openTagEditorForPath: (String) -> Unit = { path ->
        scope.launch {
            val id = container.database.songDao().getByPath(path)?.id
            if (id != null) openTagEditor(listOf(id)) else showMessage("Song not found in the library")
        }
    }

    val isNowPlaying = currentDest?.hasRoute<NowPlayingRoute>() == true
    val screenSupportsFloatingBar = !showFirstRunWizard && (
        currentDest == null ||
            currentDest.hasRoute<LibraryRoute>() ||
            currentDest.hasRoute<PlaylistsRoute>() ||
            currentDest.hasRoute<StatsRoute>() ||
            currentDest.hasRoute<SettingsRoute>() ||
            currentDest.hasRoute<AlbumDetailRoute>() ||
            currentDest.hasRoute<ArtistDetailRoute>() ||
            currentDest.hasRoute<GenreDetailRoute>() ||
            currentDest.hasRoute<PlaylistDetailRoute>()
        )
    val showFloatingBar = screenSupportsFloatingBar && !selectionBarActive

    fun openArtistByName(name: String, replaceCurrent: Boolean = false) {
        scope.launch {
            val targetKey = EntityResolver.normalizeKey(name)
            val artists = container.libraryRepository
                .artists(SortPreference(SortField.NAME, ascending = true))
                .first()
            val match = artists.firstOrNull { EntityResolver.normalizeKey(it.name) == targetKey }
            if (match != null) {
                if (replaceCurrent) {
                    navController.popBackStack()
                }
                navController.navigate(ArtistDetailRoute(match.id))
            } else {
                showMessage("Artist not found")
            }
        }
    }

    fun navigateToTopTab(dest: TopDestination) {
        if (dest == selectedTop) {
            val target = dest.toRoute()
            val isAtRoot = when (dest) {
                TopDestination.LIBRARY -> currentDest?.hasRoute<LibraryRoute>() == true
                TopDestination.PLAYLISTS -> currentDest?.hasRoute<PlaylistsRoute>() == true
                TopDestination.STATS -> currentDest?.hasRoute<StatsRoute>() == true
                TopDestination.SETTINGS -> currentDest?.hasRoute<SettingsRoute>() == true
            }
            if (!isAtRoot) {
                val popped = when (dest) {
                    TopDestination.LIBRARY -> navController.popBackStack<LibraryRoute>(inclusive = false)
                    TopDestination.PLAYLISTS -> navController.popBackStack<PlaylistsRoute>(inclusive = false)
                    TopDestination.STATS -> navController.popBackStack<StatsRoute>(inclusive = false)
                    TopDestination.SETTINGS -> navController.popBackStack<SettingsRoute>(inclusive = false)
                }
                if (!popped) {
                    navController.navigate(target) {
                        popUpTo(navController.graph.findStartDestination().id) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
            return
        }
        selectedTop = dest
        navController.navigate(dest.toRoute()) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val density = LocalDensity.current
    var measuredFloatingBarHeightPx by remember { mutableIntStateOf(0) }
    val bottomPadding: Dp = if (!screenSupportsFloatingBar) {
        0.dp
    } else if (measuredFloatingBarHeightPx > 0) {
        with(density) { measuredFloatingBarHeightPx.toDp() }
    } else {
        if (hasLoadedQueue) 156.dp else 88.dp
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
            val topPad = if (isNowPlaying) 0.dp else innerPadding.calculateTopPadding()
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
                    .padding(top = topPad)
                    .consumeWindowInsets(PaddingValues(top = topPad)),
            ) {
                NavHost(
                    navController = navController,
                    startDestination = LibraryRoute,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    composable<LibraryRoute> {
                        LibraryScreen(
                            viewModel = libraryViewModel,
                            libraryRepository = container.libraryRepository,
                            playbackActions = container.playbackActions,
                            settingsStore = container.settingsStore,
                            coverCache = container.coverCache,
                            hasStoragePermission = hasPermission,
                            initialTabIndex = libraryTabIndex,
                            onTabChanged = { libraryTabIndex = it },
                            onOpenSearch = { navController.navigate(SearchRoute) },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onOpenGenre = { navController.navigate(GenreDetailRoute(it)) },
                            onOpenArtistByName = { openArtistByName(it) },
                            onOpenScanFoldersSettings = {
                                selectedTop = TopDestination.SETTINGS
                                navController.navigate(SettingsRoute) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                                navController.navigate(ScanFoldersRoute)
                            },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onSelectionActiveChange = { selectionBarActive = it },
                        )
                    }

                    composable<PlaylistsRoute> {
                        PlaylistsScreen(
                            playlistRepository = container.playlistRepository,
                            settings = settings,
                            settingsStore = container.settingsStore,
                            coverCache = container.coverCache,
                            onOpenPlaylist = { navController.navigate(PlaylistDetailRoute(it)) },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<StatsRoute> {
                        StatsScreen(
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
                            onArtistClick = { id, _, statsScope ->
                                val args = statsScope.toRouteArgs()
                                navController.navigate(
                                    ArtistDetailRoute(
                                        artistId = id,
                                        rangeKind = args.rangeKind,
                                        epochDay = args.epochDay,
                                        metric = args.metric,
                                        fromStats = true,
                                    ),
                                )
                            },
                            onGenreClick = { id, _, statsScope ->
                                val args = statsScope.toRouteArgs()
                                navController.navigate(
                                    GenreDetailRoute(
                                        genreId = id,
                                        rangeKind = args.rangeKind,
                                        epochDay = args.epochDay,
                                        metric = args.metric,
                                        fromStats = true,
                                    ),
                                )
                            },
                        )
                    }

                    composable<SettingsRoute> {
                        SettingsScreen(
                            settingsStore = container.settingsStore,
                            libraryRepository = container.libraryRepository,
                            onOpenScanFolders = { navController.navigate(ScanFoldersRoute) },
                            onOpenAudioFocus = { navController.navigate(AudioFocusRoute) },
                            onOpenFilesWithIssues = { navController.navigate(FilesWithIssuesRoute) },
                            onOpenDiagnostics = { navController.navigate(DiagnosticsRoute) },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                        )
                    }

                    composable<AlbumDetailRoute> { entry ->
                        val route = entry.toRoute<AlbumDetailRoute>()
                        AlbumDetailScreen(
                            albumId = route.albumId,
                            libraryRepository = container.libraryRepository,
                            playbackActions = container.playbackActions,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onOpenArtistByName = { openArtistByName(it) },
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                            onSelectionActiveChange = { selectionBarActive = it },
                        )
                    }

                    composable<ArtistDetailRoute> { entry ->
                        val route = entry.toRoute<ArtistDetailRoute>()
                        val statsScope = remember(route.rangeKind, route.epochDay, route.metric) {
                            statsScopeFromRouteArgs(route.rangeKind, route.epochDay, route.metric)
                        }
                        ArtistDetailScreen(
                            artistId = route.artistId,
                            statsScope = statsScope,
                            initialTopSongsExpanded = route.fromStats,
                            libraryRepository = container.libraryRepository,
                            statsRepository = statsRepository,
                            playbackActions = container.playbackActions,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtistByName = { openArtistByName(it) },
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                            onSelectionActiveChange = { selectionBarActive = it },
                        )
                    }

                    composable<GenreDetailRoute> { entry ->
                        val route = entry.toRoute<GenreDetailRoute>()
                        val statsScope = remember(route.rangeKind, route.epochDay, route.metric) {
                            statsScopeFromRouteArgs(route.rangeKind, route.epochDay, route.metric)
                        }
                        GenreDetailScreen(
                            genreId = route.genreId,
                            statsScope = statsScope,
                            initialTopSongsExpanded = route.fromStats,
                            libraryRepository = container.libraryRepository,
                            statsRepository = statsRepository,
                            playbackActions = container.playbackActions,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtistByName = { openArtistByName(it) },
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onShowMessage = ::showMessage,
                            bottomContentPadding = bottomPadding,
                            onSelectionActiveChange = { selectionBarActive = it },
                        )
                    }

                    composable<NowPlayingRoute> {
                        val playbackState by container.playbackActions.state.collectAsStateWithLifecycle()
                        NowPlayingScreen(
                            state = playbackState,
                            coverCache = container.coverCache,
                            onCollapse = { navController.popBackStack() },
                            onOpenQueue = { navController.navigate(QueueRoute) },
                            onOpenSound = { navController.navigate(SoundRoute) },
                            onOpenAlbum = { albumId ->
                                navController.popBackStack()
                                navController.navigate(AlbumDetailRoute(albumId))
                            },
                            onOpenArtistByName = { name ->
                                openArtistByName(name, replaceCurrent = true)
                            },
                            onTogglePlayPause = container.playbackActions::togglePlayPause,
                            onSeekTo = container.playbackActions::seekTo,
                            onSkipNext = container.playbackActions::skipToNext,
                            onSkipPrevious = container.playbackActions::skipToPrevious,
                            onToggleShuffle = container.playbackActions::toggleShuffle,
                            onCycleRepeat = container.playbackActions::cycleRepeatMode,
                            onSetSpeed = container.playbackActions::setPlaybackSpeed,
                            onShowMessage = ::showMessage,
                            onAddToPlaylist = {
                                (playbackState.currentSongId ?: currentSongId)?.let { addToPlaylistSongIds = listOf(it) }
                            },
                            onEditTags = {
                                (playbackState.currentSongId ?: currentSongId)?.let { openTagEditor(listOf(it)) }
                            },
                            sleepState = sleepState,
                            onSetSleepTimer = container.sleepTimerHub::set,
                        )
                    }

                    composable<QueueRoute> {
                        val playbackState by container.playbackActions.state.collectAsStateWithLifecycle()
                        QueueScreen(
                            state = playbackState,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onSelectIndex = container.playbackActions::seekToQueueIndex,
                            onMoveItem = { from, to ->
                                scope.launch { container.playbackActions.moveQueueItem(from, to) }
                            },
                            onRemoveItem = { index ->
                                scope.launch {
                                    val snapshot = container.playbackActions.removeQueueItemWithSnapshot(index) ?: return@launch
                                    undoController.showBatchedUndo(
                                        batchKey = "queue_remove",
                                        firstMessage = "Removed \"${snapshot.title}\"",
                                        batchedMessage = { count -> "Removed $count songs" },
                                        onUndoItem = {
                                            container.playbackActions.restoreRemovedQueueItem(snapshot)
                                        },
                                    )
                                }
                            },
                            onClearQueue = {
                                scope.launch {
                                    val snapshot = container.playbackActions.clearQueueWithSnapshot() ?: return@launch
                                    undoController.showUndo(
                                        message = "Cleared queue (${snapshot.count})",
                                        onUndo = {
                                            container.playbackActions.restoreClearedQueue(snapshot)
                                        },
                                    )
                                }
                            },
                            onSaveAsPlaylist = { addToPlaylistSongIds = playbackState.queue.map { it.songId } },
                        )
                    }

                    composable<SearchRoute> {
                        SearchScreen(
                            libraryRepository = container.libraryRepository,
                            playbackActions = container.playbackActions,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtist = { navController.navigate(ArtistDetailRoute(it)) },
                            onOpenGenre = { navController.navigate(GenreDetailRoute(it)) },
                            onOpenArtistByName = { openArtistByName(it) },
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onShowMessage = ::showMessage,
                        )
                    }

                    composable<ScanFoldersRoute> {
                        ScanFoldersScreen(
                            settingsStore = container.settingsStore,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<AudioFocusRoute> {
                        AudioFocusScreen(
                            settingsStore = container.settingsStore,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<FilesWithIssuesRoute> {
                        FilesWithIssuesScreen(
                            libraryRepository = container.libraryRepository,
                            onBack = { navController.popBackStack() },
                            onShowMessage = ::showMessage,
                            onEditByPath = openTagEditorForPath,
                        )
                    }

                    composable<DiagnosticsRoute> {
                        DiagnosticsScreen(
                            diagnosticsLog = container.diagnosticsLog,
                            onBack = { navController.popBackStack() },
                        )
                    }

                    composable<SoundRoute> {
                        val vm: SoundViewModel = viewModel(
                            factory = remember(soundRepository) { SoundViewModel.factory(soundRepository) },
                        )
                        val uiState by vm.uiState.collectAsStateWithLifecycle()
                        SoundScreen(
                            state = uiState,
                            onBack = { navController.popBackStack() },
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

                    composable<TagEditorRoute> { entry ->
                        val route = entry.toRoute<TagEditorRoute>()
                        val vm: TagEditorViewModel = viewModel(
                            key = "tag-editor-${route.sessionId}-${route.songIds.joinToString(",")}",
                            factory = TagEditorViewModel.factory(route.songIds, container),
                        )
                        TagEditorScreen(
                            viewModel = vm,
                            firstSongId = route.songIds.firstOrNull() ?: return@composable,
                            cover = { songId, path, modifier ->
                                SongCoverThumbnail(
                                    songId = songId,
                                    path = path,
                                    fallbackLabel = "Cover",
                                    coverCache = container.coverCache,
                                    modifier = modifier,
                                )
                            },
                            onClose = { navController.popBackStack() },
                        )
                    }

                    composable<PlaylistDetailRoute> { entry ->
                        val route = entry.toRoute<PlaylistDetailRoute>()
                        PlaylistDetailScreen(
                            playlistId = route.playlistId,
                            playlistRepository = container.playlistRepository,
                            libraryRepository = container.libraryRepository,
                            statsRepository = statsRepository,
                            settingsStore = container.settingsStore,
                            playbackActions = container.playbackActions,
                            coverCache = container.coverCache,
                            onBack = { navController.popBackStack() },
                            onOpenAlbum = { navController.navigate(AlbumDetailRoute(it)) },
                            onOpenArtistByName = { openArtistByName(it) },
                            onEditTags = ::openTagEditor,
                            onAddToPlaylist = { addToPlaylistSongIds = it },
                            onShowMessage = ::showMessage,
                            undoController = undoController,
                            appScope = scope,
                            bottomContentPadding = bottomPadding,
                        )
                    }
                }

                if (showFloatingBar) {
                    val navItems = remember {
                        TopDestination.entries.map { NavBarItem(it, it.label, it.icon) }
                    }
                    FloatingBottomBarHost(
                        navItems = navItems,
                        selected = selectedTop,
                        onSelectNav = ::navigateToTopTab,
                        playbackActions = container.playbackActions,
                        coverCache = container.coverCache,
                        onExpandNowPlaying = { navController.navigate(NowPlayingRoute) },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .onSizeChanged { measuredFloatingBarHeightPx = it.height }
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingBottomBarHost(
    navItems: List<NavBarItem<TopDestination>>,
    selected: TopDestination,
    onSelectNav: (TopDestination) -> Unit,
    playbackActions: com.veritas.musicplayer.playback.PlaybackActions,
    coverCache: com.veritas.musicplayer.library.CoverCache,
    onExpandNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playbackState by playbackActions.state.collectAsStateWithLifecycle()
    FloatingBottomContainer(
        navItems = navItems,
        selected = selected,
        onSelectNav = onSelectNav,
        playbackState = playbackState,
        coverCache = coverCache,
        onExpandNowPlaying = onExpandNowPlaying,
        onTogglePlayPause = playbackActions::togglePlayPause,
        onSkipNext = playbackActions::skipToNext,
        onSkipPrevious = playbackActions::skipToPrevious,
        modifier = modifier,
    )
}

@Composable
private fun MilestonePlaceholderScreen(
    title: String,
    subtitle: String,
    bottomContentPadding: Dp,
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
