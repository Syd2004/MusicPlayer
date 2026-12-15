package com.veritas.musicplayer.stats

import android.os.SystemClock
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.TimeZone

interface RecorderClock {
    fun wallMs(): Long
    fun elapsedMs(): Long
    fun tzOffsetMin(atWallMs: Long): Int
}

object SystemRecorderClock : RecorderClock {
    override fun wallMs() = System.currentTimeMillis()
    override fun elapsedMs() = SystemClock.elapsedRealtime()
    override fun tzOffsetMin(atWallMs: Long) = TimeZone.getDefault().getOffset(atWallMs) / 60_000
}

/** Call every method on the player's application thread (main). */
class StatsRecorder(
    private val writer: ListenWriter,
    private val clock: RecorderClock,
    private val mainScope: CoroutineScope,
    private val songIdOf: (MediaItem) -> Long? = { it.mediaId.toLongOrNull() },
) {
    private class Active(val passId: Long, val songId: Long, val acc: PassAccumulator, var lastCheckpointElapsed: Long) {
        var lastSentMs = -1L
        var lastSentPlay = false
    }

    private var player: Player? = null
    private var active: Active? = null
    private var nextPassId = 1L
    private var lastStartedAt = 0L
    private var lastPositionMs = 0L
    private var tickJob: Job? = null

    fun attach(player: Player) {
        check(this.player == null) { "StatsRecorder is attached once" }
        this.player = player
        player.addListener(listener)
        player.currentMediaItem?.let { openPass(player, it) }
        if (player.isPlaying) startTicker()
    }

    /** For onTaskRemoved: persist progress without ending the pass. */
    fun checkpointNow() {
        val p = player ?: return
        val a = active ?: return
        a.acc.onTick(p.currentPosition, clock.elapsedMs())
        send(a, final = false)
    }

    /** Call from the service's onDestroy, before player.release(). */
    fun release() {
        tickJob?.cancel()
        player?.let { closePass(it.currentPosition); it.removeListener(listener) }
        player = null
        writer.close()
    }

    private val listener = object : Player.Listener {
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int,
        ) {
            Log.d("StatsRecorder", "onPositionDiscontinuity: reason=$reason, oldPos=${oldPosition.positionMs}, newPos=${newPosition.positionMs}")
            val closes = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
                    reason == Player.DISCONTINUITY_REASON_REMOVE ||
                    (reason == Player.DISCONTINUITY_REASON_SEEK &&
                            oldPosition.mediaItemIndex != newPosition.mediaItemIndex)
            if (closes) {
                closePass(oldPosition.positionMs)           // credits time up to the old position
            } else {
                active?.acc?.onSeek(oldPosition.positionMs, newPosition.positionMs, clock.elapsedMs())
                lastPositionMs = newPosition.positionMs
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            Log.d("StatsRecorder", "onMediaItemTransition: reason=$reason, mediaItem=$mediaItem")
            val p = player ?: return
            if (active != null) closePass(lastPositionMs)   // no discontinuity came first (e.g. PLAYLIST_CHANGED)
            if (mediaItem != null) openPass(p, mediaItem)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = player ?: return
            val pos = p.currentPosition
            lastPositionMs = pos
            active?.let { a ->
                a.acc.onPlayingChanged(isPlaying, pos, clock.elapsedMs())
                if (!isPlaying) send(a, final = false)      // checkpoint on pause
            }
            if (isPlaying) startTicker() else stopTicker()
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            val p = player ?: return
            active?.acc?.onSpeedChanged(playbackParameters.speed, p.currentPosition, clock.elapsedMs())
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = player ?: return
            when (playbackState) {
                Player.STATE_READY -> if (p.duration != C.TIME_UNSET) active?.acc?.onDurationKnown(p.duration)
                Player.STATE_ENDED -> closePass(p.currentPosition)
                Player.STATE_IDLE -> closePass(lastPositionMs)
            }
        }
    }

    private fun openPass(p: Player, item: MediaItem) {
        val songId = songIdOf(item) ?: return
        val now = clock.elapsedMs()
        val startedAt = maxOf(clock.wallMs(), lastStartedAt + 1)      // keeps (song_id, started_at) unique
        lastStartedAt = startedAt
        val acc = PassAccumulator(
            songId = songId, startedAtMs = startedAt,
            tzOffsetMin = clock.tzOffsetMin(startedAt),
            durationMs = if (p.duration == C.TIME_UNSET) 0L else p.duration,
        )
        val pos = p.currentPosition
        acc.onSpeedChanged(p.playbackParameters.speed, pos, now)      // before onPlayingChanged
        if (p.isPlaying) acc.onPlayingChanged(true, pos, now)
        lastPositionMs = pos
        active = Active(nextPassId++, songId, acc, now)
    }

    private fun closePass(positionMs: Long) {
        val a = active ?: return
        active = null
        a.acc.flush(positionMs, clock.elapsedMs())
        send(a, final = true)
    }

    private fun send(a: Active, final: Boolean) {
        val s = a.acc.snapshot()
        if (!s.shouldStore) return
        if (!final && s.listenedMs == a.lastSentMs && s.isPlay == a.lastSentPlay) return
        a.lastSentMs = s.listenedMs
        a.lastSentPlay = s.isPlay
        a.lastCheckpointElapsed = clock.elapsedMs()
        writer.submit(a.passId, s, clock.wallMs(), final)
    }

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = mainScope.launch {
            while (isActive) {
                delay(TICK_MS)
                val p = player ?: break
                val a = active ?: continue
                val pos = p.currentPosition
                lastPositionMs = pos
                val now = clock.elapsedMs()
                a.acc.onTick(pos, now)
                if (now - a.lastCheckpointElapsed >= CHECKPOINT_MS) send(a, final = false)
            }
        }
    }

    private fun stopTicker() { tickJob?.cancel(); tickJob = null }

    private companion object { const val TICK_MS = 1_000L; const val CHECKPOINT_MS = 30_000L }
}