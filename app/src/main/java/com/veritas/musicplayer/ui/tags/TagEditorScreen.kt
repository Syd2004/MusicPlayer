package com.veritas.musicplayer.ui.tags

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.TagField

private fun TagField.label() = when (this) {
    TagField.Title -> "Title"
    TagField.Artist -> "Artist"
    TagField.Album -> "Album"
    TagField.AlbumArtist -> "Album artist"
    TagField.Genre -> "Genre"
    TagField.Year -> "Year"
    TagField.TrackNo -> "Track"
    TagField.DiscNo -> "Disc"
}

private fun FieldError.text() = when (this) {
    FieldError.BadYear -> "Use a four-digit year"
    FieldError.BadNumber -> "Use a whole number above 0"
}

/**
 * Full-screen tag editor (visual design 4.8). Hide the floating bar while this route is showing.
 *
 * [cover] draws the song's current cover for a single-song edit; pass your existing cover composable.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagEditorScreen(
    viewModel: TagEditorViewModel,
    cover: @Composable (songId: Long, path: String, modifier: Modifier) -> Unit,
    firstSongId: Long,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(state.phase) { if (state.phase == Phase.Done) onClose() }

    val dirty = state.phase == Phase.Editing && state.hasChanges
    BackHandler(enabled = state.phase == Phase.Saving || dirty) {
        if (state.phase == Phase.Editing) confirmDiscard = true // while saving, back does nothing
    }
    val requestClose = { if (dirty) confirmDiscard = true else onClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isBatch) "Edit ${state.songCount} songs" else "Edit tags") },
                navigationIcon = {
                    IconButton(onClick = requestClose, enabled = state.phase != Phase.Saving) {
                        Icon(Icons.Default.Close, contentDescription = "Close")
                    }
                },
                actions = {
                    if (state.phase == Phase.Editing) {
                        TextButton(onClick = viewModel::save, enabled = state.canSave) { Text("Save") }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (state.phase) {
                Phase.Loading, Phase.Done -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                Phase.NotFound -> Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("These songs are no longer in the library")
                    TextButton(onClick = onClose) { Text("Close") }
                }
                Phase.Saving -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator()
                    Text("Writing the file safely…")
                }
                Phase.Results -> ResultsList(state.results, onDone = onClose)
                Phase.Editing -> EditorBody(state, viewModel, cover, firstSongId)
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("Your edits have not been saved.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorBody(
    state: TagEditorUiState,
    vm: TagEditorViewModel,
    cover: @Composable (Long, String, Modifier) -> Unit,
    firstSongId: Long,
) {
    val form = state.form ?: return
    val errors = form.errors()

    val scrollState = rememberScrollState()
    Column(
        Modifier.fillMaxSize().imePadding().verticalScrollbar(scrollState).verticalScroll(scrollState).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.message?.let { msg ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(msg, color = MaterialTheme.colorScheme.error, modifier = Modifier.weight(1f))
                if (state.canReload) TextButton(onClick = vm::reload) { Text("Reload") }
            }
        }

        CoverSection(state, vm, cover, firstSongId)

        for (field in form.visibleFields) {
            when (field) {
                TagField.Title, TagField.Album, TagField.AlbumArtist -> FieldFor(field, form, errors, vm)
                TagField.Artist, TagField.Genre -> {
                    FieldFor(field, form, errors, vm)
                    val fs = form.fields.getValue(field)
                    val keys = if (field == TagField.Artist) state.artistKeys else state.genreKeys
                    val chips = remember(fs.text, keys) { EntityTextTools.chips(fs.text, keys) }
                    if (chips.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            chips.forEach { SplitChip(it) }
                        }
                    }
                    if (state.focused == field && state.suggestions.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.suggestions.forEach { name ->
                                SuggestionChip(onClick = { vm.onSuggestion(field, name) }, label = { Text(name) })
                            }
                        }
                    }
                }
                else -> Unit // Year, Track and Disc share one row below
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val small = listOf(TagField.Year, TagField.TrackNo, TagField.DiscNo).filter { it in form.visibleFields }
            for (field in small) FieldFor(field, form, errors, vm, Modifier.weight(1f), number = true)
        }
    }
}

@Composable
private fun FieldFor(
    field: TagField,
    form: EditorForm,
    errors: Map<TagField, FieldError>,
    vm: TagEditorViewModel,
    modifier: Modifier = Modifier.fillMaxWidth(),
    number: Boolean = false,
) {
    TagTextField(
        label = field.label(),
        fs = form.fields.getValue(field),
        error = errors[field]?.text(),
        number = number,
        modifier = modifier,
        onText = { vm.onText(field, it) },
        onFocus = { vm.onFocus(field, it) },
        onToggleClear = { vm.onToggleClearAll(field) },
    )
}

@Composable
private fun TagTextField(
    label: String,
    fs: FieldState,
    error: String?,
    number: Boolean,
    modifier: Modifier,
    onText: (String) -> Unit,
    onFocus: (Boolean) -> Unit,
    onToggleClear: () -> Unit,
) {
    Column(modifier) {
        OutlinedTextField(
            value = fs.text,
            onValueChange = onText,
            label = { Text(label) },
            placeholder = if (fs.mixed && fs.text.isEmpty()) {
                { Text(if (fs.clearAll) "Will be cleared" else "Multiple values") }
            } else null,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (number) KeyboardType.Number else KeyboardType.Text,
                imeAction = ImeAction.Next,
            ),
            modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) },
        )
        if (fs.mixed) {
            TextButton(onClick = onToggleClear) { Text(if (fs.clearAll) "Undo clear" else "Clear for all") }
        }
    }
}

/** A new name gets text as well as a different color, so state is never shown by color alone. */
@Composable
private fun SplitChip(chip: EntityTextTools.Chip) {
    val colors = MaterialTheme.colorScheme
    val description = if (chip.isNew) "${chip.name}, new" else chip.name
    Surface(
        shape = RoundedCornerShape(50),
        color = if (chip.isNew) colors.tertiaryContainer else colors.secondaryContainer,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            if (chip.isNew) "${chip.name} · new" else chip.name,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (chip.isNew) colors.onTertiaryContainer else colors.onSecondaryContainer,
        )
    }
}

@Composable
private fun CoverSection(
    state: TagEditorUiState,
    vm: TagEditorViewModel,
    cover: @Composable (Long, String, Modifier) -> Unit,
    firstSongId: Long,
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            vm.onCoverPicked {
                context.contentResolver.openInputStream(uri)?.use { it.readNBytes(CoverPreparer.MAX_INPUT_BYTES + 1) }
            }
        }
    }
    val change = state.cover
    val frame = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp))

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            change is CoverChange.Replace -> {
                val bitmap = remember(change.bytes) {
                    BitmapFactory.decodeByteArray(change.bytes, 0, change.bytes.size)?.asImageBitmap()
                }
                if (bitmap != null) {
                    Image(bitmap, contentDescription = "New cover", contentScale = ContentScale.Crop, modifier = frame)
                } else {
                    Placeholder("New cover selected", frame)
                }
            }
            change == CoverChange.Remove -> Placeholder("Cover will be removed", frame)
            state.isBatch -> Placeholder("Covers unchanged for ${state.songCount} songs", frame)
            else -> cover(firstSongId, state.firstSongPath.orEmpty(), frame)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch("image/*") }) { Text("Change") }
            if (change == CoverChange.Keep) {
                TextButton(onClick = { vm.setCover(CoverChange.Remove) }) { Text("Remove") }
            } else {
                TextButton(onClick = { vm.setCover(CoverChange.Keep) }) { Text("Undo") }
            }
        }
        if (state.isBatch && change != CoverChange.Keep) {
            Text("Applies to all ${state.songCount} songs", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Placeholder(text: String, modifier: Modifier) {
    Box(
        modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) { Text(text) }
}

@Composable
private fun ResultsList(rows: List<ResultRow>, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        val failed = rows.count { !it.ok }
        Text(
            if (failed == 0) "All ${rows.size} songs saved" else "${rows.size - failed} saved, $failed not saved",
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        val listState = rememberLazyListState()
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).verticalScrollbar(listState),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(rows) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (row.ok) Icons.Default.CheckCircle else Icons.Default.Error,
                        contentDescription = null,
                        tint = if (row.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(row.title, maxLines = 1)
                        Text(row.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text("Done") }
    }
}
