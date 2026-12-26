package com.veritas.musicplayer.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.veritas.musicplayer.ui.components.verticalScrollbar
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.stats.Metric
import com.veritas.musicplayer.stats.RangeKind
import com.veritas.musicplayer.stats.StatsRange
import com.veritas.musicplayer.stats.StatsScope
import com.veritas.musicplayer.stats.formatListenTime
import com.veritas.musicplayer.stats.kind
import com.veritas.musicplayer.stats.label
import com.veritas.musicplayer.ui.components.CollageCoverThumbnail
import com.veritas.musicplayer.ui.components.SongCoverThumbnail

@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    coverCache: CoverCache,
    bottomContentPadding: Dp,
    onSongClick: (List<Long>, Int) -> Unit,
    onArtistClick: (id: Long, name: String, scope: StatsScope) -> Unit,
    onGenreClick: (id: Long, name: String, scope: StatsScope) -> Unit,
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val open: (Int) -> Unit = { i ->
        val r = s.rows[i]
        when (s.entity) {
            StatsEntity.Songs -> onSongClick(s.rows.map { it.id }, i)
            StatsEntity.Artists -> onArtistClick(r.id, r.title, StatsScope(s.range, s.metric))
            StatsEntity.Genres -> onGenreClick(r.id, r.title, StatsScope(s.range, s.metric))
        }
    }

    val listState = rememberLazyListState()
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomContentPadding),
        modifier = Modifier.fillMaxSize().verticalScrollbar(listState, bottomPadding = bottomContentPadding),
    ) {

        item {
            Spacer(modifier = Modifier.height(10.dp))
        }

        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RangeKind.entries.forEach { k ->
                    FilterChip(selected = s.range.kind() == k, onClick = { viewModel.selectKind(k) },
                        label = { Text(if (k == RangeKind.AllTime) "All time" else k.name) })
                }
            }
        }
        if (s.range !is StatsRange.AllTime) item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::stepBack) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous period")
                }
                Text(s.range.label(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = viewModel::stepForward, enabled = s.canStepForward) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next period")
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.metric == Metric.Plays, { viewModel.selectMetric(Metric.Plays) }, { Text("Plays") })
                FilterChip(s.metric == Metric.ListenTime, { viewModel.selectMetric(Metric.ListenTime) }, { Text("Listen time") })
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Figure("Listen time", formatListenTime(s.totals.listenedMs))
                Figure("Plays", s.totals.plays.toString())
            }
        }
        item {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsEntity.entries.forEach { e ->
                    FilterChip(s.entity == e, { viewModel.selectEntity(e) }, { Text(e.name) })
                }
            }
        }
        if (s.loaded && s.rows.isEmpty()) {
            item {
                Text("Nothing played in this period", style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp))
            }
        } else {
            item {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) { i ->
                        val r = s.rows.getOrNull(i)
                        if (r != null) HeroCard(i + 1, r, s.metric, s.entity, coverCache, Modifier.weight(1f)) { open(i) }
                        else Spacer(Modifier.weight(1f))
                    }
                }
            }
            itemsIndexed(s.rows.drop(3), key = { i, r -> "${s.entity}-${r.id}" }) { i, r ->
                StatListRow(i + 4, r, s.metric, s.entity, coverCache) { open(i + 3) }
            }
        }
    }
}

@Composable
fun Figure(label: String, value: String) = Column {
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.headlineSmall)
}

private fun StatRow.main(m: Metric) = if (m == Metric.Plays) "$plays plays" else formatListenTime(listenedMs)
private fun StatRow.other(m: Metric) = if (m == Metric.Plays) formatListenTime(listenedMs) else "$plays plays"

@Composable
private fun StatArt(row: StatRow, entity: StatsEntity, coverCache: CoverCache, modifier: Modifier) {
    when (entity) {
        StatsEntity.Songs -> SongCoverThumbnail(
            songId = row.id,
            path = row.path,
            fallbackLabel = row.title,
            coverCache = coverCache,
            modifier = modifier,
            cornerRadius = 8.dp,
        )
        StatsEntity.Artists -> CollageCoverThumbnail(
            entityKey = "artist_${row.id}",
            sampleSongs = row.sampleSongs,
            fallbackLabel = row.title,
            coverCache = coverCache,
            modifier = modifier,
            cornerRadius = 8.dp,
        )
        StatsEntity.Genres -> CollageCoverThumbnail(
            entityKey = "genre_${row.id}",
            sampleSongs = row.sampleSongs,
            fallbackLabel = row.title,
            coverCache = coverCache,
            modifier = modifier,
            cornerRadius = 8.dp,
        )
    }
}

@Composable
private fun HeroCard(rank: Int, row: StatRow, metric: Metric, entity: StatsEntity,
                     coverCache: CoverCache, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = "Number $rank, ${row.title}, ${row.main(metric)}" }
            .padding(6.dp),
    ) {
        Box {
            StatArt(row, entity, coverCache, Modifier.fillMaxWidth().aspectRatio(1f))
            Text("#$rank", Modifier.padding(6.dp).clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp),
                color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge)
        }
        Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        Text(row.main(metric), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
public fun StatListRow(rank: Int, row: StatRow, metric: Metric, entity: StatsEntity,
                        coverCache: CoverCache, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("$rank", Modifier.width(32.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        StatArt(row, entity, coverCache, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            row.subtitle?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(row.main(metric), style = MaterialTheme.typography.titleSmall)
            Text(row.other(metric), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}