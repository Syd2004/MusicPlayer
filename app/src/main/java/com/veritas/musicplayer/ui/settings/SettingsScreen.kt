package com.veritas.musicplayer.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticEvent
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.library.FileIssue
import com.veritas.musicplayer.library.FileIssueType
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.ScanTrigger
import com.veritas.musicplayer.library.export.ExportSchedule
import com.veritas.musicplayer.library.export.ImportException
import com.veritas.musicplayer.library.export.ImportReport
import com.veritas.musicplayer.settings.AppFont
import com.veritas.musicplayer.settings.AppSettings
import com.veritas.musicplayer.settings.DuckableFocusAction
import com.veritas.musicplayer.settings.LibraryViewMode
import com.veritas.musicplayer.settings.PermanentFocusAction
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.ThemeMode
import com.veritas.musicplayer.settings.TransientFocusAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsStore: SettingsStore,
    libraryRepository: LibraryRepository,
    onOpenScanFolders: () -> Unit,
    onOpenAudioFocus: () -> Unit,
    onOpenFilesWithIssues: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: Dp,
) {
    val scope = rememberCoroutineScope()
    val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val issues by libraryRepository.fileIssues().collectAsStateWithLifecycle(initialValue = emptyList())
    val missingCount by libraryRepository.missingCount().collectAsStateWithLifecycle(initialValue = 0)

    var showRescanDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showColumnsDialog by remember { mutableStateOf(false) }
    var showFontDialog by remember { mutableStateOf(false) }
    var purgeConfirmListenCount by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    var importReport by remember { mutableStateOf<ImportReport?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        uri?.let {
            scope.launch {
                busy = true
                try {
                    val r = withContext(Dispatchers.IO) {
                        try {
                            val out = context.contentResolver.openOutputStream(uri, "wt")
                                ?: error("Couldn't open the file")
                            out.use { libraryRepository.export(it) }
                        } catch (e: Exception) {
                            // Best effort: don't leave a half-written file behind.
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                            throw e
                        }
                    }
                    onShowMessage("Exported ${r.listens} listens and ${r.playlists} playlists")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onShowMessage("Export failed: ${e.message ?: e.javaClass.simpleName}")
                } finally {
                    busy = false
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let {
            scope.launch {
                busy = true
                try {
                    importReport = withContext(Dispatchers.IO) {
                        val input = context.contentResolver.openInputStream(uri)
                            ?: throw ImportException("Couldn't open the file")
                        input.use { libraryRepository.import(it) }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ImportException) {
                    onShowMessage(e.message ?: "Import failed")      // bad format/version: nothing imported
                } catch (e: Exception) {
                    onShowMessage("Import failed: ${e.javaClass.simpleName}")
                } finally {
                    busy = false
                }
            }
        }
    }

    val exportFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val path = uri?.let(::resolveTreeUriToPath)
        if (path != null) {
            scope.launch { settingsStore.updateExportSettings(settings.scheduledExportEnabled, path) }
        }
    }

    val lastExportText = remember(settings.lastExportAtMs) {
        if (settings.lastExportAtMs <= 0L) "Never"
        else DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(settings.lastExportAtMs))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Settings") })

        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = bottomContentPadding + 16.dp),
        ) {
            item { SettingsGroupHeader("Library") }
            item {
                SettingsRow(
                    title = "Scan folders and excludes",
                    subtitle = "${settings.scanFolders.size} included, ${settings.excludeFolders.size} excluded",
                    onClick = onOpenScanFolders,
                )
            }
            item {
                SettingsRow(
                    title = "Rescan after being away",
                    subtitle = if (settings.rescanAfterAwayMinutes == 0) "Off" else "${settings.rescanAfterAwayMinutes} minutes",
                    onClick = { showRescanDialog = true },
                )
            }
            item {
                SettingsRow(
                    title = "Scan library now",
                    subtitle = "Check for new or updated files",
                    onClick = {
                        scope.launch {
                            val report = libraryRepository.scan(ScanTrigger.MANUAL)
                            onShowMessage("Scanned ${report.scannedFiles} files (${report.addedCount} added)")
                        }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Force full rescan",
                    subtitle = "Re-read tags and durations for all files",
                    onClick = {
                        scope.launch {
                            val report = libraryRepository.scan(ScanTrigger.MANUAL, forceRescan = true)
                            onShowMessage("Re-read ${report.scannedFiles} files")
                        }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Files with issues",
                    subtitle = if (issues.isEmpty()) "No issues found" else "${issues.size} files need attention",
                    onClick = onOpenFilesWithIssues,
                )
            }
            item {
                SettingsRow(
                    title = "Remove missing songs",
                    subtitle = if (missingCount == 0) "No missing songs" else "$missingCount missing songs in database",
                    onClick = {
                        if (missingCount == 0) {
                            onShowMessage("No missing songs to remove")
                        } else {
                            scope.launch {
                                purgeConfirmListenCount = libraryRepository.countMissingListens()
                            }
                        }
                    },
                )
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            item { SettingsGroupHeader("Playback") }
            item {
                SettingsRow(
                    title = "Audio focus and interruptions",
                    subtitle = "Permanent loss: ${settings.focus.onPermanentLoss.name.lowercase()}",
                    onClick = onOpenAudioFocus,
                )
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            item { SettingsGroupHeader("Appearance") }
            item {
                SettingsRow(
                    title = "Theme",
                    subtitle = when (settings.themeMode) {
                        ThemeMode.SYSTEM -> "Follow system"
                        ThemeMode.LIGHT -> "Light"
                        ThemeMode.DARK -> "Dark"
                    },
                    onClick = { showThemeDialog = true },
                )
            }
            item {
                SettingsRow(
                    title = "Library layout",
                    subtitle = if (settings.libraryViewMode == LibraryViewMode.GRID) "Card grid" else "Compact list",
                    onClick = {
                        val next = if (settings.libraryViewMode == LibraryViewMode.LIST) {
                            LibraryViewMode.GRID
                        } else {
                            LibraryViewMode.LIST
                        }
                        scope.launch { settingsStore.updateLibraryViewMode(next) }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Grid columns",
                    subtitle = "${settings.gridColumnCount} columns",
                    onClick = { showColumnsDialog = true },
                )
            }
            item {
                SettingsRow(
                    title = "Font",
                    subtitle = if (settings.fontChoice == AppFont.BARLOW_CONDENSED) "Barlow Condensed" else "System default",
                    onClick = { showFontDialog = true },
                )
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            item { SettingsGroupHeader("Data") }
            item {
                SettingsRow(
                    title = "Export now",
                    subtitle = if (busy) "Working…" else "Save a backup copy of listens, playlists and EQ presets",
                    onClick = { if (!busy) exportLauncher.launch(ExportSchedule.manualFileName(System.currentTimeMillis())) },
                )
            }
            item {
                SettingsRow(
                    title = "Import",
                    subtitle = "Scan your library first so songs can be matched",
                    onClick = { if (!busy) importLauncher.launch(arrayOf("*/*")) },
                )
            }
            item {
                SwitchRow(
                    title = "Scheduled export (every 7 days, keeps last 5)",
                    checked = settings.scheduledExportEnabled,
                    onCheckedChange = { enabled ->
                        scope.launch { settingsStore.updateExportSettings(enabled, settings.exportFolder) }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Export folder",
                    subtitle = (settings.exportFolder ?: "Not set. No backups are made until you choose a folder") +
                            "\nLast scheduled export: $lastExportText",
                    onClick = { exportFolderLauncher.launch(null) },
                )
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            item { SettingsGroupHeader("Diagnostics") }
            item {
                SettingsRow(
                    title = "Diagnostics log",
                    subtitle = "View and share recent app events",
                    onClick = onOpenDiagnostics,
                )
            }
        }
    }

    if (showRescanDialog) {
        val options = listOf(0, 15, 30, 60)
        SingleChoiceDialog(
            title = "Rescan after being away",
            options = options.map { if (it == 0) "Off" else "$it minutes" },
            selectedIndex = options.indexOf(settings.rescanAfterAwayMinutes).coerceAtLeast(0),
            onSelect = { idx ->
                showRescanDialog = false
                scope.launch { settingsStore.updateRescanAfterAwayMinutes(options[idx]) }
            },
            onDismiss = { showRescanDialog = false },
        )
    }

    if (showThemeDialog) {
        val modes = ThemeMode.entries
        SingleChoiceDialog(
            title = "Theme",
            options = listOf("Follow system", "Light", "Dark"),
            selectedIndex = modes.indexOf(settings.themeMode),
            onSelect = { idx ->
                showThemeDialog = false
                scope.launch { settingsStore.updateThemeMode(modes[idx]) }
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    if (showColumnsDialog) {
        val cols = listOf(2, 3, 4)
        SingleChoiceDialog(
            title = "Grid columns",
            options = cols.map { "$it columns" },
            selectedIndex = cols.indexOf(settings.gridColumnCount).coerceAtLeast(1),
            onSelect = { idx ->
                showColumnsDialog = false
                scope.launch { settingsStore.updateGridColumnCount(cols[idx]) }
            },
            onDismiss = { showColumnsDialog = false },
        )
    }

    if (showFontDialog) {
        val fonts = AppFont.entries
        SingleChoiceDialog(
            title = "Font",
            options = listOf("Barlow Condensed", "System default"),
            selectedIndex = fonts.indexOf(settings.fontChoice),
            onSelect = { idx ->
                showFontDialog = false
                scope.launch { settingsStore.updateFontChoice(fonts[idx]) }
            },
            onDismiss = { showFontDialog = false },
        )
    }

    purgeConfirmListenCount?.let { listenCount ->
        AlertDialog(
            onDismissRequest = { purgeConfirmListenCount = null },
            title = { Text("Remove missing songs?") },
            text = {
                Text(
                    "This will permanently delete $missingCount missing songs and $listenCount listen records.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        purgeConfirmListenCount = null
                        scope.launch {
                            val report = libraryRepository.purgeMissing()
                            onShowMessage("Removed ${report.deletedSongs} missing songs")
                        }
                    },
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { purgeConfirmListenCount = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    importReport?.let { r ->
        AlertDialog(
            onDismissRequest = { importReport = null },
            title = { Text("Import finished") },
            text = {
                Text(buildString {
                    append("Listens added: ${r.listensAdded}")
                    if (r.listensAlreadyPresent > 0) append(" (${r.listensAlreadyPresent} already present)")
                    append("\nPlaylists added: ${r.playlistsAdded}")
                    if (r.playlistsSkippedExisting > 0) append(" (${r.playlistsSkippedExisting} skipped, name exists)")
                    append("\nEQ presets added: ${r.presetsAdded}")
                    if (r.presetsSkippedExisting > 0) append(" (${r.presetsSkippedExisting} skipped, name exists)")
                    if (r.unmatchedSongs > 0) {
                        append("\n\n${r.unmatchedSongs} songs were not found in this library. ")
                        append("${r.listensSkippedUnmatched} listens and ${r.playlistItemsSkipped} playlist entries were skipped.")
                    }
                })
            },
            confirmButton = { TextButton(onClick = { importReport = null }) { Text("OK") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanFoldersScreen(
    settingsStore: SettingsStore,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    var addingExclude by remember { mutableStateOf<Boolean?>(null) }
    var manualPathInput by remember { mutableStateOf("") }

    val treeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        val path = uri?.let(::resolveTreeUriToPath)
        val isExclude = addingExclude ?: false
        addingExclude = null
        if (path != null) {
            scope.launch {
                if (isExclude) {
                    settingsStore.updateScanFolders(settings.scanFolders, settings.excludeFolders + path)
                } else {
                    settingsStore.updateScanFolders(settings.scanFolders + path, settings.excludeFolders)
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Scan folders") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )

        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = 24.dp),
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Included folders", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    IconButton(onClick = {
                        addingExclude = false
                        treeLauncher.launch(null)
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Add scan folder")
                    }
                }
            }
            if (settings.scanFolders.isEmpty()) {
                item {
                    Text(
                        text = "No folders selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(settings.scanFolders.toList().sorted(), key = { "inc_$it" }) { folder ->
                    FolderItemRow(
                        path = folder,
                        onDelete = {
                            scope.launch {
                                settingsStore.updateScanFolders(settings.scanFolders - folder, settings.excludeFolders)
                            }
                        },
                    )
                }
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Excluded folders", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    IconButton(onClick = {
                        addingExclude = true
                        treeLauncher.launch(null)
                    }) {
                        Icon(Icons.Default.Add, contentDescription = "Add excluded folder")
                    }
                }
            }
            if (settings.excludeFolders.isEmpty()) {
                item {
                    Text(
                        text = "No excluded folders",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            } else {
                items(settings.excludeFolders.toList().sorted(), key = { "exc_$it" }) { folder ->
                    FolderItemRow(
                        path = folder,
                        onDelete = {
                            scope.launch {
                                settingsStore.updateScanFolders(settings.scanFolders, settings.excludeFolders - folder)
                            }
                        },
                    )
                }
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
            item {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Add path manually", style = MaterialTheme.typography.titleSmall)
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = manualPathInput,
                        onValueChange = { manualPathInput = it },
                        placeholder = { Text("/storage/emulated/0/Music") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                val path = manualPathInput.trim()
                                if (path.isNotEmpty()) {
                                    manualPathInput = ""
                                    scope.launch {
                                        settingsStore.updateScanFolders(settings.scanFolders + path, settings.excludeFolders)
                                    }
                                }
                            },
                        ) {
                            Text("Include path")
                        }
                        TextButton(
                            onClick = {
                                val path = manualPathInput.trim()
                                if (path.isNotEmpty()) {
                                    manualPathInput = ""
                                    scope.launch {
                                        settingsStore.updateScanFolders(settings.scanFolders, settings.excludeFolders + path)
                                    }
                                }
                            },
                        ) {
                            Text("Exclude path")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioFocusScreen(
    settingsStore: SettingsStore,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val focus = settings.focus

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Audio focus") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                SettingsRow(
                    title = "Calls and alarms (transient loss)",
                    subtitle = focus.onTransientLoss.name.lowercase().replaceFirstChar { it.uppercase() },
                    onClick = {
                        val next = if (focus.onTransientLoss == TransientFocusAction.PAUSE) {
                            TransientFocusAction.IGNORE
                        } else {
                            TransientFocusAction.PAUSE
                        }
                        scope.launch { settingsStore.updateFocusSettings(focus.copy(onTransientLoss = next)) }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Navigation and notifications (duckable)",
                    subtitle = when (focus.onDuckableLoss) {
                        DuckableFocusAction.DUCK -> "Duck to ${focus.duckVolumePercent}%"
                        DuckableFocusAction.PAUSE -> "Pause"
                        DuckableFocusAction.IGNORE -> "Ignore"
                    },
                    onClick = {
                        val next = when (focus.onDuckableLoss) {
                            DuckableFocusAction.DUCK -> DuckableFocusAction.PAUSE
                            DuckableFocusAction.PAUSE -> DuckableFocusAction.IGNORE
                            DuckableFocusAction.IGNORE -> DuckableFocusAction.DUCK
                        }
                        scope.launch { settingsStore.updateFocusSettings(focus.copy(onDuckableLoss = next)) }
                    },
                )
            }
            item {
                SettingsRow(
                    title = "Other media apps (permanent loss)",
                    subtitle = focus.onPermanentLoss.name.lowercase().replaceFirstChar { it.uppercase() },
                    onClick = {
                        val next = if (focus.onPermanentLoss == PermanentFocusAction.IGNORE) {
                            PermanentFocusAction.PAUSE
                        } else {
                            PermanentFocusAction.IGNORE
                        }
                        scope.launch { settingsStore.updateFocusSettings(focus.copy(onPermanentLoss = next)) }
                    },
                )
            }
            item {
                SwitchRow(
                    title = "Resume after interruption",
                    checked = focus.resumeAfterInterruption,
                    onCheckedChange = {
                        scope.launch { settingsStore.updateFocusSettings(focus.copy(resumeAfterInterruption = it)) }
                    },
                )
            }
            item {
                SwitchRow(
                    title = "Pause when headphones unplugged",
                    checked = focus.pauseOnHeadphonesUnplugged,
                    onCheckedChange = {
                        scope.launch { settingsStore.updateFocusSettings(focus.copy(pauseOnHeadphonesUnplugged = it)) }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesWithIssuesScreen(
    libraryRepository: LibraryRepository,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    onEditByPath: (String) -> Unit,
) {
    val issues by libraryRepository.fileIssues().collectAsStateWithLifecycle(initialValue = emptyList())
    val noId = remember(issues) { issues.filter { it.type == FileIssueType.NO_SONG_ID } }
    val duplicates = remember(issues) { issues.filter { it.type == FileIssueType.DUPLICATE_SONG_ID } }
    val unreadable = remember(issues) { issues.filter { it.type == FileIssueType.UNREADABLE } }

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Files with issues") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )

        if (issues.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No issues found",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = 24.dp),
            ) {
                if (unreadable.isNotEmpty()) {
                    item { SettingsGroupHeader("Unreadable (${unreadable.size})") }
                    items(unreadable, key = { "unr_${it.path}" }) { issue ->
                        IssueRow(issue = issue, onClick = {})
                    }
                }
                if (duplicates.isNotEmpty()) {
                    item { SettingsGroupHeader("Duplicate SONG_ID (${duplicates.size})") }
                    items(duplicates, key = { "dup_${it.path}" }) { issue ->
                        IssueRow(issue = issue, onClick = { onEditByPath(issue.path) })
                    }
                }
                if (noId.isNotEmpty()) {
                    item { SettingsGroupHeader("No SONG_ID (${noId.size})") }
                    items(noId, key = { "noid_${it.path}" }) { issue ->
                        IssueRow(issue = issue, onClick = { onEditByPath(issue.path) })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    diagnosticsLog: DiagnosticsLog,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var selectedFilter by remember { mutableStateOf<DiagnosticCategory?>(null) }
    val allEvents = remember(diagnosticsLog) { diagnosticsLog.readEvents().reversed() }
    val filtered = remember(allEvents, selectedFilter) {
        if (selectedFilter == null) allEvents else allEvents.filter { it.category == selectedFilter }
    }

    val chips = listOf(
        null to "All",
        DiagnosticCategory.SCAN to "Scan",
        DiagnosticCategory.TAG_WRITE to "Tag write",
        DiagnosticCategory.STATS to "Stats",
        DiagnosticCategory.EXPORT to "Export",
        DiagnosticCategory.ERROR to "Errors",
    )

    Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Diagnostics") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            actions = {
                IconButton(onClick = {
                    val text = diagnosticsLog.exportText().ifBlank { "No diagnostic events recorded." }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Music Player Diagnostics")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share diagnostics log"))
                }) {
                    Icon(Icons.Default.Share, contentDescription = "Share diagnostics")
                }
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            chips.forEach { (cat, label) ->
                FilterChip(
                    selected = selectedFilter == cat,
                    onClick = { selectedFilter = cat },
                    label = { Text(label) },
                )
            }
        }

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No events logged",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = 24.dp),
            ) {
                items(filtered) { event ->
                    DiagnosticEventRow(event)
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FolderItemRow(
    path: String,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = path,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Remove folder")
        }
    }
}

@Composable
private fun IssueRow(
    issue: FileIssue,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = issue.type != FileIssueType.UNREADABLE, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = issue.fileName,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = issue.path,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = issue.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun DiagnosticEventRow(event: DiagnosticEvent) {
    val timeText = remember(event.timestampMs) {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault())
            .format(Instant.ofEpochMilli(event.timestampMs))
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Text(
            text = "$timeText · ${event.category.name}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = event.message,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SingleChoiceDialog(
    title: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEachIndexed { index, label ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = index == selectedIndex, onClick = { onSelect(index) })
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun resolveTreeUriToPath(uri: Uri): String? {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
    val parts = docId.split(":", limit = 2)
    val volume = parts.getOrNull(0) ?: return null
    val relative = parts.getOrNull(1).orEmpty()
    val base = if (volume.equals("primary", ignoreCase = true)) {
        Environment.getExternalStorageDirectory().absolutePath
    } else {
        "/storage/$volume"
    }
    return if (relative.isEmpty()) base else "$base/$relative"
}
