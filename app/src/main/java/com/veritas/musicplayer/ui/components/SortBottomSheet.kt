package com.veritas.musicplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.settings.SortTab

@Composable
fun SortBottomSheet(
    tab: SortTab,
    current: SortPreference,
    onSelect: (SortPreference) -> Unit,
    onDismiss: () -> Unit,
) = SortBottomSheet(sortFieldsForTab(tab), current, onSelect, onDismiss)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SortBottomSheet(
    fields: List<SortField>,
    current: SortPreference,
    onSelect: (SortPreference) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Sort by",
                    style = MaterialTheme.typography.titleLarge,
                )
                FilterChip(
                    selected = true,
                    onClick = { onSelect(current.copy(ascending = !current.ascending)) },
                    label = { Text(if (current.ascending) "Ascending" else "Descending") },
                    leadingIcon = {
                        Icon(
                            imageVector = if (current.ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                            contentDescription = null,
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            fields.forEach { field ->
                val isSelected = current.field == field
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelect(current.copy(field = field))
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = sortFieldLabel(field),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

fun sortFieldsForTab(tab: SortTab): List<SortField> = when (tab) {
    SortTab.SONGS -> listOf(
        SortField.TITLE,
        SortField.ARTIST,
        SortField.ALBUM,
        SortField.YEAR,
        SortField.DURATION,
        SortField.TOTAL_LISTEN_TIME,
        SortField.DATE_CREATED,
        SortField.DATE_MODIFIED,
    )
    SortTab.ALBUMS -> listOf(
        SortField.TITLE,
        SortField.ALBUM_ARTIST,
        SortField.SONG_COUNT,
        SortField.DATE_CREATED,
        SortField.DATE_MODIFIED,
    )
    SortTab.ARTISTS, SortTab.GENRES, SortTab.FOLDERS, SortTab.PLAYLISTS -> listOf(
        SortField.NAME,
        SortField.SONG_COUNT,
        SortField.DATE_CREATED,
        SortField.DATE_MODIFIED,
    )

    SortTab.PLAYLISTS -> listOf(
        SortField.NAME,
        SortField.SONG_COUNT,
        SortField.DATE_CREATED,
        SortField.DATE_MODIFIED
    )
}

fun sortFieldLabel(field: SortField): String = when (field) {
    SortField.TITLE -> "Title"
    SortField.NAME -> "Name"
    SortField.ARTIST -> "Artist"
    SortField.ALBUM -> "Album"
    SortField.ALBUM_ARTIST -> "Album Artist"
    SortField.YEAR -> "Year"
    SortField.DURATION -> "Duration"
    SortField.TOTAL_LISTEN_TIME -> "Total Listen Time"
    SortField.SONG_COUNT -> "Number of Songs"
    SortField.DATE_CREATED -> "Date Created"
    SortField.DATE_MODIFIED -> "Date Modified"
    SortField.ORDER_ADDED -> "Order Added"
    SortField.PLAYLIST_ORDER -> "Playlist Order"
}
