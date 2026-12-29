package com.veritas.musicplayer.playback

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

enum class QueuePosition {
    NEXT,
    END,
}

enum class RepeatMode {
    OFF,
    ONE,
    ALL,
}

data class QueueItemUi(
    val position: Int,
    val songId: Long,
    val title: String,
    val artistDisplay: String,
    val albumTitle: String,
    val durationMs: Long,
    val path: String,
    val isCurrent: Boolean,
    val entryId: String = "",
)

data class PlaybackUiState(
    val hasLoadedQueue: Boolean = false,
    val isPlaying: Boolean = false,
    val currentSongId: Long? = null,
    val currentTitle: String = "",
    val currentArtistDisplay: String = "",
    val currentArtists: List<String> = emptyList(),
    val currentAlbumId: Long? = null,
    val currentAlbumTitle: String = "",
    val currentPath: String? = null,
    val playingFromLabel: String = "Queue",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val currentIndex: Int = 0,
    val queue: List<QueueItemUi> = emptyList(),
    val playbackSpeed: Float = 1.0f,
)

sealed interface PlaybackEvent {
    data object AudioFocusDenied : PlaybackEvent
    data class TrackPlaybackError(val title: String) : PlaybackEvent
}

interface QueueRemovalSnapshot {
    val entryId: String
    val songId: Long
    val title: String
    val index: Int
}

interface QueueClearSnapshot {
    val count: Int
    val currentIndex: Int
    val positionMs: Long
    val playingFromLabel: String
}

interface PlaybackActions {
    val state: StateFlow<PlaybackUiState>
    val events: SharedFlow<PlaybackEvent>

    val currentSongId: Flow<Long?>
        get() = state.map { it.currentSongId }.distinctUntilChanged()

    val hasLoadedQueue: Flow<Boolean>
        get() = state.map { it.hasLoadedQueue }.distinctUntilChanged()

    suspend fun play(
        songIds: List<Long>,
        startIndex: Int = 0,
        shuffle: Boolean = false,
        sourceLabel: String = "Library",
    )

    suspend fun enqueue(songIds: List<Long>, at: QueuePosition)
    suspend fun moveQueueItem(fromIndex: Int, toIndex: Int)
    suspend fun removeQueueItem(index: Int)
    suspend fun removeQueueItemWithSnapshot(index: Int): QueueRemovalSnapshot? {
        removeQueueItem(index)
        return null
    }
    suspend fun restoreRemovedQueueItem(snapshot: QueueRemovalSnapshot) {}
    suspend fun clearQueue()
    suspend fun clearQueueWithSnapshot(): QueueClearSnapshot? {
        clearQueue()
        return null
    }
    suspend fun restoreClearedQueue(snapshot: QueueClearSnapshot) {}
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun seekToQueueIndex(index: Int)
    fun skipToNext()
    fun skipToPrevious()
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun setPlaybackSpeed(speed: Float)
    fun setSleepTimer(timer: SleepTimer)
}

/**
 * Pure queue manipulation helpers (unit-testable without Media3).
 */
object QueueLogic {

    data class RemovalResult<T>(
        val items: List<T>,
        val nextCurrentIndex: Int,
    )

    fun <T> enqueue(
        current: List<T>,
        currentIndex: Int,
        newItems: List<T>,
        at: QueuePosition,
    ): List<T> {
        if (newItems.isEmpty()) return current
        if (current.isEmpty()) return newItems.toList()
        return when (at) {
            QueuePosition.END -> current + newItems
            QueuePosition.NEXT -> {
                val insertAt = (currentIndex + 1).coerceIn(0, current.size)
                buildList(current.size + newItems.size) {
                    addAll(current.subList(0, insertAt))
                    addAll(newItems)
                    addAll(current.subList(insertAt, current.size))
                }
            }
        }
    }

    fun <T> move(items: List<T>, fromIndex: Int, toIndex: Int): List<T> {
        if (fromIndex == toIndex) return items
        if (fromIndex !in items.indices || toIndex !in items.indices) return items
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }

    fun <T> remove(
        items: List<T>,
        removeIndex: Int,
        currentIndex: Int,
    ): RemovalResult<T> {
        if (removeIndex !in items.indices) {
            return RemovalResult(items, clampIndex(currentIndex, items.size))
        }
        val mutable = items.toMutableList()
        mutable.removeAt(removeIndex)
        val nextIndex = when {
            mutable.isEmpty() -> 0
            removeIndex < currentIndex -> currentIndex - 1
            else -> currentIndex.coerceIn(0, mutable.lastIndex)
        }
        return RemovalResult(mutable, nextIndex)
    }

    fun clampIndex(index: Int, size: Int): Int {
        if (size <= 0) return 0
        return index.coerceIn(0, size - 1)
    }

    fun parseArtists(artistRaw: String?): List<String> {
        if (artistRaw.isNullOrBlank()) return emptyList()
        return artistRaw.split(',')
            .map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
    }

    /**
     * Shuffles [songIds] while keeping the item at [currentIndex] first.
     */
    fun shuffleKeepingCurrent(
        songIds: List<Long>,
        currentIndex: Int,
        random: kotlin.random.Random = kotlin.random.Random.Default,
    ): List<Long> {
        if (songIds.size <= 1) return songIds
        val clamped = clampIndex(currentIndex, songIds.size)
        val current = songIds[clamped]
        val rest = songIds.filterIndexed { index, _ -> index != clamped }.shuffled(random)
        return listOf(current) + rest
    }

    /**
     * Restores [currentItems] to the order given by [unshuffledKeys], appending any items
     * that were added while shuffle was enabled.
     */
    fun <T, K> restoreUnshuffledOrder(
        currentItems: List<T>,
        unshuffledKeys: List<K>,
        keyOf: (T) -> K,
    ): List<T> {
        val itemsByKey = currentItems.associateBy(keyOf)
        val unshuffledSet = unshuffledKeys.toSet()
        val restored = unshuffledKeys.mapNotNull { itemsByKey[it] }
        val addedWhileShuffled = currentItems.filter { keyOf(it) !in unshuffledSet }
        return restored + addedWhileShuffled
    }
}
