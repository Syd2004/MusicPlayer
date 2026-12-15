package com.veritas.musicplayer.stats

import com.veritas.musicplayer.data.ListenDao
import com.veritas.musicplayer.data.ListenEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

interface ListenStore {
    suspend fun insert(snapshot: PassSnapshot, updatedAtMs: Long): Long
    suspend fun update(rowId: Long, snapshot: PassSnapshot, updatedAtMs: Long)
}

class RoomListenStore(private val dao: ListenDao) : ListenStore {
    override suspend fun insert(snapshot: PassSnapshot, updatedAtMs: Long): Long =
        dao.insert(snapshot.toEntity(0L, updatedAtMs))

    override suspend fun update(rowId: Long, snapshot: PassSnapshot, updatedAtMs: Long) =
        dao.update(snapshot.toEntity(rowId, updatedAtMs))   // @Update matches on primary key

    private fun PassSnapshot.toEntity(id: Long, updatedAtMs: Long) = ListenEntity(
        id = id, songId = songId, startedAt = startedAtMs, updatedAt = updatedAtMs,
        tzOffsetMin = tzOffsetMin, localDay = localDay, listenedMs = listenedMs,
        isPlay = if (isPlay) 1 else 0,
    )
}

/** Sequential, off-main-thread writer. Playback never waits on it. */
class ListenWriter(
    private val store: ListenStore,
    scope: CoroutineScope,                       // must outlive the playback service
    private val log: (String) -> Unit,
) {
    private class Request(
        val passId: Long, val snapshot: PassSnapshot,
        val updatedAtMs: Long, val final: Boolean, var attempts: Int = 0,
    )

    private val channel = Channel<Request>(Channel.UNLIMITED)
    private val rowIds = HashMap<Long, Long>()           // passId -> row id (writer coroutine only)
    private val failedFinals = ArrayDeque<Request>()

    private val job = scope.launch {
        for (req in channel) {
            retryFailedFinals()
            write(req)
        }
        retryFailedFinals()                              // one last try after close()
    }

    fun submit(passId: Long, snapshot: PassSnapshot, updatedAtMs: Long, final: Boolean) {
        channel.trySend(Request(passId, snapshot, updatedAtMs, final))
    }

    fun close() { channel.close() }
    suspend fun join() = job.join()

    private suspend fun write(req: Request) {
        try {
            val rowId = rowIds[req.passId]
            if (rowId == null) rowIds[req.passId] = store.insert(req.snapshot, req.updatedAtMs)
            else store.update(rowId, req.snapshot, req.updatedAtMs)
            if (req.final) rowIds.remove(req.passId)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            log("Listen write failed (pass ${req.passId}, final=${req.final}): ${t.message}")
            // A failed checkpoint is superseded by the next cumulative snapshot.
            if (req.final && ++req.attempts < MAX_ATTEMPTS) failedFinals.addLast(req)
        }
    }

    private suspend fun retryFailedFinals() {
        repeat(failedFinals.size) { write(failedFinals.removeFirst()) }
    }

    private companion object { const val MAX_ATTEMPTS = 5 }
}