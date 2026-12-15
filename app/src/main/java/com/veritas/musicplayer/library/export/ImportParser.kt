package com.veritas.musicplayer.library.export

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import java.io.InputStream

/** Thrown for anything that means "import nothing". The message is safe to show. */
class ImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

object ImportParser {
    private val json = Json { ignoreUnknownKeys = true }

    @OptIn(ExperimentalSerializationApi::class)
    fun parse(input: InputStream): ExportFile {
        val root = try {
            json.decodeFromStream<JsonObject>(input)
        } catch (e: Exception) {
            throw ImportException("Not a valid export file", e)
        }
        // Check format/version before decoding, so a future version with a different
        // shape reports "unsupported version" instead of a serialization error.
        val format = root["format"]?.jsonPrimitive?.content
        if (format != EXPORT_FORMAT) throw ImportException("Not a music player export file")
        val version = root["version"]?.jsonPrimitive?.int
        if (version != EXPORT_VERSION) throw ImportException("Unsupported export version: $version")

        val file = try {
            json.decodeFromJsonElement<ExportFile>(root)
        } catch (e: SerializationException) {
            throw ImportException("Export file is damaged", e)
        }
        validate(file)
        return file
    }

    fun validate(file: ExportFile) {
        val n = file.songs.size
        file.listens.forEachIndexed { i, l ->
            if (l.song !in 0 until n) throw ImportException("Listen #$i points to a missing song")
            if (l.listenedMs < 0) throw ImportException("Listen #$i has negative listen time")
            if (l.isPlay !in 0..1) throw ImportException("Listen #$i has an invalid play flag")
        }
        file.playlists.forEach { p ->
            p.items.forEach { if (it.song !in 0 until n) throw ImportException("Playlist \"${p.name}\" points to a missing song") }
        }
        file.eqPresets.forEach { if (it.bandGainsDb.size != 10) throw ImportException("EQ preset \"${it.name}\" must have 10 bands") }
    }
}