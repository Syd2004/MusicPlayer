package com.veritas.musicplayer.ui.sound

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.settings.ReplayGainMode
import com.veritas.musicplayer.settings.SoundSettings
import com.veritas.musicplayer.sound.EqPreset
import com.veritas.musicplayer.sound.SavePresetResult
import com.veritas.musicplayer.sound.bandLabel
import com.veritas.musicplayer.sound.displayDb
import com.veritas.musicplayer.sound.spokenBand
import com.veritas.musicplayer.sound.spokenDb
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundScreen(
    state: SoundUiState?,
    onBack: () -> Unit,
    onEqEnabled: (Boolean) -> Unit,
    onPreamp: (Float) -> Unit,
    onBand: (Int, Float) -> Unit,
    onApplyPreset: (EqPreset) -> Unit,
    onReset: () -> Unit,
    onReplayGainMode: (ReplayGainMode) -> Unit,
    onSavePreset: suspend (String) -> SavePresetResult,
    onDeletePreset: (Long) -> Unit,
) {
    BackHandler(onBack = onBack)
    var showMenu by remember { mutableStateOf(false) }
    var showSave by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .verticalScrollbar(scrollState)
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            // Top bar
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text("Sound", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
            }
            if (state == null) return@Column

            val s = state.settings
            Spacer(Modifier.height(16.dp))

            // 1. Header: EQ switch, preset dropdown, save / delete / reset
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(checked = s.eqEnabled, onCheckedChange = onEqEnabled)
            }

            Spacer(Modifier.height(14.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { showMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(state.matching?.name ?: "Custom", maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f))
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        state.presets.forEach { p ->
                            DropdownMenuItem(
                                text = { Text(p.name) },
                                onClick = { showMenu = false; onApplyPreset(p) },
                            )
                        }
                    }
                }
                // Save only makes sense for a curve that isn't already a preset.
                IconButton(onClick = { showSave = true }, enabled = state.matching == null, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Save, contentDescription = "Save preset")
                }
                val deletable = state.matching?.takeIf { !it.builtIn }
                IconButton(onClick = { deletable?.id?.let(onDeletePreset) }, enabled = deletable != null, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete preset")
                }
                IconButton(onClick = onReset, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset equalizer")
                }
            }

            Spacer(Modifier.height(24.dp))

            // 2. Preamp
            Row(Modifier.fillMaxWidth()) {
                Text("Preamp", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(displayDb(s.preampDb), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Slider(
                value = s.preampDb,
                onValueChange = onPreamp,
                valueRange = -12f..12f,
                steps = 47,                                   // 0.5 dB
                enabled = s.eqEnabled,
                modifier = Modifier.semantics {
//                    contentDescription = "Preamp"
                    stateDescription = spokenDb(s.preampDb)
                },
            )

            Spacer(Modifier.height(16.dp))

            // 3. Ten vertical band sliders
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SoundSettings.BAND_FREQUENCIES_HZ.forEachIndexed { i, hz ->
                    val gain = s.bandGainsDb[i]
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(32.dp)) {
                        Text(String.format(Locale.US, "%+.0f", gain).takeIf { kotlin.math.abs(gain) >= 0.5f } ?: "0",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.height(200.dp).width(32.dp), contentAlignment = Alignment.Center) {
                            Slider(
                                value = gain,
                                onValueChange = { onBand(i, it) },
                                valueRange = -12f..12f,
                                steps = 470,
                                enabled = s.eqEnabled,
                                modifier = Modifier
                                    .vertical()
                                    .semantics {
//                                        contentDescription = "${bandLabel(hz)} band"
                                        stateDescription = spokenBand(hz, gain)
                                    },
                            )
                        }
                        Text(bandLabel(hz), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            Spacer(Modifier.height(30.dp))

            // 4. ReplayGain (crossfade row stays out until spike S4 passes)
            Text("ReplayGain", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            val modes = ReplayGainMode.entries
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = s.replayGainMode == m,
                        onClick = { onReplayGainMode(m) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                        label = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) },
                    )
                }
            }
        }
    }

    if (showSave) SavePresetDialog(onDismiss = { showSave = false }, onSave = onSavePreset)
}

/** Rotates a horizontal control into a vertical one: its length comes from the parent's height. */
private fun Modifier.vertical(): Modifier = this
    .graphicsLayer { rotationZ = 270f; transformOrigin = TransformOrigin(0f, 0f) }
    .layout { measurable, c ->
        val p = measurable.measure(Constraints(
            minWidth = c.minHeight, maxWidth = c.maxHeight,
            minHeight = c.minWidth, maxHeight = c.maxWidth,
        ))
        layout(p.height, p.width) { p.place(-p.width, 0) }
    }

@Composable
private fun SavePresetDialog(onDismiss: () -> Unit, onSave: suspend (String) -> SavePresetResult) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save preset") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                singleLine = true,
                label = { Text("Name") },
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
            )
        },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    when (onSave(name)) {
                        is SavePresetResult.Saved -> onDismiss()
                        SavePresetResult.NameEmpty -> error = "Enter a name"
                        SavePresetResult.NameTooLong -> error = "Use 40 characters or fewer"
                        SavePresetResult.NameTaken -> error = "A preset with that name already exists"
                    }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}