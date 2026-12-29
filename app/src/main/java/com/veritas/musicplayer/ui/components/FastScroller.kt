package com.veritas.musicplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.library.EntityResolver
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Returns the uppercase initial used for the fast-scroller letter bubble, or `#` for non-letters.
 */
fun fastScrollerLetter(text: String?): String? {
    val key = text?.let(EntityResolver::sortKey).orEmpty()
    val first = key.firstOrNull() ?: return null
    return if (first.isLetter()) first.uppercaseChar().toString() else "#"
}

/**
 * Shared draggable fast-scroller overlay for both [LazyColumn] and [LazyVerticalGrid].
 */
@Composable
fun BoxScope.FastScroller(
    itemCount: Int,
    firstVisibleItemIndex: Int,
    isScrollInProgress: Boolean,
    canScroll: Boolean,
    onScrollToIndex: suspend (Int) -> Unit,
    bubbleTextForIndex: ((Int) -> String?)? = null,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    if (itemCount <= 1 || (!canScroll && !isScrollInProgress)) return

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val listFraction = (firstVisibleItemIndex.toFloat() / (itemCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
    val activeFraction = if (isDragging) dragFraction else listFraction
    val activeIndex = (activeFraction * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
    val bubbleText = if (isDragging && bubbleTextForIndex != null) bubbleTextForIndex(activeIndex) else null

    val thumbAlpha by animateFloatAsState(
        targetValue = if (isDragging || isScrollInProgress) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isDragging || isScrollInProgress) 100 else 500,
            delayMillis = if (isDragging || isScrollInProgress) 0 else 800,
        ),
        label = "fastScrollerAlpha",
    )

    val thumbHeightDp = 44.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
    val usableHeightPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
    val thumbOffsetY = (activeFraction * usableHeightPx).roundToInt()

    Box(
        modifier = modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .padding(top = topPadding, bottom = bottomPadding)
            .width(32.dp)
            .onSizeChanged { trackHeightPx = it.height }
            .pointerInput(itemCount, usableHeightPx) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        if (trackHeightPx <= 0) return@detectVerticalDragGestures
                        isDragging = true
                        val f = ((offset.y - thumbHeightPx / 2f) / usableHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        dragFraction = f
                        val target = (f * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        scope.launch { onScrollToIndex(target) }
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        if (trackHeightPx <= 0) return@detectVerticalDragGestures
                        val f = ((change.position.y - thumbHeightPx / 2f) / usableHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                        dragFraction = f
                        val target = (f * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        scope.launch { onScrollToIndex(target) }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                )
            },
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                .padding(end = 3.dp)
                .alpha(thumbAlpha)
                .width(if (isDragging) 8.dp else 5.dp)
                .size(width = if (isDragging) 8.dp else 5.dp, height = thumbHeightDp)
                .background(
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                    shape = RoundedCornerShape(4.dp),
                ),
        )

        AnimatedVisibility(
            visible = bubbleText != null,
            enter = fadeIn(tween(80)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(x = with(density) { (-44.dp).roundToPx() }, y = (thumbOffsetY - with(density) { 4.dp.roundToPx() }).coerceAtLeast(0)) },
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 4.dp,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = bubbleText.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun BoxScope.ListFastScroller(
    state: LazyListState,
    itemCount: Int,
    bubbleTextForIndex: ((Int) -> String?)? = null,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    FastScroller(
        itemCount = itemCount,
        firstVisibleItemIndex = state.firstVisibleItemIndex,
        isScrollInProgress = state.isScrollInProgress,
        canScroll = state.canScrollForward || state.canScrollBackward,
        onScrollToIndex = { state.scrollToItem(it) },
        bubbleTextForIndex = bubbleTextForIndex,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        modifier = modifier,
    )
}

@Composable
fun BoxScope.GridFastScroller(
    state: LazyGridState,
    itemCount: Int,
    bubbleTextForIndex: ((Int) -> String?)? = null,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    FastScroller(
        itemCount = itemCount,
        firstVisibleItemIndex = state.firstVisibleItemIndex,
        isScrollInProgress = state.isScrollInProgress,
        canScroll = state.canScrollForward || state.canScrollBackward,
        onScrollToIndex = { state.scrollToItem(it) },
        bubbleTextForIndex = bubbleTextForIndex,
        topPadding = topPadding,
        bottomPadding = bottomPadding,
        modifier = modifier,
    )
}
