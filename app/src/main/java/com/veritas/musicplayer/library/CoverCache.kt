package com.veritas.musicplayer.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.util.LruCache
import com.veritas.musicplayer.tags.TagService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.util.Collections

/**
 * Lazy cover art extractor and thumbnail cache (50 MB disk cap, A8).
 * Produces square center-cropped thumbnails for songs/albums and 2x2 collages for artists/genres.
 */
class CoverCache(
    private val cacheDir: File,
    private val tagService: TagService,
    private val maxDiskBytes: Long = DEFAULT_MAX_DISK_BYTES,
) {
    private val coversDir = File(cacheDir, "covers").apply { mkdirs() }
    private val diskLock = Mutex()
    private val noCoverKeys = Collections.synchronizedSet(HashSet<String>())

    private val memoryCache = object : LruCache<String, Bitmap>(MAX_MEMORY_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    suspend fun getSquareThumbnail(songId: Long, path: String, sizePx: Int = DEFAULT_THUMB_PX): Bitmap? {
        val key = "song_${songId}_$sizePx"
        memoryCache.get(key)?.let { return it }
        if (key in noCoverKeys) return null

        return withContext(Dispatchers.IO) {
            memoryCache.get(key)?.let { return@withContext it }
            if (key in noCoverKeys) return@withContext null

            val diskFile = File(coversDir, "$key.jpg")
            if (diskFile.isFile && diskFile.length() > 0L) {
                val decoded = BitmapFactory.decodeFile(diskFile.absolutePath)
                if (decoded != null) {
                    memoryCache.put(key, decoded)
                    return@withContext decoded
                }
            }

            val bytes = withTimeoutOrNull(COVER_READ_TIMEOUT_MS) {
                tagService.readCover(path)
            }
            if (bytes == null || bytes.isEmpty()) {
                noCoverKeys.add(key)
                return@withContext null
            }

            val cropped = decodeSquareCenterCrop(bytes, sizePx)
            if (cropped == null) {
                noCoverKeys.add(key)
                return@withContext null
            }

            memoryCache.put(key, cropped)
            writeToDisk(diskFile, cropped)
            cropped
        }
    }

    suspend fun getSquareThumbnailFile(songId: Long, path: String, sizePx: Int = 512): File? {
        getSquareThumbnail(songId, path, sizePx) ?: return null
        val diskFile = File(coversDir, "song_${songId}_$sizePx.jpg")
        return diskFile.takeIf { it.isFile && it.length() > 0L }
    }

    suspend fun getFullCover(path: String, maxDimensionPx: Int = 1080): Bitmap? = withContext(Dispatchers.IO) {
        val bytes = withTimeoutOrNull(COVER_READ_TIMEOUT_MS) {
            tagService.readCover(path)
        } ?: return@withContext null
        decodeBounded(bytes, maxDimensionPx)
    }

    suspend fun getCollageThumbnail(
        entityKey: String,
        songs: List<Pair<Long, String>>,
        sizePx: Int = DEFAULT_THUMB_PX,
    ): Bitmap? {
        if (songs.isEmpty()) return null
        val safeKey = "collage_${entityKey.hashCode()}_$sizePx"
        memoryCache.get(safeKey)?.let { return it }
        if (safeKey in noCoverKeys) return null

        return withContext(Dispatchers.IO) {
            memoryCache.get(safeKey)?.let { return@withContext it }
            if (safeKey in noCoverKeys) return@withContext null

            val diskFile = File(coversDir, "$safeKey.jpg")
            if (diskFile.isFile && diskFile.length() > 0L) {
                val decoded = BitmapFactory.decodeFile(diskFile.absolutePath)
                if (decoded != null) {
                    memoryCache.put(safeKey, decoded)
                    return@withContext decoded
                }
            }

            val half = (sizePx / 2).coerceAtLeast(64)
            val tiles = ArrayList<Bitmap>(4)
            for ((songId, path) in songs) {
                if (tiles.size >= 4) break
                val thumb = getSquareThumbnail(songId, path, sizePx = half)
                if (thumb != null) {
                    tiles.add(thumb)
                }
            }

            if (tiles.isEmpty()) {
                noCoverKeys.add(safeKey)
                return@withContext null
            }

            val result = if (tiles.size == 1) {
                Bitmap.createScaledBitmap(tiles[0], sizePx, sizePx, true)
            } else {
                buildCollageBitmap(tiles, sizePx)
            }

            memoryCache.put(safeKey, result)
            writeToDisk(diskFile, result)
            result
        }
    }

    fun invalidateSong(songId: Long) {
        val prefix = "song_${songId}_"
        noCoverKeys.removeAll { it.startsWith(prefix) }
        memoryCache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { memoryCache.remove(it) }
        coversDir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
    }

    fun clearNoCoverCache() {
        noCoverKeys.clear()
    }

    private suspend fun writeToDisk(file: File, bitmap: Bitmap) {
        diskLock.withLock {
            runCatching {
                coversDir.mkdirs()
                val temp = File(coversDir, "${file.name}.tmp")
                FileOutputStream(temp).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                if (file.exists()) file.delete()
                temp.renameTo(file)
                evictIfNeededLocked()
            }
        }
    }

    private fun evictIfNeededLocked() {
        val files = coversDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= maxDiskBytes) return

        val sortedOldestFirst = files.sortedBy { it.lastModified() }
        for (candidate in sortedOldestFirst) {
            if (total <= maxDiskBytes) break
            val len = candidate.length()
            if (candidate.delete()) {
                total -= len
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_DISK_BYTES = 50L * 1024L * 1024L
        private const val MAX_MEMORY_BYTES = 32 * 1024 * 1024
        private const val DEFAULT_THUMB_PX = 256
        private const val COVER_READ_TIMEOUT_MS = 5_000L

        internal fun decodeBounded(bytes: ByteArray, maxDimensionPx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimensionPx * 2 &&
                bounds.outHeight / sampleSize > maxDimensionPx * 2
            ) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val maxSide = maxOf(decoded.width, decoded.height)
            if (maxSide <= maxDimensionPx) return decoded

            val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
            val targetW = (decoded.width * scale).toInt().coerceAtLeast(1)
            val targetH = (decoded.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            if (scaled !== decoded) decoded.recycle()
            return scaled
        }

        internal fun decodeSquareCenterCrop(bytes: ByteArray, sizePx: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val minSide = minOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (minSide / (sampleSize * 2) >= sizePx) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null

            val cropSize = minOf(decoded.width, decoded.height)
            val left = (decoded.width - cropSize) / 2
            val top = (decoded.height - cropSize) / 2
            val cropped = Bitmap.createBitmap(decoded, left, top, cropSize, cropSize)
            if (cropped !== decoded) decoded.recycle()

            if (cropped.width == sizePx) return cropped
            val scaled = Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true)
            if (scaled !== cropped) cropped.recycle()
            return scaled
        }

        private fun buildCollageBitmap(tiles: List<Bitmap>, sizePx: Int): Bitmap {
            val output = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(output)
            val half = sizePx / 2
            val rects = listOf(
                Rect(0, 0, half, half),
                Rect(half, 0, sizePx, half),
                Rect(0, half, half, sizePx),
                Rect(half, half, sizePx, sizePx),
            )
            for (i in 0 until 4) {
                val bmp = tiles[i % tiles.size]
                canvas.drawBitmap(bmp, null, rects[i], null)
            }
            return output
        }
    }
}
