package com.veritas.musicplayer.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.veritas.musicplayer.stats.Metric
import com.veritas.musicplayer.stats.RangeKind
import com.veritas.musicplayer.stats.StatsRange
import com.veritas.musicplayer.stats.StatsRepository
import com.veritas.musicplayer.stats.Totals
import com.veritas.musicplayer.stats.canStepForward
import com.veritas.musicplayer.stats.currentPeriod
import com.veritas.musicplayer.stats.step
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import java.time.LocalDate

enum class StatsEntity { Songs, Artists, Genres }

data class StatRow(
    val id: Long, val title: String, val subtitle: String?, val path: String?,
    val listenedMs: Long, val plays: Long,
    val sampleSongs: List<Pair<Long, String>> = emptyList(),
)

data class StatsUiState(
    val range: StatsRange, val metric: Metric, val entity: StatsEntity,
    val canStepForward: Boolean, val totals: Totals, val rows: List<StatRow>, val loaded: Boolean,
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(
    private val repo: StatsRepository,
    private val today: () -> LocalDate = { LocalDate.now() },
) : ViewModel() {
    private val range = MutableStateFlow<StatsRange>(StatsRange.Week(today()))   // assumption: opens on this week
    private val metric = MutableStateFlow(Metric.ListenTime)
    private val entity = MutableStateFlow(StatsEntity.Songs)

    private val rows: Flow<List<StatRow>> =
        combine(range, metric, entity) { r, m, e -> Triple(r, m, e) }.flatMapLatest { (r, m, e) ->
            when (e) {
                StatsEntity.Songs -> repo.topSongs(r, m).map { l -> l.map {
                    StatRow(it.songId, it.title ?: "Unknown", it.artistRaw?.takeIf { a -> a.isNotBlank() },
                        it.path, it.listenedMs, it.plays) } }
                StatsEntity.Artists -> repo.topArtists(r, m).map { l -> l.map {
                    StatRow(it.id, it.name, null, null, it.listenedMs, it.plays, it.sampleSongs) } }
                StatsEntity.Genres -> repo.topGenres(r, m).map { l -> l.map {
                    StatRow(it.id, it.name, null, null, it.listenedMs, it.plays, it.sampleSongs) } }
            }
        }

    private val totals = range.flatMapLatest { repo.totals(it) }

    val state: StateFlow<StatsUiState> =
        combine(range, metric, entity, totals, rows) { r, m, e, t, rs ->
            StatsUiState(r, m, e, r.canStepForward(today()), t, rs, loaded = true)
        }.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000),
            StatsUiState(range.value, metric.value, entity.value, false, Totals(0, 0), emptyList(), loaded = false),
        )

    fun selectKind(kind: RangeKind) { range.value = kind.currentPeriod(today()) }
    fun stepBack() { range.update { it.step(-1) } }
    fun stepForward() { range.update { if (it.canStepForward(today())) it.step(1) else it } }
    fun selectMetric(m: Metric) { metric.value = m }
    fun selectEntity(e: StatsEntity) { entity.value = e }

    companion object {
        fun factory(repo: StatsRepository) = viewModelFactory { initializer { StatsViewModel(repo) } }
    }
}