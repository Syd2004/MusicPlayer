package com.veritas.musicplayer.library

import com.veritas.musicplayer.tags.AudioFileTags
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.TagEdit
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.tags.TagReadResult
import com.veritas.musicplayer.tags.TagWriteResult
import com.veritas.musicplayer.tags.isSystemic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What an edit needs to know about a song: where the file is and what it looked like when last scanned. */
data class TagEditTarget(val path: String, val fingerprint: FileFingerprint)

/** [result] is null when the song was not attempted because an earlier failure stopped the batch. */
data class TagEditOutcome(val songId: Long, val result: TagWriteResult?)

/**
 * Edits tags for one or many songs (design doc FR-13 to FR-15, flow B).
 *
 * Holds the shared file mutex for the whole batch, so a scan cannot interleave with it and an edit
 * started during a scan waits. File work happens first; the database is touched only after a file was
 * written and re-read, never while file I/O is in progress (lock order, design doc 5.5).
 *
 * Collaborators are function types so the batch rules can be unit-tested on the JVM.
 * AppContainer wiring:
 * ```
 * TagEditService(
 *     fileMutex = fileMutex,
 *     loadSong = { id ->
 *         songDao.getById(id)?.let { TagEditTarget(it.path, FileFingerprint(it.fileSize, it.fileModified)) }
 *     },
 *     write = safeTagWriter::write,
 *     readTags = tagService::read,
 *     reindex = scanner::reindexAfterEdit,
 *     log = { diagnosticsLog.log(DiagnosticCategory.<tag write category>, it) },
 * )
 * ```
 */
class TagEditService(
    private val fileMutex: Mutex,
    private val loadSong: suspend (Long) -> TagEditTarget?,
    private val write: suspend (TagEdit) -> TagWriteResult,
    private val readTags: suspend (String) -> TagReadResult,
    private val reindex: suspend (Long, FileFingerprint, AudioFileTags) -> Unit,
    private val invalidateCover: (Long) -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    /**
     * Per-file atomic, not all-or-nothing: continues past per-file failures, stops on systemic ones
     * (permission denied, no space), and returns one outcome per requested song, in order.
     */
    suspend fun edit(
        songIds: List<Long>,
        fields: Map<TagField, String?>,
        cover: CoverChange = CoverChange.Keep,
    ): List<TagEditOutcome> {
        val ids = songIds.distinct()
        if (ids.isEmpty() || (fields.isEmpty() && cover == CoverChange.Keep)) return emptyList()

        return fileMutex.withLock {
            val outcomes = ArrayList<TagEditOutcome>(ids.size)
            for ((index, id) in ids.withIndex()) {
                val target = loadSong(id)
                if (target == null) {
                    outcomes += TagEditOutcome(id, TagWriteResult.FileMissing)
                    continue
                }

                val result = try {
                    write(TagEdit(target.path, target.fingerprint, fields, cover))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    TagWriteResult.IoError(e)
                }

                // Field names, cover action and the result only. Never tag values (design doc 5.7).
                log("Tag edit song=$id fields=${fields.keys.map { it.name }} cover=${cover::class.simpleName} -> $result")

                if (result is TagWriteResult.Success) {
                    syncDatabase(id, result.fingerprint, target.path)
                    if (cover != CoverChange.Keep) {
                        runCatching { invalidateCover(id) }
                            .onFailure { log("Tag edit song=$id: cover cache invalidation failed (${it::class.simpleName})") }
                    }
                }
                outcomes += TagEditOutcome(id, result)

                if (result.isSystemic) {
                    for (rest in ids.drop(index + 1)) outcomes += TagEditOutcome(rest, null)
                    break
                }
            }
            outcomes
        }
    }

    /**
     * The file is already replaced at this point, so nothing here may turn the edit into a failure.
     * If the re-read or the database update fails, the file's fingerprint no longer matches the row and
     * the next scan re-reads it (Flow B: the database always catches up with the file).
     */
    private suspend fun syncDatabase(songId: Long, fingerprint: FileFingerprint, path: String) {
        when (val read = readTags(path)) {
            is TagReadResult.Success -> try {
                reindex(songId, fingerprint, read.tags)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Tag edit song=$songId: file written but database update failed (${e::class.simpleName}); next scan will catch up")
            }
            is TagReadResult.Error ->
                log("Tag edit song=$songId: file written but re-read failed; next scan will catch up")
        }
    }
}
