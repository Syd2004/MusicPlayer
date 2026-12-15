package com.veritas.musicplayer.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.library.SongDetail

@Composable
fun SongInfoDialog(
    detail: SongDetail,
    onDismiss: () -> Unit,
) {
    val s = detail.song
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(s.title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                InfoLine("Artist", s.artistDisplay)
                s.albumTitle?.let { InfoLine("Album", it) }
                detail.genreDisplay?.let { InfoLine("Genre", it) }
                s.year?.let { InfoLine("Year", it.toString()) }
                s.trackNo?.let { InfoLine("Track", it.toString()) }
                InfoLine("Duration", formatDuration(s.durationMs))
                InfoLine("Format", detail.format.uppercase())
                InfoLine("Size", formatFileSize(detail.fileSize))
                InfoLine("Path", s.path)
                InfoLine("SONG_ID", s.uuid ?: "Missing")
                detail.rgTrackGainDb?.let { InfoLine("Track ReplayGain", "%.2f dB".format(it)) }
                detail.rgAlbumGainDb?.let { InfoLine("Album ReplayGain", "%.2f dB".format(it)) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
    )
}

@Composable
private fun InfoLine(label: String, value: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = value,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(6.dp))
}

private fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) "%.2f MB".format(mb) else "${bytes / 1024} KB"
}
