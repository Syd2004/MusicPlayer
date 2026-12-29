package com.veritas.musicplayer.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.SongRow

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongListTile(
    song: SongRow,
    coverCache: CoverCache,
    selected: Boolean,
    selectionOrder: Int?,
    isPlaying: Boolean = false,
    showTrackNumber: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onGoToAlbum: (() -> Unit)? = null,
    onGoToArtist: ((String) -> Unit)? = null,
    onShowInfo: () -> Unit = {},
    onEditTags: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    missing: Boolean = false,
    extraMenuItems: @Composable ColumnScope.(close: () -> Unit) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var showArtistPicker by remember { mutableStateOf(false) }

    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.background
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showTrackNumber && song.trackNo != null) {
            Text(
                text = song.trackNo.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(26.dp),
            )
        }

        Box {
            SongCoverThumbnail(
                songId = song.id,
                path = song.path,
                fallbackLabel = song.title,
                coverCache = coverCache,
                modifier = Modifier.size(48.dp).alpha(if (missing) 0.5f else 1f),
                cornerRadius = 8.dp,
            )
            if (selectionOrder != null) {
                SelectionBadge(
                    order = selectionOrder,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(2.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isPlaying && !missing) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = "Playing",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isPlaying && !missing) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = when {
                        missing -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        isPlaying -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            if (missing) {
                Text(
                    text = "File missing",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                )
            } else {
                Text(
                    text = song.artistDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "Song actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                if (!missing && onGoToAlbum != null && song.albumId != null) {
                    DropdownMenuItem(
                        text = { Text("Go to album") },
                        onClick = {
                            menuExpanded = false
                            onGoToAlbum()
                        },
                    )
                }
                if (!missing && onGoToArtist != null && song.artistNames.isNotEmpty()) {
                    DropdownMenuItem(
                        text = { Text("Go to artist") },
                        onClick = {
                            menuExpanded = false
                            if (song.artistNames.size == 1) {
                                onGoToArtist(song.artistNames.first())
                            } else {
                                showArtistPicker = true
                            }
                        },
                    )
                }
                if (!missing && onPlayNext != null) {
                    DropdownMenuItem(
                        text = { Text("Play next") },
                        onClick = { menuExpanded = false; onPlayNext() },
                    )
                }
                if (!missing && onAddToQueue != null) {
                    DropdownMenuItem(
                        text = { Text("Add to queue") },
                        onClick = { menuExpanded = false; onAddToQueue() },
                    )
                }
                if (!missing && onAddToPlaylist != null) {
                    DropdownMenuItem(
                        text = { Text("Add to playlist") },
                        onClick = { menuExpanded = false; onAddToPlaylist() },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Song info") },
                    onClick = {
                        menuExpanded = false
                        onShowInfo()
                    },
                )
                if (!missing && onEditTags != null) {
                    DropdownMenuItem(
                        text = { Text("Edit tags") },
                        onClick = {
                            menuExpanded = false
                            onEditTags()
                        },
                    )
                }
                extraMenuItems { menuExpanded = false }
            }
        }
    }

    if (showArtistPicker && onGoToArtist != null) {
        AlertDialog(
            onDismissRequest = { showArtistPicker = false },
            title = { Text("Go to artist") },
            text = {
                Column {
                    song.artistNames.forEach { artistName ->
                        TextButton(
                            onClick = {
                                showArtistPicker = false
                                onGoToArtist(artistName)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = artistName,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showArtistPicker = false }) {
                    Text("Cancel")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGridCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    selectionOrder: Int?,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    cover: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.background
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(containerColor)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
        ) {
            cover()
            if (selectionOrder != null) {
                SelectionBadge(
                    order = selectionOrder,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = "Playing",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isPlaying) FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun SelectionBadge(
    order: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = order.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSeconds = ms / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
