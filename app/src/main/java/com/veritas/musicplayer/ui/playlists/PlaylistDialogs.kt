package com.veritas.musicplayer.ui.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.common.NameRules
import com.veritas.musicplayer.library.playlist.AddResult
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.library.playlist.PlaylistRow
import com.veritas.musicplayer.library.playlist.PlaylistSaveResult
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import kotlinx.coroutines.launch

@Composable
fun PlaylistNameDialog(
    title: String,
    confirmLabel: String,
    initialName: String = "",
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> PlaylistSaveResult,
    onSaved: (name: String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                label = { Text("Name") },
                singleLine = true,
                isError = error != null,
                supportingText = { error?.let { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    scope.launch {
                        val result = onSubmit(name)
                        busy = false
                        if (result is PlaylistSaveResult.Saved) onSaved(NameRules.normalize(name))
                        else error = result.message()
                    }
                },
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") } },
    )
}

private fun PlaylistSaveResult.message(): String = when (this) {
    PlaylistSaveResult.NameEmpty -> "Enter a name"
    PlaylistSaveResult.NameTooLong -> "Use ${NameRules.MAX_LENGTH} characters or fewer"
    PlaylistSaveResult.NameTaken -> "A playlist with that name already exists"
    is PlaylistSaveResult.Saved -> ""
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(
    songIds: List<Long>,
    playlistRepository: PlaylistRepository,
    onClose: (message: String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val playlists by remember {
        playlistRepository.playlists(SortPreference(SortField.NAME, ascending = true))
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    var showNew by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = { onClose(null) }) {
        Column(Modifier.padding(bottom = 28.dp)) {
            Text(
                "Add to playlist",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            Row(
                Modifier.fillMaxWidth().clickable { showNew = true }.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("New playlist…", style = MaterialTheme.typography.bodyLarge)
            }
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(playlists, key = { it.id }) { p ->
                    Column(
                        Modifier.fillMaxWidth()
                            .clickable(enabled = !busy) {
                                busy = true
                                scope.launch {
                                    val r = playlistRepository.add(p.id, songIds)
                                    onClose(addedMessage(p.name, r))
                                }
                            }
                            .padding(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            playlistSubtitle(p),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    if (showNew) {
        PlaylistNameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onDismiss = { showNew = false },
            onSubmit = { playlistRepository.create(it, songIds) },
            onSaved = { name -> onClose("Created $name with ${songsLabel(songIds.size)}") },
        )
    }
}

private fun addedMessage(name: String, r: AddResult): String {
    val base = "Added ${songsLabel(r.added)} to $name"
    return if (r.alreadyPresent > 0) "$base (${r.alreadyPresent} already in the playlist)" else base
}

internal fun songsLabel(n: Int) = if (n == 1) "1 song" else "$n songs"

internal fun playlistSubtitle(p: PlaylistRow) = buildString {
    append(songsLabel(p.songCount))
    if (p.missingCount > 0) append(" · ${p.missingCount} missing")
}