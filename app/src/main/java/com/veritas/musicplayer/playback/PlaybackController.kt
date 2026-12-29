package com.veritas.musicplayer.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.PlaybackStateEntity
import com.veritas.musicplayer.data.QueueItemEntity
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class PlaybackController(
    private val context: Context,
    private val database: MusicDatabase,
    private val diagnosticsLog: DiagnosticsLog,
    private val sleepTimerHub: SleepTimerHub,
) : PlaybackActions {

    private val coverAuthority: String = "${context.packageName}.covers"
    /** Deliberately not part of PlaybackUiState: it ticks every second, and the mini player
     *  and queue collect `state`, so they would all recompose each tick. */
    val sleepTimerState: StateFlow<SleepTimerState> get() = sleepTimerHub.state
    override fun setSleepTimer(timer: SleepTimer) = sleepTimerHub.set(timer)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val controllerDeferred = CompletableDeferred<MediaController>()

    private val _state = MutableStateFlow(PlaybackUiState())
    override val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    override val currentSongId: Flow<Long?> =
        _state.map { it.currentSongId }.distinctUntilChanged()

    override val hasLoadedQueue: Flow<Boolean> =
        _state.map { it.hasLoadedQueue }.distinctUntilChanged()

    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private var playingFromLabel: String = "Queue"
    private var shuffleEnabled: Boolean = false
    private var unshuffledEntryIds: List<String> = emptyList()
    private var positionPollJob: Job? = null
    private var persistJob: Job? = null
    private var restoreAttempted = false

    init {
        connectController()
    }

    private fun connectController() {
        val token = SessionToken(context, ComponentName(context, MusicPlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onCustomCommand(
                    controller: MediaController,
                    command: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    when (command.customAction) {
                        MusicPlaybackService.ACTION_AUDIO_FOCUS_DENIED -> {
                            _events.tryEmit(PlaybackEvent.AudioFocusDenied)
                        }
                        MusicPlaybackService.ACTION_TRACK_ERROR -> {
                            val title = args.getString(MusicPlaybackService.EXTRA_ERROR_TITLE).orEmpty()
                            _events.tryEmit(PlaybackEvent.TrackPlaybackError(title))
                        }
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .buildAsync()

        future.addListener(
            {
                try {
                    val controller = future.get()
                    attachPlayerListener(controller)
                    controllerDeferred.complete(controller)
                    scope.launch { restoreQueueIfNeeded(controller) }
                } catch (t: Throwable) {
                    diagnosticsLog.log(DiagnosticCategory.PLAYBACK, "Failed to connect MediaController: ${t.message}")
                    controllerDeferred.completeExceptionally(t)
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun attachPlayerListener(controller: MediaController) {
        controller.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncStateFromController(controller)
                if (isPlaying) {
                    startPositionPolling(controller)
                } else {
                    stopPositionPolling()
                    schedulePersist(controller, persistQueue = false, immediate = true)
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncStateFromController(controller)
                schedulePersist(controller, persistQueue = false, immediate = false)
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                syncStateFromController(controller)
                schedulePersist(controller, persistQueue = true, immediate = false)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncStateFromController(controller)
                schedulePersist(controller, persistQueue = false, immediate = false)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncStateFromController(controller)
                schedulePersist(controller, persistQueue = false, immediate = false)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                syncStateFromController(controller)
                schedulePersist(controller, persistQueue = false, immediate = false)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncStateFromController(controller)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                syncStateFromController(controller)
            }
        })
        syncStateFromController(controller)
        if (controller.isPlaying) {
            startPositionPolling(controller)
        }
    }

    private suspend fun restoreQueueIfNeeded(controller: MediaController) {
        if (restoreAttempted) return
        restoreAttempted = true
        if (controller.mediaItemCount > 0) {
            syncStateFromController(controller)
            return
        }
        val (queueItems, savedState) = withContext(Dispatchers.IO) {
            val queueDao = database.queueDao()
            queueDao.getQueue() to queueDao.getPlaybackState()
        }
        if (queueItems.isEmpty()) return

        val songIds = queueItems.map { it.songId }
        val mediaItems = withContext(Dispatchers.IO) {
            PlaybackMediaHelper.loadMediaItemsForSongIds(
                database = database,
                songIds = songIds,
                coverAuthority = coverAuthority,
            )
        }
        if (mediaItems.isEmpty()) return

        val clampedIndex = QueueLogic.clampIndex(savedState?.currentIndex ?: 0, mediaItems.size)
        val positionMs = (savedState?.positionMs ?: 0L).coerceAtLeast(0L)
        shuffleEnabled = savedState?.shuffle ?: false
        controller.shuffleModeEnabled = false
        controller.repeatMode = savedState?.repeatMode ?: Player.REPEAT_MODE_OFF
        controller.playbackParameters = PlaybackParameters((savedState?.speed ?: 1.0f).coerceIn(0.5f, 2.5f))
        controller.setMediaItems(mediaItems, clampedIndex, positionMs)
        controller.prepare()
        syncStateFromController(controller)
    }

    override suspend fun play(
        songIds: List<Long>,
        startIndex: Int,
        shuffle: Boolean,
        sourceLabel: String,
    ) {
        if (songIds.isEmpty()) return
        val controller = try {
            controllerDeferred.await()
        } catch (t: Throwable) {
            diagnosticsLog.log(DiagnosticCategory.PLAYBACK, "play() aborted: ${t.message}")
            return
        }
        val orderedIds = if (shuffle) {
            QueueLogic.shuffleKeepingCurrent(songIds, startIndex)
        } else {
            songIds
        }
        val playIndex = if (shuffle) 0 else QueueLogic.clampIndex(startIndex, orderedIds.size)

        val mediaItems = withContext(Dispatchers.IO) {
            PlaybackMediaHelper.loadMediaItemsForSongIds(
                database = database,
                songIds = orderedIds,
                coverAuthority = coverAuthority,
            )
        }
        if (mediaItems.isEmpty()) return

        unshuffledEntryIds = if (shuffle) {
            val originalEntryIds = songIds.map { UUID.randomUUID().toString() }
            // Keep unshuffled order aligned with the generated mediaItems by mapping each occurrence
            val queuesBySongId = mutableMapOf<Long, ArrayDeque<MediaItem>>()
            mediaItems.forEach { item ->
                queuesBySongId.getOrPut(itemSongId(item)) { ArrayDeque() }.addLast(item)
            }
            songIds.mapIndexed { idx, id ->
                queuesBySongId[id]?.removeFirstOrNull()?.let(::itemEntryId) ?: originalEntryIds[idx]
            }
        } else {
            emptyList()
        }

        playingFromLabel = sourceLabel
        shuffleEnabled = shuffle
        controller.shuffleModeEnabled = false
        controller.setMediaItems(mediaItems, QueueLogic.clampIndex(playIndex, mediaItems.size), 0L)
        controller.prepare()
        controller.play()
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override suspend fun enqueue(songIds: List<Long>, at: QueuePosition) {
        if (songIds.isEmpty()) return
        val controller = controllerDeferred.await()
        if (controller.mediaItemCount == 0) {
            play(songIds, startIndex = 0, shuffle = false, sourceLabel = "Queue")
            return
        }
        val newItems = withContext(Dispatchers.IO) {
            PlaybackMediaHelper.loadMediaItemsForSongIds(
                database = database,
                songIds = songIds,
                coverAuthority = coverAuthority,
            )
        }
        if (newItems.isEmpty()) return

        when (at) {
            QueuePosition.END -> controller.addMediaItems(newItems)
            QueuePosition.NEXT -> {
                val insertAt = (controller.currentMediaItemIndex + 1).coerceIn(0, controller.mediaItemCount)
                controller.addMediaItems(insertAt, newItems)
            }
        }
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override suspend fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val controller = controllerDeferred.await()
        if (fromIndex == toIndex) return
        if (fromIndex !in 0 until controller.mediaItemCount || toIndex !in 0 until controller.mediaItemCount) return
        controller.moveMediaItem(fromIndex, toIndex)
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    private data class MediaQueueRemovalSnapshot(
        override val entryId: String,
        override val songId: Long,
        override val title: String,
        override val index: Int,
        val mediaItem: MediaItem,
        val wasCurrent: Boolean,
        val positionMs: Long,
    ) : QueueRemovalSnapshot

    private data class MediaQueueClearSnapshot(
        override val count: Int,
        override val currentIndex: Int,
        override val positionMs: Long,
        override val playingFromLabel: String,
        val items: List<MediaItem>,
        val unshuffledEntryIds: List<String>,
        val shuffleEnabled: Boolean,
    ) : QueueClearSnapshot

    override suspend fun removeQueueItem(index: Int) {
        val controller = controllerDeferred.await()
        if (index !in 0 until controller.mediaItemCount) return
        controller.removeMediaItem(index)
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override suspend fun removeQueueItemWithSnapshot(index: Int): QueueRemovalSnapshot? {
        val controller = controllerDeferred.await()
        if (index !in 0 until controller.mediaItemCount) return null
        val item = controller.getMediaItemAt(index)
        val wasCurrent = index == controller.currentMediaItemIndex
        val posMs = if (wasCurrent) controller.currentPosition.coerceAtLeast(0L) else 0L
        val snapshot = MediaQueueRemovalSnapshot(
            entryId = itemEntryId(item),
            songId = itemSongId(item),
            title = item.mediaMetadata.title?.toString().orEmpty().ifBlank { "Song" },
            index = index,
            mediaItem = item,
            wasCurrent = wasCurrent,
            positionMs = posMs,
        )
        controller.removeMediaItem(index)
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
        return snapshot
    }

    override suspend fun restoreRemovedQueueItem(snapshot: QueueRemovalSnapshot) {
        val s = snapshot as? MediaQueueRemovalSnapshot ?: return
        val controller = controllerDeferred.await()
        val insertAt = s.index.coerceIn(0, controller.mediaItemCount)
        if (controller.mediaItemCount == 0) {
            controller.setMediaItems(listOf(s.mediaItem), 0, s.positionMs)
            controller.prepare()
        } else {
            controller.addMediaItem(insertAt, s.mediaItem)
        }
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override suspend fun clearQueue() {
        val controller = controllerDeferred.await()
        controller.stop()
        controller.clearMediaItems()
        playingFromLabel = "Queue"
        unshuffledEntryIds = emptyList()
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override suspend fun clearQueueWithSnapshot(): QueueClearSnapshot? {
        val controller = controllerDeferred.await()
        val count = controller.mediaItemCount
        if (count == 0) return null
        val snapshot = MediaQueueClearSnapshot(
            count = count,
            currentIndex = controller.currentMediaItemIndex.coerceIn(0, count - 1),
            positionMs = controller.currentPosition.coerceAtLeast(0L),
            playingFromLabel = playingFromLabel,
            items = List(count) { idx -> controller.getMediaItemAt(idx) },
            unshuffledEntryIds = unshuffledEntryIds,
            shuffleEnabled = shuffleEnabled,
        )
        controller.stop()
        controller.clearMediaItems()
        playingFromLabel = "Queue"
        unshuffledEntryIds = emptyList()
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
        return snapshot
    }

    override suspend fun restoreClearedQueue(snapshot: QueueClearSnapshot) {
        val s = snapshot as? MediaQueueClearSnapshot ?: return
        if (s.items.isEmpty()) return
        val controller = controllerDeferred.await()
        playingFromLabel = s.playingFromLabel
        shuffleEnabled = s.shuffleEnabled
        unshuffledEntryIds = s.unshuffledEntryIds
        val clampedIndex = QueueLogic.clampIndex(s.currentIndex, s.items.size)
        controller.setMediaItems(s.items, clampedIndex, s.positionMs.coerceAtLeast(0L))
        controller.prepare()
        syncStateFromController(controller)
        schedulePersist(controller, persistQueue = true, immediate = true)
    }

    override fun togglePlayPause() {
        scope.launch {
            val controller = controllerDeferred.await()
            if (controller.mediaItemCount == 0) return@launch
            if (controller.isPlaying) {
                controller.pause()
            } else {
                if (controller.playbackState == Player.STATE_IDLE) {
                    controller.prepare()
                }
                controller.play()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        scope.launch {
            val controller = controllerDeferred.await()
            if (controller.mediaItemCount == 0) return@launch
            controller.seekTo(positionMs.coerceAtLeast(0L))
            syncStateFromController(controller)
        }
    }

    override fun seekToQueueIndex(index: Int) {
        scope.launch {
            val controller = controllerDeferred.await()
            if (index !in 0 until controller.mediaItemCount) return@launch
            controller.seekTo(index, 0L)
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
            }
            controller.play()
            syncStateFromController(controller)
        }
    }

    override fun skipToNext() {
        scope.launch {
            val controller = controllerDeferred.await()
            if (controller.hasNextMediaItem()) {
                controller.seekToNextMediaItem()
                if (!controller.isPlaying) {
                    controller.prepare()
                    controller.play()
                }
            }
        }
    }

    override fun skipToPrevious() {
        scope.launch {
            val controller = controllerDeferred.await()
            if (controller.currentPosition > 3_000L || !controller.hasPreviousMediaItem()) {
                controller.seekTo(0L)
            } else {
                controller.seekToPreviousMediaItem()
            }
        }
    }

    override fun toggleShuffle() {
        scope.launch {
            val controller = controllerDeferred.await()
            val count = controller.mediaItemCount
            val nextShuffle = !shuffleEnabled
            shuffleEnabled = nextShuffle
            controller.shuffleModeEnabled = false

            if (count > 1) {
                val currentIdx = controller.currentMediaItemIndex.coerceIn(0, count - 1)
                val currentItems = List(count) { idx -> controller.getMediaItemAt(idx) }
                val currentItem = currentItems[currentIdx]
                val currentEntryId = itemEntryId(currentItem)

                if (nextShuffle) {
                    unshuffledEntryIds = currentItems.map { itemEntryId(it) }
                    val rest = currentItems.filterIndexed { idx, _ -> idx != currentIdx }.shuffled()
                    if (currentIdx > 0) {
                        controller.replaceMediaItems(0, currentIdx, emptyList())
                    }
                    controller.replaceMediaItems(1, controller.mediaItemCount, rest)
                } else if (unshuffledEntryIds.isNotEmpty()) {
                    val restored = QueueLogic.restoreUnshuffledOrder(
                        currentItems = currentItems,
                        unshuffledKeys = unshuffledEntryIds,
                        keyOf = ::itemEntryId,
                    )
                    val targetIdx = restored.indexOfFirst { itemEntryId(it) == currentEntryId }
                    if (targetIdx >= 0) {
                        val before = restored.subList(0, targetIdx)
                        val after = restored.subList(targetIdx + 1, restored.size)
                        controller.replaceMediaItems(0, currentIdx, before)
                        val newCurIdx = controller.currentMediaItemIndex
                        controller.replaceMediaItems(newCurIdx + 1, controller.mediaItemCount, after)
                    }
                    unshuffledEntryIds = emptyList()
                }
            }
            syncStateFromController(controller)
            schedulePersist(controller, persistQueue = true, immediate = true)
        }
    }

    override fun cycleRepeatMode() {
        scope.launch {
            val controller = controllerDeferred.await()
            controller.repeatMode = when (controller.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    override fun setPlaybackSpeed(speed: Float) {
        scope.launch {
            val controller = controllerDeferred.await()
            controller.playbackParameters = PlaybackParameters(speed.coerceIn(0.5f, 2.5f))
        }
    }

    private fun startPositionPolling(controller: MediaController) {
        positionPollJob?.cancel()
        positionPollJob = scope.launch {
            while (isActive && controller.isPlaying) {
                syncPositionOnly(controller)
                delay(250L)
            }
        }
    }

    private fun stopPositionPolling() {
        positionPollJob?.cancel()
        positionPollJob = null
    }

    private fun syncPositionOnly(controller: MediaController) {
        val pos = controller.currentPosition.coerceAtLeast(0L)
        val dur = controller.duration.takeIf { it > 0L } ?: _state.value.durationMs
        if (_state.value.positionMs != pos || _state.value.durationMs != dur) {
            _state.value = _state.value.copy(positionMs = pos, durationMs = dur)
        }
    }

    private fun syncStateFromController(controller: MediaController) {
        val count = controller.mediaItemCount
        if (count == 0) {
            _state.value = PlaybackUiState(
                shuffleEnabled = shuffleEnabled,
                repeatMode = mapRepeatMode(controller.repeatMode),
                playbackSpeed = controller.playbackParameters.speed,
            )
            return
        }

        val currentIndex = controller.currentMediaItemIndex.coerceIn(0, count - 1)
        val queueItems = List(count) { idx ->
            val item = controller.getMediaItemAt(idx)
            val meta = item.mediaMetadata
            val extras = meta.extras
            val songId = extras?.getLong(PlaybackMediaHelper.EXTRA_SONG_ID)
                ?: item.mediaId.toLongOrNull()
                ?: 0L
            QueueItemUi(
                position = idx,
                songId = songId,
                title = meta.title?.toString().orEmpty().ifBlank { "Unknown" },
                artistDisplay = meta.artist?.toString().orEmpty().ifBlank { "Unknown Artist" },
                albumTitle = meta.albumTitle?.toString().orEmpty(),
                durationMs = extras?.getLong(PlaybackMediaHelper.EXTRA_DURATION_MS) ?: 0L,
                path = extras?.getString(PlaybackMediaHelper.EXTRA_PATH).orEmpty(),
                isCurrent = idx == currentIndex,
                entryId = itemEntryId(item),
            )
        }

        val currentItem = controller.getMediaItemAt(currentIndex)
        val currentMeta = currentItem.mediaMetadata
        val currentExtras = currentMeta.extras
        val currentSongId = currentExtras?.getLong(PlaybackMediaHelper.EXTRA_SONG_ID)
            ?: currentItem.mediaId.toLongOrNull()
        val albumId = if (currentExtras?.containsKey(PlaybackMediaHelper.EXTRA_ALBUM_ID) == true) {
            currentExtras.getLong(PlaybackMediaHelper.EXTRA_ALBUM_ID)
        } else {
            null
        }
        val artistRaw = currentExtras?.getString(PlaybackMediaHelper.EXTRA_ARTIST_RAW)
            ?: currentMeta.artist?.toString()
        val fallbackDur = currentExtras?.getLong(PlaybackMediaHelper.EXTRA_DURATION_MS) ?: 0L
        val playerDur = controller.duration.takeIf { it > 0L } ?: fallbackDur

        _state.value = PlaybackUiState(
            hasLoadedQueue = true,
            isPlaying = controller.isPlaying,
            currentSongId = currentSongId,
            currentTitle = currentMeta.title?.toString().orEmpty().ifBlank { "Unknown" },
            currentArtistDisplay = currentMeta.artist?.toString().orEmpty().ifBlank { "Unknown Artist" },
            currentArtists = QueueLogic.parseArtists(artistRaw),
            currentAlbumId = albumId,
            currentAlbumTitle = currentMeta.albumTitle?.toString().orEmpty(),
            currentPath = currentExtras?.getString(PlaybackMediaHelper.EXTRA_PATH),
            playingFromLabel = playingFromLabel,
            positionMs = controller.currentPosition.coerceAtLeast(0L),
            durationMs = playerDur.coerceAtLeast(0L),
            shuffleEnabled = shuffleEnabled,
            repeatMode = mapRepeatMode(controller.repeatMode),
            currentIndex = currentIndex,
            queue = queueItems,
            playbackSpeed = controller.playbackParameters.speed,
        )
    }

    private fun schedulePersist(
        controller: MediaController,
        persistQueue: Boolean,
        immediate: Boolean,
    ) {
        persistJob?.cancel()
        persistJob = scope.launch {
            if (!immediate) {
                delay(500L)
            }
            val queueEntities = List(controller.mediaItemCount) { idx ->
                val item = controller.getMediaItemAt(idx)
                val songId = item.mediaMetadata.extras?.getLong(PlaybackMediaHelper.EXTRA_SONG_ID)
                    ?: item.mediaId.toLongOrNull()
                    ?: 0L
                QueueItemEntity(position = idx, songId = songId)
            }.filter { it.songId > 0L }

            val stateEntity = PlaybackStateEntity(
                id = PlaybackStateEntity.SINGLETON_ID,
                currentIndex = controller.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                shuffle = shuffleEnabled,
                repeatMode = controller.repeatMode,
                speed = controller.playbackParameters.speed,
            )

            withContext(Dispatchers.IO) {
                val queueDao = database.queueDao()
                if (persistQueue) {
                    queueDao.replaceQueue(queueEntities)
                }
                queueDao.savePlaybackState(stateEntity)
            }
        }
    }

    private fun itemSongId(item: MediaItem): Long =
        item.mediaMetadata.extras?.getLong(PlaybackMediaHelper.EXTRA_SONG_ID)
            ?: item.mediaId.toLongOrNull()
            ?: 0L

    private fun itemEntryId(item: MediaItem): String =
        item.mediaMetadata.extras?.getString(PlaybackMediaHelper.EXTRA_ENTRY_ID)
            ?.takeIf { it.isNotBlank() }
            ?: "${item.mediaId}_${System.identityHashCode(item)}"

    private fun mapRepeatMode(playerMode: Int): RepeatMode = when (playerMode) {
        Player.REPEAT_MODE_ONE -> RepeatMode.ONE
        Player.REPEAT_MODE_ALL -> RepeatMode.ALL
        else -> RepeatMode.OFF
    }
}
