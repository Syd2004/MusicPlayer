package com.veritas.musicplayer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Draws a transient vertical scroll indicator along the trailing edge of a [LazyColumn].
 */
fun Modifier.verticalScrollbar(
    state: LazyListState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
): Modifier = composed {
    val alpha = animatedScrollbarAlpha(state.isScrollInProgress)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    drawWithContent {
        drawContent()
        if (alpha <= 0f) return@drawWithContent
        val layoutInfo = state.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty() || layoutInfo.totalItemsCount == 0) return@drawWithContent
        if (!state.canScrollForward && !state.canScrollBackward) return@drawWithContent

        val topPx = topPadding.toPx()
        val bottomPx = bottomPadding.toPx()
        val viewportHeight = (size.height - topPx - bottomPx).coerceAtLeast(1f)
        val avgItemSize = visibleItems.sumOf { it.size }.toFloat() / visibleItems.size
        val totalContentHeight = avgItemSize * layoutInfo.totalItemsCount
        if (totalContentHeight <= viewportHeight) return@drawWithContent

        val firstItem = visibleItems.first()
        val scrollOffset = (firstItem.index * avgItemSize - firstItem.offset).coerceAtLeast(0f)
        val maxScrollOffset = (totalContentHeight - viewportHeight).coerceAtLeast(1f)
        val scrollFraction = (scrollOffset / maxScrollOffset).coerceIn(0f, 1f)

        drawScrollbarThumb(
            color = color,
            alpha = alpha,
            topPx = topPx,
            viewportHeight = viewportHeight,
            totalContentHeight = totalContentHeight,
            scrollFraction = scrollFraction,
        )
    }
}

/**
 * Draws a transient vertical scroll indicator along the trailing edge of a [LazyVerticalGrid].
 */
fun Modifier.verticalScrollbar(
    state: LazyGridState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
): Modifier = composed {
    val alpha = animatedScrollbarAlpha(state.isScrollInProgress)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    drawWithContent {
        drawContent()
        if (alpha <= 0f) return@drawWithContent
        val layoutInfo = state.layoutInfo
        val visibleItems = layoutInfo.visibleItemsInfo
        if (visibleItems.isEmpty() || layoutInfo.totalItemsCount == 0) return@drawWithContent
        if (!state.canScrollForward && !state.canScrollBackward) return@drawWithContent

        val topPx = topPadding.toPx()
        val bottomPx = bottomPadding.toPx()
        val viewportHeight = (size.height - topPx - bottomPx).coerceAtLeast(1f)

        val columns = ((visibleItems.maxOfOrNull { it.column } ?: 0) + 1).coerceAtLeast(1)
        val totalRows = (layoutInfo.totalItemsCount + columns - 1) / columns
        val rowGroups = visibleItems.groupBy { it.index / columns }
        val avgRowHeight = rowGroups.values
            .map { rowItems -> rowItems.maxOf { it.size.height } }
            .average()
            .toFloat()
            .coerceAtLeast(1f)
        val totalContentHeight = avgRowHeight * totalRows
        if (totalContentHeight <= viewportHeight) return@drawWithContent

        val firstItem = visibleItems.first()
        val firstRow = firstItem.index / columns
        val scrollOffset = (firstRow * avgRowHeight - firstItem.offset.y).coerceAtLeast(0f)
        val maxScrollOffset = (totalContentHeight - viewportHeight).coerceAtLeast(1f)
        val scrollFraction = (scrollOffset / maxScrollOffset).coerceIn(0f, 1f)

        drawScrollbarThumb(
            color = color,
            alpha = alpha,
            topPx = topPx,
            viewportHeight = viewportHeight,
            totalContentHeight = totalContentHeight,
            scrollFraction = scrollFraction,
        )
    }
}

/**
 * Draws a transient vertical scroll indicator along the trailing edge of a [ScrollState] container.
 */
fun Modifier.verticalScrollbar(
    state: ScrollState,
    topPadding: Dp = 0.dp,
    bottomPadding: Dp = 0.dp,
): Modifier = composed {
    val alpha = animatedScrollbarAlpha(state.isScrollInProgress)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    drawWithContent {
        drawContent()
        if (alpha <= 0f) return@drawWithContent
        val maxScroll = state.maxValue.toFloat()
        if (maxScroll <= 0f) return@drawWithContent

        val topPx = topPadding.toPx()
        val bottomPx = bottomPadding.toPx()
        val viewportHeight = (size.height - topPx - bottomPx).coerceAtLeast(1f)
        val totalContentHeight = viewportHeight + maxScroll
        val scrollFraction = (state.value.toFloat() / maxScroll).coerceIn(0f, 1f)

        drawScrollbarThumb(
            color = color,
            alpha = alpha,
            topPx = topPx,
            viewportHeight = viewportHeight,
            totalContentHeight = totalContentHeight,
            scrollFraction = scrollFraction,
        )
    }
}

@Composable
private fun animatedScrollbarAlpha(isScrolling: Boolean): Float {
    val alpha by animateFloatAsState(
        targetValue = if (isScrolling) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isScrolling) 120 else 500,
            delayMillis = if (isScrolling) 0 else 800,
        ),
        label = "scrollbarAlpha",
    )
    return alpha
}

private fun ContentDrawScope.drawScrollbarThumb(
    color: Color,
    alpha: Float,
    topPx: Float,
    viewportHeight: Float,
    totalContentHeight: Float,
    scrollFraction: Float,
) {
    val thumbWidth = 4.dp.toPx()
    val endMargin = 3.dp.toPx()
    val minThumbHeight = 28.dp.toPx()
    val thumbHeight = ((viewportHeight / totalContentHeight) * viewportHeight)
        .coerceIn(minThumbHeight, viewportHeight)
    val thumbTop = topPx + scrollFraction * (viewportHeight - thumbHeight)
    val corner = CornerRadius(thumbWidth / 2f, thumbWidth / 2f)

    drawRoundRect(
        color = color.copy(alpha = 0.55f * alpha),
        topLeft = Offset(x = size.width - thumbWidth - endMargin, y = thumbTop),
        size = Size(width = thumbWidth, height = thumbHeight),
        cornerRadius = corner,
    )
}
