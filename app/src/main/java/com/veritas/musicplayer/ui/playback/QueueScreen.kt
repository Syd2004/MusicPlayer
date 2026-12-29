package com.veritas.musicplayer.ui.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.playback.PlaybackUiState
import com.veritas.musicplayer.playback.QueueItemUi
import com.veritas.musicplayer.ui.components.ListFastScroller
import com.veritas.musicplayer.ui.components.LocatePlayingButton
import com.veritas.musicplayer.ui.components.SongCoverThumbnail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    state: PlaybackUiState,
    coverCache: CoverCache,
    onBack: () -> Unit,
    onSelectIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onSaveAsPlaylist: () -> Unit,
) {
    Scaffold(
        topBar = {
            val queueTitle = if (state.queue.isNotEmpty()) {
                val pos = (state.currentIndex + 1).coerceIn(1, state.queue.size)
                "Queue ($pos/${state.queue.size})"
            } else {
                "Queue (0)"
            }
            TopAppBar(
                title = { Text(queueTitle) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onSaveAsPlaylist,
                        enabled = state.queue.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = "Save as playlist",
                        )
                    }
                    IconButton(
                        onClick = onClearQueue,
                        enabled = state.queue.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear queue",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        if (state.queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Queue is empty",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val listState = rememberLazyListState(
                initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0),
            )
            var draggingEntryId by remember { mutableStateOf<String?>(null) }
            var draggingIndex by remember { mutableIntStateOf(-1) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .windowInsetsPadding(WindowInsets.navigationBars),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = state.queue,
                        key = { idx, item -> item.entryId.ifEmpty { "${idx}_${item.songId}" } },
                    ) { index, item ->
                        val itemKey = item.entryId.ifEmpty { "${index}_${item.songId}" }
                        val isDragging = draggingEntryId == itemKey

                        if (index == state.currentIndex + 1) {
                            Text(
                                text = "Up next",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                        QueueRowItem(
                            item = item,
                            canMoveUp = index > 0,
                            canMoveDown = index < state.queue.lastIndex,
                            isDragging = isDragging,
                            dragTranslationY = if (isDragging) dragOffsetY else 0f,
                            coverCache = coverCache,
                            onSelect = { onSelectIndex(index) },
                            onMoveUp = { onMoveItem(index, index - 1) },
                            onMoveDown = { onMoveItem(index, index + 1) },
                            onRemove = { onRemoveItem(index) },
                            onDragStart = {
                                draggingEntryId = itemKey
                                draggingIndex = index
                                dragOffsetY = 0f
                            },
                            onDragDelta = { deltaY ->
                                if (draggingEntryId != itemKey || draggingIndex < 0) return@QueueRowItem
                                dragOffsetY += deltaY
                                val visible = listState.layoutInfo.visibleItemsInfo
                                val rowHeightPx = (visible.firstOrNull { it.index == draggingIndex }?.size
                                    ?: visible.firstOrNull()?.size
                                    ?: 180).toFloat()
                                val threshold = rowHeightPx * 0.7f
                                if (dragOffsetY > threshold && draggingIndex < state.queue.lastIndex) {
                                    val next = draggingIndex + 1
                                    onMoveItem(draggingIndex, next)
                                    draggingIndex = next
                                    dragOffsetY -= rowHeightPx
                                } else if (dragOffsetY < -threshold && draggingIndex > 0) {
                                    val prev = draggingIndex - 1
                                    onMoveItem(draggingIndex, prev)
                                    draggingIndex = prev
                                    dragOffsetY += rowHeightPx
                                }
                            },
                            onDragEnd = {
                                draggingEntryId = null
                                draggingIndex = -1
                                dragOffsetY = 0f
                            },
                        )
                    }
                }
                ListFastScroller(
                    state = listState,
                    itemCount = state.queue.size,
                )
                LocatePlayingButton(
                    listState = listState,
                    targetIndex = if (state.currentIndex in state.queue.indices) state.currentIndex else -1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueRowItem(
    item: QueueItemUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    dragTranslationY: Float,
    coverCache: CoverCache,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onDragStart: () -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRemove()
                true
            } else {
                false
            }
        },
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        gesturesEnabled = !isDragging,
        modifier = Modifier
            .zIndex(if (isDragging) 1f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                shadowElevation = if (isDragging) 8f else 0f
            },
        backgroundContent = {
            if (dismissState.dismissDirection == SwipeToDismissBoxValue.EndToStart) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.errorContainer),
                )
            }
        },
    ) {
        val bgColor = if (item.isCurrent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bgColor)
                .clickable(onClick = onSelect)
                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
                .semantics {
                    contentDescription = if (item.isCurrent) {
                        "Currently playing: ${item.title} by ${item.artistDisplay}"
                    } else {
                        "${item.title} by ${item.artistDisplay}"
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { currentOnDragStart() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                currentOnDragDelta(dragAmount)
                            },
                            onDragEnd = { currentOnDragEnd() },
                            onDragCancel = { currentOnDragEnd() },
                        )
                    }
                    .semantics { contentDescription = "Drag to reorder" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.DragHandle,
                    contentDescription = null,
                    tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            if (item.isCurrent) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = "Current track",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            SongCoverThumbnail(
                songId = item.songId,
                path = item.path,
                fallbackLabel = item.title,
                coverCache = coverCache,
                modifier = Modifier.size(44.dp),
                cornerRadius = 8.dp,
            )

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (item.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (item.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.artistDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Queue item actions",
                        modifier = Modifier.size(20.dp),
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Move up") },
                        enabled = canMoveUp,
                        onClick = {
                            menuExpanded = false
                            onMoveUp()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Move down") },
                        enabled = canMoveDown,
                        onClick = {
                            menuExpanded = false
                            onMoveDown()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("Remove") },
                        onClick = {
                            menuExpanded = false
                            onRemove()
                        },
                    )
                }
            }
        }
    }
}
