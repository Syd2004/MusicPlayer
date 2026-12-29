package com.veritas.musicplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun BoxScope.LocatePlayingButton(
    listState: LazyListState,
    targetIndex: Int,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val showButton by remember(listState, targetIndex) {
        derivedStateOf {
            if (targetIndex < 0) return@derivedStateOf false
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf false
            visible.none { it.index == targetIndex }
        }
    }

    AnimatedVisibility(
        visible = showButton,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = bottomPadding + 16.dp),
    ) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    listState.animateScrollToItem(targetIndex)
                }
            },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.MyLocation,
                contentDescription = "Scroll to playing song",
            )
        }
    }
}

@Composable
fun BoxScope.LocatePlayingButton(
    gridState: LazyGridState,
    targetIndex: Int,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val showButton by remember(gridState, targetIndex) {
        derivedStateOf {
            if (targetIndex < 0) return@derivedStateOf false
            val visible = gridState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf false
            visible.none { it.index == targetIndex }
        }
    }

    AnimatedVisibility(
        visible = showButton,
        enter = fadeIn() + scaleIn(),
        exit = fadeOut() + scaleOut(),
        modifier = modifier
            .align(Alignment.BottomEnd)
            .padding(end = 16.dp, bottom = bottomPadding + 16.dp),
    ) {
        SmallFloatingActionButton(
            onClick = {
                scope.launch {
                    gridState.animateScrollToItem(targetIndex)
                }
            },
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Icon(
                imageVector = Icons.Default.MyLocation,
                contentDescription = "Scroll to playing song",
            )
        }
    }
}
