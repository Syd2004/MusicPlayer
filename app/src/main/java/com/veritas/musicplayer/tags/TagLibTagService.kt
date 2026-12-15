package com.veritas.musicplayer.tags

import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.ParcelFileDescriptor
import com.kyant.taglib.AudioPropertiesReadStyle
import com.kyant.taglib.Picture
import com.kyant.taglib.TagLib
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

class TagLibTagService(
    private val diagnosticsLog: DiagnosticsLog? = null,
) : TagService {

    override suspend fun read(path: String): TagReadResult = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) {
            return@withContext TagReadResult.Error("File not found")
        }

        runCatching {
            var durationMs = 0L
            val metadata = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val meta = TagLib.getMetadata(pfd.dup().detachFd(), readPictures = false)
                    ?: return@withContext TagReadResult.Error("Unreadable audio metadata")
                val props = TagLib.getAudioProperties(pfd.dup().detachFd(), AudioPropertiesReadStyle.Fast)
                if (props != null && props.length > 0) {
                    durationMs = props.length.toLong()
                }
                meta
            }

            if (durationMs <= 0L) {
                durationMs = readDurationMs(file)
            }
            TagReadResult.Success(parsePropertyMap(metadata.propertyMap, durationMs))
        }.getOrElse { error ->
            TagReadResult.Error(error.message ?: error::class.simpleName ?: "Tag read error")
        }
    }

    override suspend fun readCover(path: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null

        runCatching {
            val front = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                TagLib.getFrontCover(pfd.dup().detachFd())
                    ?: TagLib.getPictures(pfd.dup().detachFd()).firstOrNull()
            } ?: return@withContext null

            if (front.data.size > MAX_COVER_BYTES) {
                diagnosticsLog?.log(
                    DiagnosticCategory.SCAN,
                    "Skipped oversized cover (${front.data.size} bytes) in ${file.name}",
                )
                return@withContext null
            }
            front.data
        }.getOrNull()
    }

    override suspend fun readRaw(path: String): RawTags? = withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.isFile) return@withContext null
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                val meta = TagLib.getMetadata(pfd.dup().detachFd(), readPictures = false)
                    ?: return@runCatching null
                val pictures = TagLib.getPictures(pfd.dup().detachFd())
                RawTags(
                    properties = meta.propertyMap.mapValues { it.value.toList() },
                    pictureSha256 = pictures.map { sha256Hex(it.data) },
                )
            }
        }.getOrNull()
    }

    override suspend fun writeInPlace(
        path: String,
        fields: Map<TagField, String?>,
        cover: CoverChange,
    ) = withContext(Dispatchers.IO) {
        ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_WRITE).use { pfd ->
            if (fields.isNotEmpty()) {
                // Read the full map, change only the requested keys, save the full map back.
                val current = TagLib.getMetadata(pfd.dup().detachFd(), readPictures = false)
                    ?: throw IOException("Unreadable audio metadata")
                val updated = TagPropertyEditor.apply(
                    current.propertyMap.mapValues { it.value.toList() },
                    fields,
                )
                val toSave = HashMap<String, Array<String>>()
                for ((key, values) in updated) toSave[key] = values.toTypedArray()
                if (!TagLib.savePropertyMap(pfd.dup().detachFd(), toSave)) {
                    throw IOException("savePropertyMap failed")
                }
            }
            when (cover) {
                CoverChange.Keep -> Unit
                CoverChange.Remove -> {
                    if (File(path).extension.equals("m4a", ignoreCase = true)) {
                        Mp4CoverEditor.remove(File(path))
                    } else if (!TagLib.savePictures(pfd.dup().detachFd(), emptyArray())) {
                        throw IOException("savePictures failed")
                    }
                }
                is CoverChange.Replace -> {
                    val mime = detectImageMime(cover.bytes) ?: throw IOException("Unsupported cover format")
                    val picture = Picture(cover.bytes, "", "Front Cover", mime)
                    if (!TagLib.savePictures(pfd.dup().detachFd(), arrayOf(picture))) {
                        throw IOException("savePictures failed")
                    }
                }
            }
            Unit // keeps the `when` above a statement, not a value
        }
    }

    private fun readDurationMs(file: File): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/") && format.containsKey(MediaFormat.KEY_DURATION)) {
                    return (format.getLong(MediaFormat.KEY_DURATION) / 1000L).coerceAtLeast(0L)
                }
            }
            0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { extractor.release() }
        }
    }

    companion object {
        const val MAX_COVER_BYTES = 20 * 1024 * 1024

        internal fun parsePropertyMap(
            propertyMap: Map<String, Array<String>>,
            durationMs: Long,
        ): AudioFileTags {
            val uuid = firstValue(propertyMap, "SONG_ID", "TXXX:SONG_ID")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            val title = firstValue(propertyMap, "TITLE")?.trim()?.takeIf { it.isNotEmpty() }
            val artistRaw = joinedValues(propertyMap, "ARTIST")?.takeIf { it.isNotEmpty() }
            val album = firstValue(propertyMap, "ALBUM")?.trim()?.takeIf { it.isNotEmpty() }
            val albumArtist = joinedValues(propertyMap, "ALBUMARTIST", "ALBUM ARTIST")
                ?.takeIf { it.isNotEmpty() }
            val genreRaw = joinedValues(propertyMap, "GENRE")?.takeIf { it.isNotEmpty() }

            val year = parseLeadingInt(firstValue(propertyMap, "DATE", "YEAR"))
                ?.takeIf { it in 1000..9999 }
            val trackNo = parseLeadingInt(firstValue(propertyMap, "TRACKNUMBER", "TRACK"))
                ?.takeIf { it > 0 }
            val discNo = parseLeadingInt(firstValue(propertyMap, "DISCNUMBER", "DISC"))
                ?.takeIf { it > 0 }

            val rgTrackGain = parseReplayGainDb(
                firstValue(propertyMap, "REPLAYGAIN_TRACK_GAIN", "TXXX:REPLAYGAIN_TRACK_GAIN"),
            )
            val rgTrackPeak = parseReplayGainPeak(
                firstValue(propertyMap, "REPLAYGAIN_TRACK_PEAK", "TXXX:REPLAYGAIN_TRACK_PEAK"),
            )
            val rgAlbumGain = parseReplayGainDb(
                firstValue(propertyMap, "REPLAYGAIN_ALBUM_GAIN", "TXXX:REPLAYGAIN_ALBUM_GAIN"),
            )
            val rgAlbumPeak = parseReplayGainPeak(
                firstValue(propertyMap, "REPLAYGAIN_ALBUM_PEAK", "TXXX:REPLAYGAIN_ALBUM_PEAK"),
            )

            return AudioFileTags(
                uuid = uuid,
                title = title,
                artistRaw = artistRaw,
                album = album,
                albumArtist = albumArtist,
                genreRaw = genreRaw,
                year = year,
                trackNo = trackNo,
                discNo = discNo,
                durationMs = durationMs.coerceAtLeast(0L),
                rgTrackGainDb = rgTrackGain,
                rgTrackPeak = rgTrackPeak,
                rgAlbumGainDb = rgAlbumGain,
                rgAlbumPeak = rgAlbumPeak,
            )
        }

        private fun findValues(
            map: Map<String, Array<String>>,
            vararg keys: String,
        ): List<String> {
            for (targetKey in keys) {
                val direct = map[targetKey]
                if (direct != null && direct.isNotEmpty()) {
                    return direct.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
                }
                val match = map.entries.firstOrNull { it.key.equals(targetKey, ignoreCase = true) }
                if (match != null && match.value.isNotEmpty()) {
                    return match.value.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
                }
            }
            return emptyList()
        }

        private fun firstValue(map: Map<String, Array<String>>, vararg keys: String): String? =
            findValues(map, *keys).firstOrNull()

        private fun joinedValues(map: Map<String, Array<String>>, vararg keys: String): String? {
            val values = findValues(map, *keys)
            return if (values.isEmpty()) null else values.joinToString(", ")
        }

        internal fun parseLeadingInt(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val digits = raw.trim().takeWhile { it.isDigit() }
            return digits.toIntOrNull()
        }

        internal fun parseReplayGainDb(raw: String?): Float? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim()
                .removeSuffix("dB")
                .removeSuffix("DB")
                .removeSuffix("db")
                .trim()
            return cleaned.toFloatOrNull()?.takeIf { it.isFinite() }
        }

        internal fun parseReplayGainPeak(raw: String?): Float? {
            if (raw.isNullOrBlank()) return null
            return raw.trim().toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
        }
    }
}
