package com.veritas.musicplayer

import android.content.Context
import com.veritas.musicplayer.data.MusicDatabase
import com.veritas.musicplayer.diagnostics.DiagnosticCategory
import com.veritas.musicplayer.diagnostics.DiagnosticsLog
import com.veritas.musicplayer.library.CoverCache
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.LibraryScanner
import com.veritas.musicplayer.library.RoomLibraryRepository
import com.veritas.musicplayer.library.ScanCrashGuard
import com.veritas.musicplayer.library.TagEditService
import com.veritas.musicplayer.library.TagEditTarget
import com.veritas.musicplayer.library.playlist.PlaylistRepository
import com.veritas.musicplayer.playback.PlaybackActions
import com.veritas.musicplayer.playback.PlaybackController
import com.veritas.musicplayer.playback.SleepTimerHub
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.tags.FileFingerprint
import com.veritas.musicplayer.tags.SafeTagWriter
import com.veritas.musicplayer.tags.TagLibTagService
import com.veritas.musicplayer.tags.TagService
import kotlinx.coroutines.sync.Mutex

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: MusicDatabase by lazy { MusicDatabase.build(appContext) }
    val diagnosticsLog: DiagnosticsLog by lazy { DiagnosticsLog(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val fileMutex: Mutex = Mutex()
    val sleepTimerHub = SleepTimerHub()
    val playbackController = PlaybackController(context, database, diagnosticsLog, sleepTimerHub)

    val tagService: TagService by lazy {
        TagLibTagService(diagnosticsLog = diagnosticsLog)
    }

    val coverCache: CoverCache by lazy {
        CoverCache(
            cacheDir = appContext.cacheDir,
            tagService = tagService,
        )
    }

    val crashGuard: ScanCrashGuard by lazy {
        ScanCrashGuard(stateDir = appContext.filesDir)
    }

    val scanner: LibraryScanner by lazy {
        LibraryScanner(
            database = database,
            tagService = tagService,
            crashGuard = crashGuard,
            diagnosticsLog = diagnosticsLog,
            coverCache = coverCache,
        )
    }

    val libraryRepository: LibraryRepository by lazy {
        RoomLibraryRepository(
            database = database,
            scanner = scanner,
            settingsStore = settingsStore,
            diagnosticsLog = diagnosticsLog,
            fileMutex = fileMutex,
        )
    }

    val playbackActions: PlaybackActions by lazy {
        playbackController
    }

    val safeTagWriter: SafeTagWriter by lazy {
        SafeTagWriter(tagService)
    }

    val tagEditService: TagEditService by lazy {
        TagEditService(
            fileMutex = fileMutex,
            loadSong = { id ->
                database.songDao().getById(id)?.let { song ->
                    TagEditTarget(song.path, FileFingerprint(song.fileSize, song.fileModified))
                }
            },
            write = safeTagWriter::write,
            readTags = tagService::read,
            reindex = scanner::reindexAfterEdit,
            invalidateCover = coverCache::invalidateSong,
            log = { diagnosticsLog.log(DiagnosticCategory.TAG_WRITE, it) },
        )
    }

    val playlistRepository: PlaylistRepository by lazy { PlaylistRepository(database) }
}
