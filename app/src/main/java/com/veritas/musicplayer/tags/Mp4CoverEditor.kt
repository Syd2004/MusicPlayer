package com.veritas.musicplayer.tags

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Removes MP4 cover art without writing an empty `covr` item. TagLib 1.0.6 serializes an
 * empty cover list as an empty atom, which some platform demuxers reject.
 */
internal object Mp4CoverEditor {
    private data class RemovedAtom(val start: Long, val length: Long)
    private data class BoxHeader(val type: String, val size: Long, val headerSize: Int, val extended: Boolean)

    fun remove(file: File) {
        val originalLength = file.length()
        val (moovOffset, moovSize) = findMoov(file)
        require(moovSize <= Int.MAX_VALUE) { "MP4 moov atom is too large" }
        val moov = ByteArray(moovSize.toInt())
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(moovOffset)
            raf.readFully(moov)
        }
        val removed = mutableListOf<RemovedAtom>()
        collectCovers(moov, moovOffset, emptyList(), removed)
        if (removed.isEmpty()) return
        val editedMoov = editContainer(
            bytes = moov,
            absoluteStart = moovOffset,
            path = emptyList(),
            removed = removed,
        )

        val replacement = File(file.parentFile, ".${file.name}.covr-${System.nanoTime()}.tmp")
        try {
            FileInputStream(file).use { input ->
                FileOutputStream(replacement).use { output ->
                    copyExactly(input, output, moovOffset)
                    output.write(editedMoov)
                    input.skipExactly(moovOffset + moovSize)
                    copyExactly(input, output, originalLength - moovOffset - moovSize)
                }
            }
            Files.move(
                replacement.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } finally {
            replacement.delete()
        }
    }

    private fun findMoov(file: File): Pair<Long, Long> =
        RandomAccessFile(file, "r").use { raf ->
            var offset = 0L
            while (offset + 8 <= raf.length()) {
                raf.seek(offset)
                val size32 = raf.readInt().toLong() and 0xffff_ffffL
                val typeBytes = ByteArray(4)
                raf.readFully(typeBytes)
                val type = String(typeBytes, Charsets.ISO_8859_1)
                val headerSize: Long
                val size: Long
                when (size32) {
                    0L -> {
                        size = raf.length() - offset
                        headerSize = 8L
                    }
                    1L -> {
                        size = raf.readLong()
                        headerSize = 16L
                    }
                    else -> {
                        size = size32
                        headerSize = 8L
                    }
                }
                require(size >= headerSize && offset + size <= raf.length()) { "Invalid MP4 box: $type" }
                if (type == "moov") return@use offset to size
                offset += size
            }
            error("MP4 moov atom not found")
        }

    private fun collectCovers(
        bytes: ByteArray,
        absoluteStart: Long,
        path: List<String>,
        removed: MutableList<RemovedAtom>,
    ) {
        val header = readHeader(bytes, 0, bytes.size)
        val prefixSize = if (header.type == "meta") 4 else 0
        val childrenStart = header.headerSize + prefixSize
        val childPath = path + header.type
        var cursor = childrenStart
        while (cursor < bytes.size) {
            val child = readHeader(bytes, cursor, bytes.size)
            require(child.size >= child.headerSize && cursor + child.size <= bytes.size) {
                "Invalid MP4 child box: ${child.type}"
            }
            if (child.type == "covr" &&
                childPath.takeLast(4) == listOf("moov", "udta", "meta", "ilst")
            ) {
                removed += RemovedAtom(absoluteStart + cursor, child.size)
            } else if (child.type in CONTAINERS) {
                collectCovers(
                    bytes.copyOfRange(cursor, cursor + child.size.toInt()),
                    absoluteStart + cursor,
                    childPath,
                    removed,
                )
            }
            cursor += child.size.toInt()
        }
        require(cursor == bytes.size) { "Misaligned MP4 child boxes" }
    }

    private fun editContainer(
        bytes: ByteArray,
        absoluteStart: Long,
        path: List<String>,
        removed: MutableList<RemovedAtom>,
    ): ByteArray {
        val rootHeader = readHeader(bytes, 0, bytes.size)
        require(rootHeader.size == bytes.size.toLong()) { "Invalid MP4 container size" }
        val prefixSize = if (rootHeader.type == "meta") 4 else 0
        val childrenStart = rootHeader.headerSize + prefixSize
        require(childrenStart <= bytes.size) { "Invalid MP4 container payload" }
        val childPath = path + rootHeader.type
        val payload = java.io.ByteArrayOutputStream()
        if (prefixSize > 0) payload.write(bytes, rootHeader.headerSize, prefixSize)

        var cursor = childrenStart
        while (cursor < bytes.size) {
            val header = readHeader(bytes, cursor, bytes.size)
            require(header.size >= header.headerSize && cursor + header.size <= bytes.size) {
                "Invalid MP4 child box: ${header.type}"
            }
            val boxEnd = cursor + header.size.toInt()
            val absoluteBoxStart = absoluteStart + cursor
            val isCovr = header.type == "covr" && childPath.takeLast(4) == listOf("moov", "udta", "meta", "ilst")
            if (!isCovr) {
                val raw = bytes.copyOfRange(cursor, boxEnd)
                val updated = when {
                    header.type in CONTAINERS -> editContainer(raw, absoluteBoxStart, childPath, removed)
                    header.type == "stco" -> adjustOffsets(raw, removed, is64Bit = false)
                    header.type == "co64" -> adjustOffsets(raw, removed, is64Bit = true)
                    else -> raw
                }
                payload.write(updated)
            }
            cursor = boxEnd
        }
        require(cursor == bytes.size) { "Misaligned MP4 child boxes" }
        return makeBox(rootHeader.type, payload.toByteArray(), rootHeader.extended)
    }

    private fun adjustOffsets(
        box: ByteArray,
        removed: List<RemovedAtom>,
        is64Bit: Boolean,
    ): ByteArray {
        val header = readHeader(box, 0, box.size)
        val entryCountOffset = header.headerSize + 4
        require(entryCountOffset + 4 <= box.size) { "Invalid MP4 chunk offset table" }
        val count = readUInt(box, entryCountOffset).toInt()
        val entrySize = if (is64Bit) 8 else 4
        val entriesStart = entryCountOffset + 4
        require(entriesStart.toLong() + count.toLong() * entrySize <= box.size) { "Invalid MP4 chunk offsets" }
        val output = box.copyOf()
        repeat(count) { i ->
            val position = entriesStart + i * entrySize
            val offset = if (is64Bit) readULong(output, position) else readUInt(output, position)
            val delta = removed.filter { it.start < offset }.sumOf { it.length }
            if (delta > 0) {
                if (is64Bit) {
                    writeLong(output, position, offset - delta)
                } else {
                    require(offset >= delta) { "Invalid MP4 chunk offset" }
                    writeUInt(output, position, offset - delta)
                }
            }
        }
        return output
    }

    private fun makeBox(type: String, payload: ByteArray, extended: Boolean): ByteArray {
        val headerSize = if (extended) 16 else 8
        val size = payload.size.toLong() + headerSize
        val buffer = ByteBuffer.allocate(size.toInt()).order(ByteOrder.BIG_ENDIAN)
        if (extended) {
            buffer.putInt(1)
            buffer.put(type.toByteArray(Charsets.ISO_8859_1))
            buffer.putLong(size)
        } else {
            require(size <= 0xffff_ffffL) { "MP4 box exceeds 32-bit size" }
            buffer.putInt(size.toInt())
            buffer.put(type.toByteArray(Charsets.ISO_8859_1))
        }
        buffer.put(payload)
        return buffer.array()
    }

    private fun readHeader(bytes: ByteArray, offset: Int, end: Int): BoxHeader {
        require(offset + 8 <= end) { "Truncated MP4 box header" }
        val size32 = readUInt(bytes, offset)
        val type = String(bytes, offset + 4, 4, Charsets.ISO_8859_1)
        return when (size32) {
            0L -> BoxHeader(type, (end - offset).toLong(), 8, false)
            1L -> {
                require(offset + 16 <= end) { "Truncated extended MP4 box header" }
                val size = readULong(bytes, offset + 8)
                require(size <= Int.MAX_VALUE) { "MP4 child box is too large" }
                BoxHeader(type, size, 16, true)
            }
            else -> BoxHeader(type, size32, 8, false)
        }
    }

    private fun readUInt(bytes: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xffff_ffffL

    private fun readULong(bytes: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(bytes, offset, 8).order(ByteOrder.BIG_ENDIAN).long.also {
            require(it >= 0) { "Unsupported MP4 offset above signed 64-bit range" }
        }

    private fun writeUInt(bytes: ByteArray, offset: Int, value: Long) {
        ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).putInt(value.toInt())
    }

    private fun writeLong(bytes: ByteArray, offset: Int, value: Long) {
        ByteBuffer.wrap(bytes, offset, 8).order(ByteOrder.BIG_ENDIAN).putLong(value)
    }

    private fun copyExactly(input: FileInputStream, output: FileOutputStream, count: Long) {
        var remaining = count
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            check(read > 0) { "Unexpected end of MP4 file" }
            output.write(buffer, 0, read)
            remaining -= read
        }
    }

    private fun FileInputStream.skipExactly(count: Long) {
        var remaining = count
        while (remaining > 0) {
            val skipped = skip(remaining)
            if (skipped == 0L) {
                check(read() >= 0) { "Unexpected end of MP4 file" }
                remaining--
            } else {
                remaining -= skipped
            }
        }
    }

    private val CONTAINERS = setOf("moov", "trak", "mdia", "minf", "stbl", "edts", "dinf", "udta", "meta", "ilst")
}
