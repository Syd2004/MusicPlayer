package com.veritas.musicplayer.stats

data class PassSnapshot(
    val songId: Long,
    val startedAtMs: Long,
    val tzOffsetMin: Int,
    val localDay: Int,
    val listenedMs: Long,
    val isPlay: Boolean,
) {
    /** A11: rows under 1 second are never stored. */
    val shouldStore: Boolean get() = listenedMs >= MIN_STORED_MS

    companion object { const val MIN_STORED_MS = 1_000L }
}

fun localDayOf(startedAtMs: Long, tzOffsetMin: Int): Int =
    Math.floorDiv(startedAtMs + tzOffsetMin * 60_000L, 86_400_000L).toInt()

class PassAccumulator(
    private val songId: Long,
    private val startedAtMs: Long,
    private val tzOffsetMin: Int,
    durationMs: Long,
) {
    private var durationMs: Long = durationMs.coerceAtLeast(0L)   // 0 = unknown
    private var listenedMs = 0L
    private var playing = false
    private var speed = 1f
    private var refPositionMs = 0L
    private var refElapsedMs = 0L

    fun onPlayingChanged(isPlaying: Boolean, positionMs: Long, nowElapsedMs: Long) {
        if (isPlaying == playing) return
        if (playing) credit(positionMs, nowElapsedMs)
        playing = isPlaying
        reset(positionMs, nowElapsedMs)
    }

    fun onTick(positionMs: Long, nowElapsedMs: Long) {
        if (playing) credit(positionMs, nowElapsedMs)
    }

    /** From onPositionDiscontinuity: credit up to the old position, then jump. */
    fun onSeek(oldPositionMs: Long, newPositionMs: Long, nowElapsedMs: Long) {
        if (playing) credit(oldPositionMs, nowElapsedMs)
        reset(newPositionMs, nowElapsedMs)
    }

    fun onSpeedChanged(newSpeed: Float, positionMs: Long, nowElapsedMs: Long) {
        if (playing) credit(positionMs, nowElapsedMs)
        speed = newSpeed
        reset(positionMs, nowElapsedMs)
    }

    fun onDurationKnown(ms: Long) {
        if (ms > 0) durationMs = ms
    }

    /** Final sample before the pass ends or is checkpointed. */
    fun flush(positionMs: Long, nowElapsedMs: Long) {
        if (playing) credit(positionMs, nowElapsedMs)
    }

    fun snapshot() = PassSnapshot(
        songId = songId,
        startedAtMs = startedAtMs,
        tzOffsetMin = tzOffsetMin,
        localDay = localDayOf(startedAtMs, tzOffsetMin),
        listenedMs = listenedMs,
        isPlay = durationMs > 0 && listenedMs * 100 >= durationMs * 60,
    )

    private fun reset(positionMs: Long, nowElapsedMs: Long) {
        refPositionMs = positionMs
        refElapsedMs = nowElapsedMs
    }

    private fun credit(positionMs: Long, nowElapsedMs: Long) {
        val delta = positionMs - refPositionMs
        val wall = (nowElapsedMs - refElapsedMs).coerceAtLeast(0L)
        reset(positionMs, nowElapsedMs)
        if (delta <= 0) return
        val maxPlausible = (wall * speed * 2).toLong() + 250L
        if (delta > maxPlausible) return          // undetected seek: don't count
        listenedMs += delta
    }
}