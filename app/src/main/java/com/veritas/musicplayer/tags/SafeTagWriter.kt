package com.veritas.musicplayer.tags

import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import kotlin.math.abs

/** C6: does the platform still parse this file, and how long does it say it is? */
interface PlayabilityChecker {
    /** Audio duration in ms, or null if the platform cannot parse the file. */
    fun durationMs(path: String): Long?
}

class MediaExtractorPlayabilityChecker : PlayabilityChecker {
    override fun durationMs(path: String): Long? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(path)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/") && format.containsKey(MediaFormat.KEY_DURATION)) {
                    return format.getLong(MediaFormat.KEY_DURATION) / 1000L
                }
            }
            return null
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { extractor.release() }
        }
    }
}

/**
 * Flow B steps 3 to 6 (design doc 5.4): pre-checks, hidden temp copy in the same folder,
 * write into the copy, verify the copy, rename over the original.
 *
 * Callers own the shared scan/tag-write mutex and the C7 timeout. A withTimeout around this
 * would not fire until the blocking file calls return, so use the same mechanism as
 * LibraryScanner's per-file timeout. Database work happens after this returns.
 */
class SafeTagWriter(
    private val tags: TagService,
    private val playability: PlayabilityChecker = MediaExtractorPlayabilityChecker(),
    private val freeSpace: (File) -> Long = { it.usableSpace },
) {

    suspend fun write(edit: TagEdit): TagWriteResult = withContext(Dispatchers.IO) {
        val original = File(edit.path)
        val ext = original.extension.lowercase(Locale.ROOT)
        if (ext !in WRITABLE_EXTENSIONS) return@withContext TagWriteResult.UnsupportedFormat
        if (!original.isFile) return@withContext TagWriteResult.FileMissing

        val current = fingerprint(original)
        if (current != edit.expected) return@withContext TagWriteResult.StaleFile(current)

        val cover = edit.cover
        if (cover is CoverChange.Replace && !isAcceptableCover(cover.bytes)) {
            return@withContext TagWriteResult.InvalidCover
        }
        val coverBytes = (cover as? CoverChange.Replace)?.bytes?.size ?: 0
        if (freeSpace(original) < original.length() + SPACE_MARGIN_BYTES + coverBytes) {
            return@withContext TagWriteResult.NotEnoughSpace
        }

        val before = tags.readRaw(edit.path)
            ?: return@withContext TagWriteResult.IoError(IOException("Unreadable tags"))
        // Compare the platform's own view before and after, so the check isolates our write.
        // A file the platform cannot parse at all is refused: nothing could verify it.
        val originalDurationMs = playability.durationMs(edit.path)
            ?: return@withContext TagWriteResult.VerifyFailed("Original duration is unreadable")

        val temp = File(
            original.parentFile,
            ".${original.nameWithoutExtension}$TEMP_MARKER${System.nanoTime()}.$ext",
        )
        try {
            original.copyTo(temp)
            tags.writeInPlace(temp.path, edit.fields, edit.cover)

            val after = tags.readRaw(temp.path)
                ?: return@withContext TagWriteResult.VerifyFailed("Temporary file tags are unreadable")
            val tagFailure = TagPropertyEditor.verifyTags(before.properties, after.properties, edit.fields)
            if (tagFailure != null) return@withContext TagWriteResult.VerifyFailed(tagFailure)
            val coverFailure = TagPropertyEditor.verifyCover(before.pictureSha256, after.pictureSha256, edit.cover)
            if (coverFailure != null) return@withContext TagWriteResult.VerifyFailed(coverFailure)
            val tempDurationMs = playability.durationMs(temp.path)
            if (tempDurationMs == null) {
                return@withContext TagWriteResult.VerifyFailed("Temporary audio duration is unreadable")
            }
            if (abs(tempDurationMs - originalDurationMs) > DURATION_TOLERANCE_MS) {
                return@withContext TagWriteResult.VerifyFailed(
                    "Audio duration changed beyond tolerance ($originalDurationMs ms -> $tempDurationMs ms)",
                )
            }

            // Someone else may have touched the original while we worked.
            val latest = fingerprint(original)
            if (latest != edit.expected) return@withContext TagWriteResult.StaleFile(latest)

            try {
                Files.move(
                    temp.toPath(),
                    original.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: IOException) {
                // Some filesystems do not support atomic replacement; retain the same-folder move.
                Files.move(temp.toPath(), original.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            TagWriteResult.Success(fingerprint(original))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mapFailure(e)
        } finally {
            temp.delete() // no-op after a successful rename
        }
    }

    private fun fingerprint(file: File) = FileFingerprint(file.length(), file.lastModified())

    private fun isAcceptableCover(bytes: ByteArray) =
        bytes.isNotEmpty() && bytes.size <= TagLibTagService.MAX_COVER_BYTES && detectImageMime(bytes) != null

    private fun mapFailure(e: Exception): TagWriteResult {
        val msg = e.message.orEmpty()
        return when {
            e is SecurityException || msg.contains("EACCES") || msg.contains("EPERM") ||
                msg.contains("Permission denied", ignoreCase = true) -> TagWriteResult.PermissionDenied
            msg.contains("ENOSPC") || msg.contains("No space left", ignoreCase = true) ->
                TagWriteResult.NotEnoughSpace
            else -> TagWriteResult.IoError(e)
        }
    }

    companion object {
        /** Formats we promise to write safely (A7). Others stay read-only until tested. */
        val WRITABLE_EXTENSIONS = setOf("mp3", "m4a")

        /** Hidden (leading dot) so scans skip it. The scanner's stale-temp cleanup should match this. */
        const val TEMP_MARKER = ".mptmp-"

        const val DURATION_TOLERANCE_MS = 1_000L // spike S1: observed shifts were 0 to 16 ms
        private const val SPACE_MARGIN_BYTES = 1L shl 20

        /** Delete leftover temp files from a crash. Returns how many were removed. */
        fun cleanupStaleTemps(folder: File, olderThanMs: Long = 60 * 60 * 1000L, now: Long = System.currentTimeMillis()): Int =
            folder.listFiles { f -> f.isFile && f.name.startsWith(".") && f.name.contains(TEMP_MARKER) }
                .orEmpty()
                .count { now - it.lastModified() >= olderThanMs && it.delete() }
    }
}
