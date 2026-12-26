package com.veritas.musicplayer.ui.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.playlist.PlaylistLogic
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.library.playlist.PlaylistRow
import com.veritas.musicplayer.settings.AppSettings
import com.veritas.musicplayer.settings.LibraryViewMode
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.settings.SortTab
import com.veritas.musicplayer.ui.components.CollageCoverThumbnail
import com.veritas.musicplayer.ui.components.MediaGridCard
import com.veritas.musicplayer.ui.components.SortBottomSheet
import com.veritas.musicplayer.ui.library.EntityListRow
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    playlistRepository: PlaylistRepository,
    settings: AppSettings,
    settingsStore: SettingsStore,
    coverCache: CoverCache,
    onOpenPlaylist: (Long) -> Unit,
    onShowMessage: (String) -> Unit,
    bottomContentPadding: Dp,
) {
    val scope = rememberCoroutineScope()
    val tab = SortTab.PLAYLISTS
    val sort = settings.tabSorts[tab] ?: SortPreference.defaultFor(tab)

    val rows by remember { playlistRepository.playlists(SortPreference(SortField.NAME, true)) }
        .collectAsStateWithLifecycle(initialValue = null)
    val sorted = remember(rows, sort) { rows?.let { PlaylistLogic.sortPlaylists(it, sort) } }

    var showSort by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Playlists") },
            actions = {
                IconButton(onClick = { showNew = true }) { Icon(Icons.Default.Add, contentDescription = "New playlist") }
                IconButton(onClick = { showSort = true }) { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Sort") }
            },
        )

        val list = sorted
        when {
            list == null -> Box(Modifier.fillMaxSize())
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(bottom = bottomContentPadding), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No playlists yet", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { showNew = true }) { Text("New playlist") }
                }
            }
            settings.libraryViewMode == LibraryViewMode.GRID -> {
                val gridState = rememberLazyGridState()
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(settings.gridColumnCount),
                    contentPadding = PaddingValues(8.dp, 8.dp, 8.dp, bottomContentPadding + 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxSize().verticalScrollbar(gridState, topPadding = 8.dp, bottomPadding = bottomContentPadding + 8.dp),
                ) {
                    items(list, key = { it.id }) { p ->
                        MediaGridCard(
                            title = p.name, subtitle = playlistSubtitle(p),
                            selected = false, selectionOrder = null,
                            onClick = { onOpenPlaylist(p.id) }, onLongClick = {},
                            cover = { PlaylistCover(p, coverCache, Modifier.fillMaxSize(), 10.dp) },
                        )
                    }
                }
            }
            else -> {
                val listState = rememberLazyListState()
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = 4.dp, bottom = bottomContentPadding + 8.dp),
                    modifier = Modifier.fillMaxSize().verticalScrollbar(listState, topPadding = 4.dp, bottomPadding = bottomContentPadding + 8.dp),
                ) {
                    items(list, key = { it.id }) { p ->
                        EntityListRow(
                            title = p.name, subtitle = playlistSubtitle(p),
                            selected = false, selectionOrder = null,
                            onClick = { onOpenPlaylist(p.id) }, onLongClick = {},
                            cover = { PlaylistCover(p, coverCache, Modifier.size(48.dp), 8.dp) },
                        )
                    }
                }
            }
        }
    }

    if (showSort) {
        SortBottomSheet(
            tab = tab, current = sort,
            onSelect = { scope.launch { settingsStore.updateTabSort(tab, it) } },
            onDismiss = { showSort = false },
        )
    }
    if (showNew) {
        PlaylistNameDialog(
            title = "New playlist", confirmLabel = "Create",
            onDismiss = { showNew = false },
            onSubmit = { playlistRepository.create(it) },
            onSaved = { showNew = false; onShowMessage("Created $it") },
        )
    }
}

@Composable
private fun PlaylistCover(p: PlaylistRow, coverCache: CoverCache, modifier: Modifier, corner: Dp) =
    CollageCoverThumbnail(
        entityKey = "playlist_${p.id}",
        sampleSongs = p.sampleSongs,
        fallbackLabel = p.name,
        coverCache = coverCache,
        modifier = modifier,
        cornerRadius = corner,
    )