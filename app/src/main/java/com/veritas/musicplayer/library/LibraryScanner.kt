package com.veritas.musicplayer.library

import androidx.room.withTransaction
import com.veritas.musicplayer.data.AlbumEntity
import com.veritas.musicplayer.data.ArtistEntity
import com.veritas.musicplayer.data.GenreEntity
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongArtistCrossRef
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.data.SongGenreCrossRef
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.tags.AudioFileTags
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.SafeTagWriter
import com.veritas.musicplayer.tags.TagReadResult
import com.veritas.musicplayer.tags.TagService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

class LibraryScanner(
    private val database: MusicDatabase,
    private val tagService: TagService,
    private val crashGuard: ScanCrashGuard,
    private val diagnosticsLog: DiagnosticsLog,
    private val coverCache: CoverCache? = null,
    private val tagReadTimeoutMs: Long = DEFAULT_TAG_READ_TIMEOUT_MS,
    private val nowMsProvider: () -> Long = System::currentTimeMillis,
) {
    data class ScanOutcome(
        val report: ScanReport,
        val duplicateIssues: List<FileIssue>,
        val missingIdInFileIssues: List<FileIssue>,
        val unreadableIssues: List<FileIssue>,
    )

    private data class CandidateFile(
        val path: String,
        val folder: String,
        val fileName: String,
        val format: String,
        val fileSize: Long,
        val fileModified: Long,
    )

    private data class ParsedFile(
        val candidate: CandidateFile,
        val tags: AudioFileTags,
    )

    suspend fun runScan(
        scanFolders: Set<String>,
        excludeFolders: Set<String>,
        previousUnreadablePaths: Set<String>,
        forceRescan: Boolean = false,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
    ): ScanOutcome = withContext(Dispatchers.IO) {
        val nowMs = nowMsProvider()
        val staleCrashes = crashGuard.recoverStaleMarkers()
        for (staleCrash in staleCrashes) {
            diagnosticsLog.log(
                DiagnosticCategory.ERROR,
                "Recovered stale crash marker for ${staleCrash.path}",
            )
        }

        val unreadableIssues = Collections.synchronizedList(mutableListOf<FileIssue>())
        val duplicateIssues = mutableListOf<FileIssue>()
        val missingIdInFileIssues = mutableListOf<FileIssue>()

        if (scanFolders.isEmpty()) {
            return@withContext ScanOutcome(
                report = ScanReport(),
                duplicateIssues = emptyList(),
                missingIdInFileIssues = emptyList(),
                unreadableIssues = emptyList(),
            )
        }

        val normalizedExcludes = excludeFolders.map { normalizePath(it) }.toSet()
        val candidates = ArrayList<CandidateFile>()
        val oldTempFiles = ArrayList<File>()
        val unreadableFolders = ArrayList<String>()

        for (root in scanFolders) {
            val rootFile = File(root)
            val entries = if (rootFile.exists() && rootFile.isDirectory && rootFile.canRead()) {
                rootFile.listFiles()
            } else {
                null
            }
            if (entries == null) {
                unreadableFolders.add(root)
                diagnosticsLog.log(DiagnosticCategory.ERROR, "Couldn't read folder $root")
                continue
            }
            collectFiles(
                dir = rootFile,
                excludes = normalizedExcludes,
                visitedCanonical = HashSet(),
                outCandidates = candidates,
                outOldTemps = oldTempFiles,
                nowMs = nowMs,
            )
        }

        val songDao = database.songDao()
        val existingSongs = songDao.getAllSongs()
        val existingByPath = existingSongs.associateBy { it.path }.toMutableMap()
        val existingByUuid = existingSongs.mapNotNull { s -> s.uuid?.let { it to s } }
            .toMap()
            .toMutableMap()

        val toRead = ArrayList<CandidateFile>()
        val toUnmarkMissing = ArrayList<SongEntity>()
        var skippedUnchanged = 0

        for (candidate in candidates) {
            val existing = existingByPath[candidate.path]
            val wasUnreadable = candidate.path in previousUnreadablePaths
            if (!forceRescan &&
                existing != null &&
                existing.fileSize == candidate.fileSize &&
                existing.fileModified == candidate.fileModified &&
                !wasUnreadable
            ) {
                if (existing.isMissing) {
                    toUnmarkMissing.add(existing)
                } else {
                    skippedUnchanged++
                }
            } else {
                toRead.add(candidate)
            }
        }

        val parsedFiles = Collections.synchronizedList(ArrayList<ParsedFile>(toRead.size))
        val totalToProcess = toRead.size
        onProgress(0, totalToProcess)

        if (totalToProcess > 0) {
            val nextIndex = AtomicInteger(0)
            val completedCount = AtomicInteger(0)
            val workerCount = minOf(READ_WORKERS, totalToProcess)
            coroutineScope {
                (0 until workerCount).map { slot ->
                    async(Dispatchers.IO) {
                        while (true) {
                            val idx = nextIndex.getAndIncrement()
                            if (idx >= totalToProcess) break
                            val candidate = toRead[idx]

                            val quarantined = crashGuard.isQuarantined(
                                path = candidate.path,
                                fileSize = candidate.fileSize,
                                fileModified = candidate.fileModified,
                            )
                            if (quarantined != null) {
                                unreadableIssues.add(
                                    FileIssue(
                                        type = FileIssueType.UNREADABLE,
                                        songId = existingByPath[candidate.path]?.id,
                                        fileName = candidate.fileName,
                                        path = candidate.path,
                                        reason = quarantined.reason,
                                    ),
                                )
                                onProgress(completedCount.incrementAndGet(), totalToProcess)
                                continue
                            }

                            crashGuard.markReading(
                                path = candidate.path,
                                fileSize = candidate.fileSize,
                                fileModified = candidate.fileModified,
                                slot = slot,
                            )
                            val result = try {
                                withTimeoutOrNull(tagReadTimeoutMs.milliseconds) {
                                    tagService.read(candidate.path)
                                }
                            } finally {
                                crashGuard.clearReading(slot = slot)
                            }

                            when (result) {
                                null -> {
                                    diagnosticsLog.log(DiagnosticCategory.ERROR, "Timed out reading ${candidate.path}")
                                    unreadableIssues.add(
                                        FileIssue(
                                            type = FileIssueType.UNREADABLE,
                                            songId = existingByPath[candidate.path]?.id,
                                            fileName = candidate.fileName,
                                            path = candidate.path,
                                            reason = "Timed out reading audio tags",
                                        ),
                                    )
                                }
                                is TagReadResult.Error -> {
                                    diagnosticsLog.log(DiagnosticCategory.ERROR, "Unreadable ${candidate.path}: ${result.reason}")
                                    unreadableIssues.add(
                                        FileIssue(
                                            type = FileIssueType.UNREADABLE,
                                            songId = existingByPath[candidate.path]?.id,
                                            fileName = candidate.fileName,
                                            path = candidate.path,
                                            reason = result.reason,
                                        ),
                                    )
                                }
                                is TagReadResult.Success -> {
                                    parsedFiles.add(ParsedFile(candidate, result.tags))
                                }
                            }
                            onProgress(completedCount.incrementAndGet(), totalToProcess)
                        }
                    }
                }.awaitAll()
            }
        }

        var addedCount = 0
        var updatedCount = 0
        var movedCount = 0

        if (toUnmarkMissing.isNotEmpty()) {
            database.withTransaction {
                for (song in toUnmarkMissing) {
                    val restored = song.copy(isMissing = false, missingSince = null)
                    songDao.update(restored)
                    existingByPath[restored.path] = restored
                    restored.uuid?.let { existingByUuid[it] = restored }
                    updatedCount++
                }
            }
        }

        val albumIdByKey = database.albumDao().observeAll().first()
            .associate { it.key to it.id }
            .toMutableMap()
        val artistIdByKey = database.artistDao().observeAll().first()
            .associate { it.key to it.id }
            .toMutableMap()
        val genreIdByKey = database.genreDao().observeAll().first()
            .associate { it.key to it.id }
            .toMutableMap()

        for (batch in parsedFiles.chunked(BATCH_SIZE)) {
            database.withTransaction {
                for (parsed in batch) {
                    val c = parsed.candidate
                    val tags = parsed.tags

                    val uuidMatch = tags.uuid?.trim()?.takeIf { it.isNotEmpty() }?.let { existingByUuid[it] }
                    val pathMatch = existingByPath[c.path]
                    val decision = IdentityResolver.resolve(
                        filePath = c.path,
                        fileUuid = tags.uuid,
                        existingByUuid = uuidMatch?.let { ExistingSongRef(it.id, it.uuid, it.path) },
                        existingByPath = pathMatch?.let { ExistingSongRef(it.id, it.uuid, it.path) },
                        uuidTargetFileExists = uuidMatch?.let { File(it.path).exists() } ?: false,
                    )

                    val effectiveTitle = tags.title?.takeIf { it.isNotBlank() }
                        ?: c.fileName.substringBeforeLast('.')
                    val albumId = resolveAlbumId(tags.album, tags.albumArtist, c.folder, albumIdByKey)
                    val resolvedArtists = EntityResolver.resolveList(tags.artistRaw)
                    val resolvedGenres = EntityResolver.resolveList(tags.genreRaw)
                    val searchText = EntityResolver.searchText(
                        effectiveTitle,
                        tags.artistRaw,
                        tags.album,
                        tags.genreRaw,
                    )
                    val sortKey = EntityResolver.sortKey(effectiveTitle)

                    val savedSong: SongEntity = when (decision) {
                        is IdentityResolution.UpdateSameSong -> {
                            val current = existingByPath[decision.song.path] ?: existingByUuid.getValue(decision.song.uuid!!)
                            val updated = current.applyScannedTags(
                                c = c,
                                tags = tags,
                                uuid = current.uuid,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                            )
                            songDao.update(updated)
                            coverCache?.invalidateSong(updated.id)
                            updatedCount++
                            updated
                        }

                        is IdentityResolution.DuplicateId -> {
                            duplicateIssues.add(
                                FileIssue(
                                    type = FileIssueType.DUPLICATE_SONG_ID,
                                    songId = decision.existingAtCurrentPath?.id,
                                    fileName = c.fileName,
                                    path = c.path,
                                    reason = "Duplicate SONG_ID matches ${decision.conflictingSong.path}",
                                ),
                            )
                            val existingAtPath = existingByPath[c.path]
                            if (existingAtPath != null) {
                                val updated = existingAtPath.applyScannedTags(
                                    c = c,
                                    tags = tags,
                                    uuid = null,
                                    effectiveTitle = effectiveTitle,
                                    albumId = albumId,
                                    searchText = searchText,
                                    sortKey = sortKey,
                                )
                                songDao.update(updated)
                                coverCache?.invalidateSong(updated.id)
                                updatedCount++
                                updated
                            } else {
                                val inserted = buildNewSongEntity(
                                    c = c,
                                    tags = tags,
                                    uuid = null,
                                    effectiveTitle = effectiveTitle,
                                    albumId = albumId,
                                    searchText = searchText,
                                    sortKey = sortKey,
                                    nowMs = nowMs,
                                )
                                val id = songDao.insert(inserted)
                                addedCount++
                                inserted.copy(id = id)
                            }
                        }

                        is IdentityResolution.Moved -> {
                            val current = existingByPath.remove(decision.song.path) ?: uuidMatch!!
                            val updated = current.applyScannedTags(
                                c = c,
                                tags = tags,
                                uuid = current.uuid,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                            )
                            songDao.update(updated)
                            coverCache?.invalidateSong(updated.id)
                            movedCount++
                            updated
                        }

                        is IdentityResolution.AdoptUuid -> {
                            val current = existingByPath.getValue(decision.song.path)
                            val updated = current.applyScannedTags(
                                c = c,
                                tags = tags,
                                uuid = decision.newUuid,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                            )
                            songDao.update(updated)
                            coverCache?.invalidateSong(updated.id)
                            updatedCount++
                            updated
                        }

                        is IdentityResolution.MissingIdInFile -> {
                            missingIdInFileIssues.add(
                                FileIssue(
                                    type = FileIssueType.NO_SONG_ID,
                                    songId = decision.song.id,
                                    fileName = c.fileName,
                                    path = c.path,
                                    reason = "SONG_ID missing in file",
                                ),
                            )
                            val current = existingByPath.getValue(decision.song.path)
                            val updated = current.applyScannedTags(
                                c = c,
                                tags = tags,
                                uuid = current.uuid,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                            )
                            songDao.update(updated)
                            coverCache?.invalidateSong(updated.id)
                            updatedCount++
                            updated
                        }

                        is IdentityResolution.NewSong -> {
                            val inserted = buildNewSongEntity(
                                c = c,
                                tags = tags,
                                uuid = decision.uuid,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                                nowMs = nowMs,
                            )
                            val id = songDao.insert(inserted)
                            addedCount++
                            inserted.copy(id = id)
                        }

                        IdentityResolution.NewSongNoId -> {
                            val inserted = buildNewSongEntity(
                                c = c,
                                tags = tags,
                                uuid = null,
                                effectiveTitle = effectiveTitle,
                                albumId = albumId,
                                searchText = searchText,
                                sortKey = sortKey,
                                nowMs = nowMs,
                            )
                            val id = songDao.insert(inserted)
                            addedCount++
                            inserted.copy(id = id)
                        }
                    }

                    existingByPath[savedSong.path] = savedSong
                    savedSong.uuid?.let { existingByUuid[it] = savedSong }

                    replaceArtistLinks(savedSong.id, resolvedArtists, artistIdByKey)
                    replaceGenreLinks(savedSong.id, resolvedGenres, genreIdByKey)
                }
            }
        }

        // Step 6: mark missing + delete orphaned entities + clean up old temp files
        val foundPaths = candidates.mapTo(HashSet(candidates.size)) { it.path }
        val skipMissingPass = unreadableFolders.isNotEmpty() ||
            (candidates.isEmpty() && existingSongs.isNotEmpty())

        var markedMissingCount = 0
        database.withTransaction {
            if (!skipMissingPass) {
                for (song in existingByPath.values) {
                    if (!song.isMissing && song.path !in foundPaths) {
                        songDao.update(song.copy(isMissing = true, missingSince = nowMs))
                        markedMissingCount++
                    }
                }
            }
            database.albumDao().deleteOrphaned()
            database.artistDao().deleteOrphaned()
            database.genreDao().deleteOrphaned()
        }

        for (tempFile in oldTempFiles) {
            runCatching { tempFile.delete() }
        }
        coverCache?.clearNoCoverCache()

        val report = ScanReport(
            scannedFiles = candidates.size,
            addedCount = addedCount,
            updatedCount = updatedCount,
            movedCount = movedCount,
            skippedUnchanged = skippedUnchanged,
            markedMissingCount = markedMissingCount,
            unreadableCount = unreadableIssues.size,
            unreadableFolders = unreadableFolders,
            skippedMissingPass = skipMissingPass,
        )
        diagnosticsLog.log(
            DiagnosticCategory.SCAN,
            "Scan complete: scanned=${report.scannedFiles}, added=$addedCount, updated=$updatedCount, moved=$movedCount, missing=$markedMissingCount, unreadable=${unreadableIssues.size}",
        )

        ScanOutcome(
            report = report,
            duplicateIssues = duplicateIssues,
            missingIdInFileIssues = missingIdInFileIssues,
            unreadableIssues = unreadableIssues,
        )
    }

    /**
     * Brings the database in line with a file that [SafeTagWriter] just rewrote (design doc 5.4, Flow B
     * step 7). Reuses this class's own helpers so a scan and an edit resolve entities the same way.
     *
     * Does NOT take the file mutex: the caller already holds it. Call it with no other transaction open.
     * The song keeps its id, uuid and dateAdded, so its listens and playlist entries follow it.
     */
    suspend fun reindexAfterEdit(songId: Long, fingerprint: FileFingerprint, tags: AudioFileTags) {
        database.withTransaction {
            val songDao = database.songDao()
            val song = songDao.getById(songId) ?: return@withTransaction
            val file = File(song.path)
            val c = CandidateFile(
                path = song.path,
                folder = song.folder,
                fileName = file.name,
                format = song.format,
                fileSize = fingerprint.size,
                fileModified = fingerprint.modified,
            )
            val effectiveTitle = tags.title?.takeIf { it.isNotBlank() }
                ?: c.fileName.substringBeforeLast('.')

            // Detach first, then drop whatever this edit orphaned, THEN resolve the new names. That way
            // retagging the last "Drake" as "DRAKE" creates a row with the new casing (design doc 5.1.3),
            // while a name still used by other songs keeps its first-seen casing.
            database.artistDao().deleteCrossRefsForSong(songId)
            database.genreDao().deleteCrossRefsForSong(songId)
            songDao.update(song.copy(albumId = null))
            database.albumDao().deleteOrphaned()
            database.artistDao().deleteOrphaned()
            database.genreDao().deleteOrphaned()

            val albumId = resolveAlbumId(tags.album, tags.albumArtist, c.folder, mutableMapOf())
            val updated = song.applyScannedTags(
                c = c,
                tags = tags,
                uuid = song.uuid,
                effectiveTitle = effectiveTitle,
                albumId = albumId,
                searchText = EntityResolver.searchText(effectiveTitle, tags.artistRaw, tags.album, tags.genreRaw),
                sortKey = EntityResolver.sortKey(effectiveTitle),
            )
            songDao.update(updated)
            replaceArtistLinks(songId, EntityResolver.resolveList(tags.artistRaw), mutableMapOf())
            replaceGenreLinks(songId, EntityResolver.resolveList(tags.genreRaw), mutableMapOf())
        }
        coverCache?.invalidateSong(songId)
    }

    private suspend fun resolveAlbumId(
        albumTitle: String?,
        albumArtist: String?,
        folder: String,
        albumIdByKey: MutableMap<String, Long>,
    ): Long? {
        val trimmedTitle = albumTitle?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val key = EntityResolver.albumKey(trimmedTitle, albumArtist, folder)
        albumIdByKey[key]?.let { return it }

        val albumDao = database.albumDao()
        val existing = albumDao.getByKey(key)
        if (existing != null) {
            albumIdByKey[key] = existing.id
            return existing.id
        }

        val entity = AlbumEntity(
            title = trimmedTitle,
            albumArtist = albumArtist?.trim()?.takeIf { it.isNotEmpty() },
            key = key,
            searchText = EntityResolver.searchText(trimmedTitle, albumArtist),
            sortKey = EntityResolver.sortKey(trimmedTitle),
        )
        val id = albumDao.insert(entity)
        albumIdByKey[key] = id
        return id
    }

    private suspend fun replaceArtistLinks(
        songId: Long,
        artists: List<ResolvedEntity>,
        artistIdByKey: MutableMap<String, Long>,
    ) {
        val artistDao = database.artistDao()
        artistDao.deleteCrossRefsForSong(songId)
        if (artists.isEmpty()) return

        val refs = ArrayList<SongArtistCrossRef>(artists.size)
        for (entity in artists) {
            val artistId = artistIdByKey[entity.key] ?: (artistDao.getByKey(entity.key)?.id ?: artistDao.insert(
                ArtistEntity(
                    name = entity.name,
                    key = entity.key,
                    searchText = entity.searchText,
                    sortKey = entity.sortKey,
                ),
            )).also { artistIdByKey[entity.key] = it }
            refs.add(SongArtistCrossRef(songId = songId, artistId = artistId, position = entity.position))
        }
        artistDao.insertCrossRefs(refs)
    }

    private suspend fun replaceGenreLinks(
        songId: Long,
        genres: List<ResolvedEntity>,
        genreIdByKey: MutableMap<String, Long>,
    ) {
        val genreDao = database.genreDao()
        genreDao.deleteCrossRefsForSong(songId)
        if (genres.isEmpty()) return

        val refs = ArrayList<SongGenreCrossRef>(genres.size)
        for (entity in genres) {
            val genreId = genreIdByKey[entity.key] ?: (genreDao.getByKey(entity.key)?.id ?: genreDao.insert(
                GenreEntity(
                    name = entity.name,
                    key = entity.key,
                    searchText = entity.searchText,
                    sortKey = entity.sortKey,
                ),
            )).also { genreIdByKey[entity.key] = it }
            refs.add(SongGenreCrossRef(songId = songId, genreId = genreId, position = entity.position))
        }
        genreDao.insertCrossRefs(refs)
    }

    private fun SongEntity.applyScannedTags(
        c: CandidateFile,
        tags: AudioFileTags,
        uuid: String?,
        effectiveTitle: String,
        albumId: Long?,
        searchText: String,
        sortKey: String,
    ): SongEntity = copy(
        uuid = uuid,
        path = c.path,
        folder = c.folder,
        fileSize = c.fileSize,
        fileModified = c.fileModified,
        format = c.format,
        durationMs = tags.durationMs,
        title = effectiveTitle,
        albumId = albumId,
        trackNo = tags.trackNo,
        discNo = tags.discNo,
        year = tags.year,
        artistRaw = tags.artistRaw,
        genreRaw = tags.genreRaw,
        rgTrackGainDb = tags.rgTrackGainDb,
        rgTrackPeak = tags.rgTrackPeak,
        rgAlbumGainDb = tags.rgAlbumGainDb,
        rgAlbumPeak = tags.rgAlbumPeak,
        searchText = searchText,
        sortKey = sortKey,
        isMissing = false,
        missingSince = null,
    )

    private fun buildNewSongEntity(
        c: CandidateFile,
        tags: AudioFileTags,
        uuid: String?,
        effectiveTitle: String,
        albumId: Long?,
        searchText: String,
        sortKey: String,
        nowMs: Long,
    ): SongEntity {
        // Visual Design Section 9 & Spike S1: date_added (Date Created) is set once at first sight
        // (using initial file_modified to spread existing library, or first-seen time) and never overwritten.
        val dateCreated = if (c.fileModified > 0L) c.fileModified else nowMs
        return SongEntity(
            uuid = uuid,
            path = c.path,
            folder = c.folder,
            fileSize = c.fileSize,
            fileModified = c.fileModified,
            format = c.format,
            durationMs = tags.durationMs,
            title = effectiveTitle,
            albumId = albumId,
            trackNo = tags.trackNo,
            discNo = tags.discNo,
            year = tags.year,
            artistRaw = tags.artistRaw,
            genreRaw = tags.genreRaw,
            rgTrackGainDb = tags.rgTrackGainDb,
            rgTrackPeak = tags.rgTrackPeak,
            rgAlbumGainDb = tags.rgAlbumGainDb,
            rgAlbumPeak = tags.rgAlbumPeak,
            coverHash = null,
            searchText = searchText,
            sortKey = sortKey,
            dateAdded = dateCreated,
            isMissing = false,
            missingSince = null,
        )
    }

    private fun collectFiles(
        dir: File,
        excludes: Set<String>,
        visitedCanonical: MutableSet<String>,
        outCandidates: MutableList<CandidateFile>,
        outOldTemps: MutableList<File>,
        nowMs: Long,
    ) {
        val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: return
        if (!visitedCanonical.add(canonical)) return
        if (isExcluded(dir.absolutePath, excludes)) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) {
                // Leftover temp copy from an interrupted tag write (hidden, so never scanned).
                if (child.isFile && SafeTagWriter.TEMP_MARKER in name &&
                    nowMs - child.lastModified() > TEMP_CLEANUP_AGE_MS
                ) {
                    outOldTemps.add(child)
                }
                continue
            }
            if (child.isDirectory) {
                collectFiles(child, excludes, visitedCanonical, outCandidates, outOldTemps, nowMs)
            } else if (child.isFile) {
                if (name.endsWith(".tmp", ignoreCase = true)) {
                    if (nowMs - child.lastModified() > TEMP_CLEANUP_AGE_MS) {
                        outOldTemps.add(child)
                    }
                    continue
                }
                val ext = child.extension.lowercase()
                if (ext in SUPPORTED_EXTENSIONS) {
                    outCandidates.add(
                        CandidateFile(
                            path = child.absolutePath,
                            folder = child.parent ?: "",
                            fileName = name,
                            format = ext,
                            fileSize = child.length(),
                            fileModified = child.lastModified(),
                        ),
                    )
                }
            }
        }
    }

    private fun isExcluded(path: String, excludes: Set<String>): Boolean {
        val norm = normalizePath(path)
        return excludes.any { ex -> norm == ex || norm.startsWith("$ex/") }
    }

    private fun normalizePath(path: String): String =
        path.replace('\\', '/').trimEnd('/')

    companion object {
        const val BATCH_SIZE = 200
        const val READ_WORKERS = 4
        const val DEFAULT_TAG_READ_TIMEOUT_MS = 10_000L
        private const val TEMP_CLEANUP_AGE_MS = 60L * 60L * 1000L
        val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "mp4", "flac", "ogg", "opus", "wav")
    }
}
