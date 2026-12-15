package com.veritas.musicplayer.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.stats.EntityAllTime
import com.veritas.musicplayer.stats.formatListenTime

data class AllTimeResult(val value: EntityAllTime?)   // wrapper so "loading" differs from "not ranked"

@Composable
fun EntityStatsBlock(result: AllTimeResult?, modifier: Modifier = Modifier) {
    if (result == null) return                           // still loading: show nothing
    val a = result.value
    Row(modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Figure("Total play time", a?.let { "${formatListenTime(it.listenedMs)} · #${it.timeRank}" } ?: "Not ranked yet")
        Figure("Plays", a?.let { "${it.plays} plays · #${it.playsRank}" } ?: "Not ranked yet")
    }
}