package com.veritas.musicplayer.library

import androidx.room.withTransaction
import com.veritas.musicplayer.data.AlbumSummaryTuple
import com.veritas.musicplayer.data.EntitySummaryTuple
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.library.export.ExportReport
import com.veritas.musicplayer.library.export.Exporter
import com.veritas.musicplayer.library.export.ImportReport
import com.veritas.musicplayer.library.export.Importer
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortField
import com.veritas.musicplayer.settings.SortPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.InputStream
import java.io.OutputStream

interface LibraryRepository {
    fun songs(sort: SortPreference, filter: SongFilter = SongFilter.All): Flow<List<SongRow>>
    fun albums(sort: SortPreference, artistId: Long? = null): Flow<List<AlbumRow>>
    fun artists(sort: SortPreference): Flow<List<EntityRow>>
    fun genres(sort: SortPreference): Flow<List<EntityRow>>
    fun folder(path: String, sort: SortPreference): Flow<FolderContents>
    fun search(query: String): Flow<SearchResults>
    suspend fun song(id: Long): SongDetail?
    suspend fun album(id: Long): AlbumRow?
    suspend fun artist(id: Long): EntityRow?
    suspend fun genre(id: Long): EntityRow?

    val scanState: StateFlow<ScanState>
    suspend fun scan(trigger: ScanTrigger, forceRescan: Boolean = false): ScanReport
    fun fileIssues(): Flow<List<FileIssue>>
    fun missingCount(): Flow<Int>
    suspend fun countMissingListens(): Int
    suspend fun purgeMissing(): PurgeReport
    suspend fun export(out: OutputStream): ExportReport
    suspend fun import(input: InputStream): ImportReport
}

class RoomLibraryRepository(
    private val database: MusicDatabase,
    private val scanner: LibraryScanner,
    private val settingsStore: SettingsStore,
    private val diagnosticsLog: DiagnosticsLog,
    private val fileMutex: Mutex = Mutex(),
    private val nowMsProvider: () -> Long = System::currentTimeMillis,
) : LibraryRepository {

    private val songDao = database.songDao()
    private val albumDao = database.albumDao()
    private val artistDao = database.artistDao()
    private val genreDao = database.genreDao()
    private val listenDao = database.listenDao()

    private val _scanState = MutableStateFlow<ScanState>(ScanState.Idle)
    override val scanState: StateFlow<ScanState> = _scanState.asStateFlow()

    private val _duplicateIssues = MutableStateFlow<List<FileIssue>>(emptyList())
    private val _missingIdInFileIssues = MutableStateFlow<List<FileIssue>>(emptyList())
    private val _unreadableIssues = MutableStateFlow<List<FileIssue>>(emptyList())

    override fun songs(sort: SortPreference, filter: SongFilter): Flow<List<SongRow>> {
        val baseFlow = when (filter) {
            SongFilter.All -> songDao.observeActiveSongs()
            is SongFilter.Album -> songDao.observeByAlbum(filter.albumId)
            is SongFilter.Artist -> songDao.observeByArtist(filter.artistId)
            is SongFilter.Genre -> songDao.observeByGenre(filter.genreId)
        }
        val listenTotalsFlow = if (sort.field == SortField.TOTAL_LISTEN_TIME && filter !is SongFilter.Album) {
            listenDao.observeSongListenTotals()
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
        return combine(baseFlow, albumDao.observeAll(), listenTotalsFlow) { songs, albums, listenTotals ->
            val albumMap = albums.associateBy { it.id }
            val listenMap = if (listenTotals.isEmpty()) emptyMap() else listenTotals.associate { it.songId to it.totalMs }
            val rows = songs.map {
                it.toSongRow(
                    albumTitle = albumMap[it.albumId]?.title,
                    albumSortKey = albumMap[it.albumId]?.sortKey,
                    totalListenMs = listenMap[it.id] ?: 0L,
                )
            }
            if (filter is SongFilter.Album) {
                // Album detail page preserves disc/track/title order from DAO
                rows
            } else {
                sortSongs(rows, sort)
            }
        }.flowOn(Dispatchers.Default)
    }

    override fun albums(sort: SortPreference, artistId: Long?): Flow<List<AlbumRow>> {
        val source = if (artistId != null) {
            albumDao.observeSummariesForArtist(artistId)
        } else {
            albumDao.observeSummaries()
        }
        return source.map { tuples ->
            sortAlbums(tuples.map { it.toAlbumRow() }, sort)
        }.flowOn(Dispatchers.Default)
    }

    override fun artists(sort: SortPreference): Flow<List<EntityRow>> {
        return combine(artistDao.observeSummaries(), artistDao.observeSongRefs()) { summaries, refs ->
            val refsByEntity = refs.groupBy { it.entityId }
            val rows = summaries.map { tuple ->
                val samples = refsByEntity[tuple.id].orEmpty().take(4).map { it.songId to it.songPath }
                tuple.toEntityRow(samples)
            }
            sortEntities(rows, sort)
        }.flowOn(Dispatchers.Default)
    }

    override fun genres(sort: SortPreference): Flow<List<EntityRow>> {
        return combine(genreDao.observeSummaries(), genreDao.observeSongRefs()) { summaries, refs ->
            val refsByEntity = refs.groupBy { it.entityId }
            val rows = summaries.map { tuple ->
                val samples = refsByEntity[tuple.id].orEmpty().take(4).map { it.songId to it.songPath }
                tuple.toEntityRow(samples)
            }
            sortEntities(rows, sort)
        }.flowOn(Dispatchers.Default)
    }

    override fun folder(path: String, sort: SortPreference): Flow<FolderContents> {
        return combine(
            songDao.observeActiveSongs(),
            albumDao.observeAll(),
            settingsStore.settings,
        ) { songs, albums, settings ->
            val albumMap = albums.associateBy { it.id }
            val songRows = songs.map { it.toSongRow(albumMap[it.albumId]?.title, albumMap[it.albumId]?.sortKey) }
            buildFolderContents(
                currentPath = path,
                allSongs = songRows,
                scanRoots = settings.scanFolders,
                sort = sort,
            )
        }.flowOn(Dispatchers.Default)
    }

    override fun search(query: String): Flow<SearchResults> {
        val escaped = EntityResolver.escapeLike(query)
        if (escaped.isBlank()) {
            return flowOf(SearchResults(query = query))
        }
        return combine(
            songDao.searchActiveSongs(escaped),
            albumDao.observeAll(),
            albumDao.searchSummaries(escaped),
            artistDao.searchSummaries(escaped),
            genreDao.searchSummaries(escaped),
        ) { songs, allAlbums, matchedAlbums, matchedArtists, matchedGenres ->
            val albumMap = allAlbums.associateBy { it.id }
            SearchResults(
                query = query,
                songs = songs.map { it.toSongRow(albumMap[it.albumId]?.title, albumMap[it.albumId]?.sortKey) },
                albums = matchedAlbums.map { it.toAlbumRow() },
                artists = matchedArtists.map { it.toEntityRow(emptyList()) },
                genres = matchedGenres.map { it.toEntityRow(emptyList()) },
            )
        }
    }

    override suspend fun song(id: Long): SongDetail? {
        val entity = songDao.getById(id) ?: return null
        val album = entity.albumId?.let { albumDao.getById(it) }
        val row = entity.toSongRow(album?.title, album?.sortKey)
        val genreDisplay = EntityResolver.resolveList(entity.genreRaw).joinToString(", ") { it.name }
            .takeIf { it.isNotEmpty() }
        return SongDetail(
            song = row,
            fileSize = entity.fileSize,
            format = entity.format,
            genreDisplay = genreDisplay,
            rgTrackGainDb = entity.rgTrackGainDb,
            rgTrackPeak = entity.rgTrackPeak,
            rgAlbumGainDb = entity.rgAlbumGainDb,
            rgAlbumPeak = entity.rgAlbumPeak,
        )
    }

    override suspend fun album(id: Long): AlbumRow? {
        val list = albumDao.observeSummaries().first()
        return list.firstOrNull { it.id == id }?.toAlbumRow()
    }

    override suspend fun artist(id: Long): EntityRow? {
        val summary = artistDao.observeSummaries().first().firstOrNull { it.id == id } ?: return null
        val samples = artistDao.observeSongRefs().first()
            .filter { it.entityId == id }
            .take(4)
            .map { it.songId to it.songPath }
        return summary.toEntityRow(samples)
    }

    override suspend fun genre(id: Long): EntityRow? {
        val summary = genreDao.observeSummaries().first().firstOrNull { it.id == id } ?: return null
        val samples = genreDao.observeSongRefs().first()
            .filter { it.entityId == id }
            .take(4)
            .map { it.songId to it.songPath }
        return summary.toEntityRow(samples)
    }

    override suspend fun scan(trigger: ScanTrigger, forceRescan: Boolean): ScanReport {
        return fileMutex.withLock {
            _scanState.value = ScanState.Running()
            val settings = settingsStore.settings.first()
            val prevUnreadable = _unreadableIssues.value.map { it.path }.toSet()
            val outcome = scanner.runScan(
                scanFolders = settings.scanFolders,
                excludeFolders = settings.excludeFolders,
                previousUnreadablePaths = prevUnreadable,
                forceRescan = forceRescan,
                onProgress = { scanned, total ->
                    _scanState.value = ScanState.Running(scanned, total)
                },
            )
            _duplicateIssues.value = outcome.duplicateIssues
            _missingIdInFileIssues.value = outcome.missingIdInFileIssues
            _unreadableIssues.value = outcome.unreadableIssues
            _scanState.value = ScanState.Completed(outcome.report)
            outcome.report
        }
    }

    override fun fileIssues(): Flow<List<FileIssue>> {
        return combine(
            songDao.observeActiveSongs(),
            _duplicateIssues,
            _missingIdInFileIssues,
            _unreadableIssues,
        ) { activeSongs, duplicates, missingInFile, unreadable ->
            val duplicatePaths = duplicates.mapTo(HashSet()) { it.path }
            val missingInFilePaths = missingInFile.mapTo(HashSet()) { it.path }

            val noIdSongs = activeSongs
                .filter { it.uuid == null && it.path !in duplicatePaths && it.path !in missingInFilePaths }
                .map { s ->
                    FileIssue(
                        type = FileIssueType.NO_SONG_ID,
                        songId = s.id,
                        fileName = File(s.path).name,
                        path = s.path,
                        reason = "File has no SONG_ID tag",
                    )
                }

            buildList {
                addAll(unreadable)
                addAll(duplicates)
                addAll(missingInFile)
                addAll(noIdSongs)
            }
        }
    }

    override fun missingCount(): Flow<Int> = songDao.observeMissingCount()

    override suspend fun countMissingListens(): Int = listenDao.countForMissingSongs()

    override suspend fun purgeMissing(): PurgeReport {
        return fileMutex.withLock {
            database.withTransaction {
                val listens = listenDao.countForMissingSongs()
                val songs = songDao.deleteMissing()
                albumDao.deleteOrphaned()
                artistDao.deleteOrphaned()
                genreDao.deleteOrphaned()
                diagnosticsLog.log(
                    DiagnosticCategory.SCAN,
                    "Purged $songs missing songs and $listens listen records",
                )
                PurgeReport(deletedSongs = songs, deletedListens = listens)
            }
        }
    }

    private val exporter by lazy { Exporter(database) }
    private val importer by lazy { Importer(database) }

    override suspend fun export(out: OutputStream): ExportReport = exporter.export(out)

    override suspend fun import(input: InputStream): ImportReport = importer.import(input)

    companion object {
        internal fun SongEntity.toSongRow(
            albumTitle: String?,
            albumSortKey: String?,
            totalListenMs: Long = 0L,
        ): SongRow {
            val names = artistRaw?.split(',')
                ?.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
                ?: emptyList()
            val display = if (names.isEmpty()) "Unknown" else names.joinToString(", ")
            val artistLower = display.lowercase()
            val artistSort = if (artistLower.startsWith("the ") && artistLower.length > 4) {
                artistLower.substring(4)
            } else {
                artistLower
            }
            return SongRow(
                id = id,
                uuid = uuid,
                path = path,
                folder = folder,
                title = title,
                artistDisplay = display,
                artistNames = names,
                albumTitle = albumTitle,
                albumId = albumId,
                trackNo = trackNo,
                discNo = discNo,
                year = year,
                durationMs = durationMs,
                dateCreated = dateAdded,
                dateModified = fileModified,
                sortKey = sortKey,
                artistSortKey = artistSort,
                albumSortKey = albumSortKey ?: "",
                totalListenMs = totalListenMs,
            )
        }

        private fun AlbumSummaryTuple.toAlbumRow(): AlbumRow = AlbumRow(
            id = id,
            title = title,
            albumArtist = albumArtist,
            songCount = songCount,
            dateCreated = dateCreated,
            dateModified = dateModified,
            sortKey = sortKey,
            albumArtistSortKey = EntityResolver.sortKey(albumArtist ?: ""),
            representativeSongId = repSongId,
            representativeSongPath = repSongPath,
        )

        private fun EntitySummaryTuple.toEntityRow(samples: List<Pair<Long, String>>): EntityRow =
            EntityRow(
                id = id,
                name = name,
                songCount = songCount,
                dateCreated = dateCreated,
                dateModified = dateModified,
                sortKey = sortKey,
                sampleSongs = samples,
            )

        internal fun songComparator(field: SortField): Comparator<SongRow> = when (field) {
            SortField.TITLE, SortField.NAME -> compareBy { it.sortKey }
            SortField.ARTIST -> compareBy<SongRow> { it.artistSortKey }.thenBy { it.sortKey }
            SortField.ALBUM -> compareBy<SongRow> { it.albumSortKey }.thenBy { it.discNo ?: 0 }.thenBy { it.trackNo ?: 0 }.thenBy { it.sortKey }
            SortField.YEAR -> compareBy<SongRow> { it.year ?: 0 }.thenBy { it.sortKey }
            SortField.DURATION -> compareBy<SongRow> { it.durationMs }.thenBy { it.sortKey }
            SortField.TOTAL_LISTEN_TIME -> compareBy<SongRow> { it.totalListenMs }.thenBy { it.sortKey }
            SortField.DATE_CREATED -> compareBy<SongRow> { it.dateCreated }.thenBy { it.sortKey }
            SortField.DATE_MODIFIED -> compareBy<SongRow> { it.dateModified }.thenBy { it.sortKey }
            else -> compareBy { it.sortKey }
        }

        internal fun sortSongs(rows: List<SongRow>, sort: SortPreference): List<SongRow> {
            val cmp = songComparator(sort.field)
            return if (sort.ascending) rows.sortedWith(cmp) else rows.sortedWith(cmp.reversed())
        }

        internal fun sortAlbums(rows: List<AlbumRow>, sort: SortPreference): List<AlbumRow> {
            val cmp: Comparator<AlbumRow> = when (sort.field) {
                SortField.TITLE, SortField.NAME -> compareBy { it.sortKey }
                SortField.ALBUM_ARTIST -> compareBy<AlbumRow> { it.albumArtistSortKey }.thenBy { it.sortKey }
                SortField.SONG_COUNT -> compareBy<AlbumRow> { it.songCount }.thenBy { it.sortKey }
                SortField.DATE_CREATED -> compareBy<AlbumRow> { it.dateCreated }.thenBy { it.sortKey }
                SortField.DATE_MODIFIED -> compareBy<AlbumRow> { it.dateModified }.thenBy { it.sortKey }
                else -> compareBy { it.sortKey }
            }
            return if (sort.ascending) rows.sortedWith(cmp) else rows.sortedWith(cmp.reversed())
        }

        internal fun sortEntities(rows: List<EntityRow>, sort: SortPreference): List<EntityRow> {
            val cmp: Comparator<EntityRow> = when (sort.field) {
                SortField.NAME, SortField.TITLE -> compareBy { it.sortKey }
                SortField.SONG_COUNT -> compareBy<EntityRow> { it.songCount }.thenBy { it.sortKey }
                SortField.DATE_CREATED -> compareBy<EntityRow> { it.dateCreated }.thenBy { it.sortKey }
                SortField.DATE_MODIFIED -> compareBy<EntityRow> { it.dateModified }.thenBy { it.sortKey }
                else -> compareBy { it.sortKey }
            }
            return if (sort.ascending) rows.sortedWith(cmp) else rows.sortedWith(cmp.reversed())
        }

        internal fun sortFolders(rows: List<FolderRow>, sort: SortPreference): List<FolderRow> {
            // Visual Design Section 4.1: Folders sort by plain lowercase name (not stripping "The ")
            val cmp: Comparator<FolderRow> = when (sort.field) {
                SortField.NAME, SortField.TITLE -> compareBy { it.name.lowercase() }
                SortField.SONG_COUNT -> compareBy<FolderRow> { it.songCount }.thenBy { it.name.lowercase() }
                SortField.DATE_CREATED -> compareBy<FolderRow> { it.dateCreated }.thenBy { it.name.lowercase() }
                SortField.DATE_MODIFIED -> compareBy<FolderRow> { it.dateModified }.thenBy { it.name.lowercase() }
                else -> compareBy { it.name.lowercase() }
            }
            return if (sort.ascending) rows.sortedWith(cmp) else rows.sortedWith(cmp.reversed())
        }

        internal fun buildFolderContents(
            currentPath: String,
            allSongs: List<SongRow>,
            scanRoots: Set<String>,
            sort: SortPreference,
        ): FolderContents {
            fun norm(p: String): String = p.replace('\\', '/').trimEnd('/')
            val normCurrent = norm(currentPath)

            if (normCurrent.isEmpty()) {
                val roots = if (scanRoots.isNotEmpty()) {
                    scanRoots.map(::norm).distinct()
                } else {
                    allSongs.map { norm(it.folder) }.distinct()
                }
                val rootRows = roots.mapNotNull { root ->
                    val matching = allSongs.filter { s ->
                        val sf = norm(s.folder)
                        sf == root || sf.startsWith("$root/")
                    }
                    if (matching.isEmpty() && scanRoots.isEmpty()) return@mapNotNull null
                    FolderRow(
                        path = root,
                        name = root.substringAfterLast('/').ifEmpty { root },
                        songCount = matching.size,
                        dateCreated = matching.maxOfOrNull { it.dateCreated } ?: 0L,
                        dateModified = matching.maxOfOrNull { it.dateModified } ?: 0L,
                        representativeSongId = matching.firstOrNull()?.id,
                        representativeSongPath = matching.firstOrNull()?.path,
                    )
                }
                return FolderContents(
                    currentPath = "",
                    displayName = "Folders",
                    parentPath = null,
                    subfolders = sortFolders(rootRows, sort),
                    songs = emptyList(),
                )
            }

            val prefix = "$normCurrent/"
            val directSongs = allSongs.filter { norm(it.folder) == normCurrent }
            val descendantSongs = allSongs.filter { norm(it.folder).startsWith(prefix) }

            val childFolderPaths = descendantSongs
                .map { s ->
                    val rel = norm(s.folder).removePrefix(prefix)
                    val firstSegment = rel.substringBefore('/')
                    "$normCurrent/$firstSegment"
                }
                .distinct()

            val subfolders = childFolderPaths.map { childPath ->
                val childPrefix = "$childPath/"
                val songsInChild = descendantSongs.filter { s ->
                    val sf = norm(s.folder)
                    sf == childPath || sf.startsWith(childPrefix)
                }
                FolderRow(
                    path = childPath,
                    name = childPath.substringAfterLast('/'),
                    songCount = songsInChild.size,
                    dateCreated = songsInChild.maxOfOrNull { it.dateCreated } ?: 0L,
                    dateModified = songsInChild.maxOfOrNull { it.dateModified } ?: 0L,
                    representativeSongId = songsInChild.firstOrNull()?.id,
                    representativeSongPath = songsInChild.firstOrNull()?.path,
                )
            }

            val normRoots = scanRoots.map(::norm).toSet()
            val parentPath = if (normCurrent in normRoots) {
                ""
            } else {
                normCurrent.substringBeforeLast('/', missingDelimiterValue = "")
            }

            return FolderContents(
                currentPath = normCurrent,
                displayName = normCurrent.substringAfterLast('/').ifEmpty { normCurrent },
                parentPath = parentPath,
                subfolders = sortFolders(subfolders, sort),
                songs = sortSongs(directSongs, SortPreference(SortField.TITLE, ascending = true)),
            )
        }
    }
}
