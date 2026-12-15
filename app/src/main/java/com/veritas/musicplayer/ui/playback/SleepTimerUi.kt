package com.veritas.musicplayer.ui.playback

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.veritas.musicplayer.playback.SleepTimer
import com.veritas.musicplayer.playback.SleepTimerState
import java.util.Locale

fun formatSleepRemaining(ms: Long): String {
    val total = (ms + 999) / 1000                      // round up: never shows 0:00 while armed
    val h = total / 3600; val m = (total % 3600) / 60; val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s)
    else "%d:%02d".format(Locale.ROOT, m, s)
}

fun sleepLabel(s: SleepTimerState) = when (s) {
    is SleepTimerState.Counting -> formatSleepRemaining(s.remainingMs)
    SleepTimerState.UntilTrackEnd -> "End"
    SleepTimerState.Idle -> ""
}

// Minute granularity on purpose, so TalkBack isn't re-announcing every second.
fun sleepDescription(s: SleepTimerState) = when (s) {
    is SleepTimerState.Counting -> "Sleep timer, ${(s.remainingMs + 59_999) / 60_000} minutes left"
    SleepTimerState.UntilTrackEnd -> "Sleep timer, stops at the end of the track"
    SleepTimerState.Idle -> "Sleep timer"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    state: SleepTimerState,
    onSelect: (SleepTimer) -> Unit,
    onDismiss: () -> Unit,
) {
    @Composable
    fun Row(label: String, timer: SleepTimer) = ListItem(
        headlineContent = { Text(label) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { onSelect(timer); onDismiss() },
    )

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(
                text = when (state) {
                    is SleepTimerState.Counting -> "Stops in ${formatSleepRemaining(state.remainingMs)}"
                    SleepTimerState.UntilTrackEnd -> "Stops at the end of this track"
                    SleepTimerState.Idle -> "Sleep timer"
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            listOf(15, 30, 45, 60).forEach { Row("$it minutes", SleepTimer.Minutes(it)) }
            Row("End of track", SleepTimer.EndOfTrack)
            if (state != SleepTimerState.Idle) Row("Turn off", SleepTimer.Off)
        }
    }
}