# Milestone Progress & Implementation Log

**Project:** Music Player (Android)
**Design Doc:** [android-music-player-design.md](android-music-player-design.md)
**Visual Design Doc:** [android-music-player-visual-design.md](android-music-player-visual-design.md)
**Spike Results:** [spike-results.md](spike-results.md)
**Last Updated:** 2026-12-15

---

## Milestone Overview

| # | Milestone | Status | Notes |
|---|---|---|---|
| M0 | Spikes | Completed | S1 (TagLib), S2 (Media3 EQ), S3 (Playback shell) complete; S4 (Crossfade) deferred until after M6 |
| M1 | Foundations | Completed | Schema v1 exported, pure logic + unit tests + boundary test passing |
| M2 | Scan and browse | Completed | TagService, CoverCache, Scanner w/ crash guard, Library/Detail/Search/Settings/Issues UI |
| M3 | Playback core | Completed | Media3 service, queue/restore, Mini Player, Now Playing, Queue, First-run wizard |
| M4 | Export and import | Completed | Export/import v1 JSON, scheduled export w/ retention, Settings Data UI, instrumented round-trip tests |
| M5 | Stats | Completed | Recorder, listen writer, range/ranking queries, Stats screen, artist/genre drill-down; Media3 callback order confirmed on device |
| M6 | Sound | Completed | 10-band EQ, preamp, limiter, ReplayGain, presets, Sound page; crossfade row waits for spike S4 |
| M7 | Focus and extras | Completed | Sleep timer (minutes, end of track) with countdown on the Now Playing icon; focus decisions extracted into a pure, tested `FocusPolicy` |
| M8 | Tag editor | Completed | Safe write (temp copy, verify, rename) over TagLib, `TagEditService` with DB re-derive, editor screen with live split chips and autocomplete, batch edit, cover keep/remove/replace |
| M9 | Playlists | Completed | Playlist data layer with duplicates allowed and a remove-duplicates action, missing-song entries kept and shown dimmed, shared name rules with the EQ presets, Playlists tab, playlist page with sorting, add-to-playlist sheet |
| M10 | Crossfade | Not started | Optional, pending spike S4 |
| M11 | Hardening | Not started | |

---

## M1: Foundations

**Status:** Completed (2026-12-07)

### Implemented

1. **Build, Manifest & Dependencies**
   - Added KSP (`2.2.10-2.0.2`), Room (`2.7.1`), DataStore Preferences (`1.1.4`), and `kotlinx-coroutines-test` (`1.10.2`) in [gradle/libs.versions.toml](../gradle/libs.versions.toml), [build.gradle.kts](../build.gradle.kts), and [app/build.gradle.kts](../app/build.gradle.kts).
   - Configured `debug` build with `applicationIdSuffix = ".debug"` (Section 7.4) and Room schema export to `app/schemas`.
   - Set `android:allowBackup="false"` in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) (C2) and kept `INTERNET` permission absent (NFR-6).
   - Enabled `android.disallowKotlinSourceSets=false` in [gradle.properties](../gradle.properties) for KSP compatibility with AGP built-in Kotlin.

2. **Room Schema, DAOs & Pre-Migration Backup**
   - Entities in [LibraryEntities.kt](../app/src/main/java/com/veritas/musicplayer/data/LibraryEntities.kt) (`album`, `song`, `artist`, `genre`, `song_artist`, `song_genre`) and [AppEntities.kt](../app/src/main/java/com/veritas/musicplayer/data/AppEntities.kt) (`listen`, `playlist`, `playlist_item` including `added_at` with `(playlist_id, added_at)` index, `queue_item`, `playback_state`, `eq_preset`) with unique indexes, foreign keys, and cascade deletes.
   - DAOs in [Daos.kt](../app/src/main/java/com/veritas/musicplayer/data/Daos.kt) (`SongDao`, `AlbumDao`, `ArtistDao`, `GenreDao`, `ListenDao`, `PlaylistDao`, `QueueDao`, `EqPresetDao`), with `key` backtick-quoted in SQL queries.
   - [MusicDatabase.kt](../app/src/main/java/com/veritas/musicplayer/data/MusicDatabase.kt) (`version = 1`, `exportSchema = true`, no destructive fallback, `backupIfMigrationNeeded` helper).
   - Exported Room schema v1 committed at [app/schemas/com.veritas.musicplayer.data.MusicDatabase/1.json](../app/schemas/com.veritas.musicplayer.data.MusicDatabase/1.json).

3. **Entity Resolver & Song Identity Rules**
   - [EntityResolver.kt](../app/src/main/java/com/veritas/musicplayer/library/EntityResolver.kt): comma splitting, whitespace collapsing, NFC normalization, locale-independent case-insensitive matching without accent folding, deduplication keeping first-seen position, album key derivation, accent-folded `searchText`, NFC `sortKey` (stripping leading `"The "` when non-empty remainder remains, per Visual Design Section 9), and `LIKE` wildcard escaping (`escapeLike`).
   - [IdentityResolver.kt](../app/src/main/java/com/veritas/musicplayer/library/IdentityResolver.kt): pure decision logic covering all 7 `SONG_ID`/path identity cases (`UpdateSameSong`, `DuplicateId`, `Moved`, `AdoptUuid`, `NewSong`, `MissingIdInFile`, `NewSongNoId`).

4. **Settings Store & Diagnostics Log**
   - [AppSettings.kt](../app/src/main/java/com/veritas/musicplayer/settings/AppSettings.kt) and [SettingsStore.kt](../app/src/main/java/com/veritas/musicplayer/settings/SettingsStore.kt): DataStore Preferences store with design-doc defaults, range clamping (EQ ±12 dB, duck volume 0–100%, grid columns 2–4), and visual/sort preferences (`libraryViewMode`, `gridColumnCount`, `fontChoice`, per-tab `tabSorts`).
   - [DiagnosticsLog.kt](../app/src/main/java/com/veritas/musicplayer/diagnostics/DiagnosticsLog.kt): thread-safe, file-backed rolling log capped at 500 events (`diagnostics.log`).

5. **Visual Design Section 9 Spike Check**
   - Tested `BasicFileAttributes.creationTime()` on Android 14 shared storage (`emulator-5554`): `creationTime()` mirrors `lastModifiedTime()` both before and after a rename-over write (see [spike-results.md](spike-results.md)).

5. **Unit & Architecture Boundary Tests**
   - [ArchitectureBoundaryTest.kt](../app/src/test/java/com/veritas/musicplayer/ArchitectureBoundaryTest.kt): enforces component package dependency boundaries (C10) and manifest rules (no `INTERNET` permission, `allowBackup="false"`).
   - [EntityResolverTest.kt](../app/src/test/java/com/veritas/musicplayer/library/EntityResolverTest.kt) (7 tests).
   - [IdentityResolverTest.kt](../app/src/test/java/com/veritas/musicplayer/library/IdentityResolverTest.kt) (1 test covering all 7 cases).
   - [DiagnosticsLogTest.kt](../app/src/test/java/com/veritas/musicplayer/diagnostics/DiagnosticsLogTest.kt) (1 test).
   - [SettingsStoreTest.kt](../app/src/test/java/com/veritas/musicplayer/settings/SettingsStoreTest.kt) (1 test).

### Verification
- `.\gradlew.bat testDebugUnitTest --no-configuration-cache` passed (`BUILD SUCCESSFUL`, 18/18 unit tests passing across 8 test suites, 0 failures, 0 skipped).

---

## M2: Scan and browse

**Status:** Completed (2026-12-08)

### Implemented

1. **Fonts, Icons & Theme**
   - Bundled Barlow Condensed (`Regular`, `Medium`, `SemiBold`) in `app/src/main/res/font/`.
   - Added `material-icons-extended`, `lifecycle-runtime-compose`, and `lifecycle-viewmodel-compose` in [gradle/libs.versions.toml](../gradle/libs.versions.toml) and [app/build.gradle.kts](../app/build.gradle.kts).
   - Configured the fixed `#d36b73`-seeded Material 3 light/dark palette and typography (`BarlowCondensedFontFamily` / `System`) in [Color.kt](../app/src/main/java/com/veritas/musicplayer/ui/theme/Color.kt), [Type.kt](../app/src/main/java/com/veritas/musicplayer/ui/theme/Type.kt), and [Theme.kt](../app/src/main/java/com/veritas/musicplayer/ui/theme/Theme.kt).

2. **TagService & CoverCache**
   - [TagService.kt](../app/src/main/java/com/veritas/musicplayer/tags/TagService.kt) and [TagLibTagService.kt](../app/src/main/java/com/veritas/musicplayer/tags/TagLibTagService.kt): TagLib (`1.0.6`) metadata reader + `MediaExtractor` duration, ReplayGain parsing, multi-value tag joining, and 20 MB embedded cover read cap.
   - [CoverCache.kt](../app/src/main/java/com/veritas/musicplayer/library/CoverCache.kt): lazy square center-cropped thumbnails, 2x2 entity collages, bounded full-size cover decoding, and 50 MB LRU disk cache.

3. **Scanner, Crash Guard & LibraryRepository**
   - [ScanCrashGuard.kt](../app/src/main/java/com/veritas/musicplayer/library/ScanCrashGuard.kt): crash marker + quarantine state (`scan_crash_marker.txt`, `scan_quarantine.txt`).
   - [LibraryScanner.kt](../app/src/main/java/com/veritas/musicplayer/library/LibraryScanner.kt): recursive folder enumeration with excludes/hidden/temp skipping, 10 s per-file read timeout, batch Room transactions (200 songs), 7-case `IdentityResolver` integration, `date_added` set once at first sight, and missing-file safety guard.
   - [LibraryRepository.kt](../app/src/main/java/com/veritas/musicplayer/library/LibraryRepository.kt) and [Daos.kt](../app/src/main/java/com/veritas/musicplayer/data/Daos.kt): reactive `Flow` queries, all Visual Design Section 4.1/9 sort modes (ignoring leading `"The "` for songs/albums/artists/genres; plain lowercase for folders), folder hierarchy aggregation, accent-insensitive search, file issues, and missing-song purge.

4. **UI & Navigation**
   - [AppContainer.kt](../app/src/main/java/com/veritas/musicplayer/AppContainer.kt), [MusicPlayerApplication.kt](../app/src/main/java/com/veritas/musicplayer/MusicPlayerApplication.kt), [MainActivity.kt](../app/src/main/java/com/veritas/musicplayer/MainActivity.kt), and [MusicPlayerApp.kt](../app/src/main/java/com/veritas/musicplayer/ui/MusicPlayerApp.kt): floating rounded bottom bar (`Library`, `Playlists`, `Stats`, `Settings`), permission & away-rescan lifecycle hooks, and Section 3.5 back behavior.
   - [LibraryScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/library/LibraryScreen.kt): 5 swipeable tabs (`Songs`, `Albums`, `Artists`, `Genres`, `Folders`), list & 2–4 column grid modes, sort bottom sheet, ordered multi-select with numbered badges, permission prompt, and scan progress/error banners.
   - [DetailScreens.kt](../app/src/main/java/com/veritas/musicplayer/ui/library/DetailScreens.kt), [SearchScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/search/SearchScreen.kt), and [SettingsScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/settings/SettingsScreen.kt): Album/Artist/Genre detail pages with 16:9 blurred/cropped art, grouped search, Settings (scan folders, audio focus, appearance, missing-song purge), Files with issues, and Diagnostics log viewer/share.

### Verification
- `.\gradlew.bat testDebugUnitTest --no-configuration-cache --no-daemon` passed (23/23 unit tests passing across 11 test suites, 0 failures, 0 skipped), including new tests in [TagLibPropertyParserTest.kt](../app/src/test/java/com/veritas/musicplayer/tags/TagLibPropertyParserTest.kt), [ScanCrashGuardTest.kt](../app/src/test/java/com/veritas/musicplayer/library/ScanCrashGuardTest.kt), and [LibrarySortingAndFolderTest.kt](../app/src/test/java/com/veritas/musicplayer/library/LibrarySortingAndFolderTest.kt).
- `.\gradlew.bat assembleDebug --no-configuration-cache --no-daemon` passed (`BUILD SUCCESSFUL`).

---

## M3: Playback core

**Status:** Completed (2026-12-08)

### Implemented

1. **Media3 Playback Service & Media Button Resumption**
   - [MusicPlaybackService.kt](../app/src/main/java/com/veritas/musicplayer/playback/MusicPlaybackService.kt) and [AndroidManifest.xml](../app/src/main/AndroidManifest.xml): `MediaSessionService` with `ExoPlayer` (`handleAudioFocus = false`), custom audio focus listener honoring `FocusSettings` (permanent loss: `PAUSE` or `IGNORE`; transient loss: `PAUSE` or `IGNORE`; duckable loss: `DUCK`, `PAUSE`, or `IGNORE` with configurable `duckVolumePercent`; `resumeAfterInterruption`), `ACTION_AUDIO_BECOMING_NOISY` headset unplug handling, `MediaSession` activity intent, `MediaSession.Callback.onPlaybackResumption` restoring `queue_item` + `playback_state` from Room, notification/system commands restricted to previous/play-pause/next, custom session commands for focus denial (`ACTION_AUDIO_FOCUS_DENIED`) and track playback error (`ACTION_TRACK_ERROR`), and automatic skip-to-next on playback error.
   - Added `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permission and moved `MediaSessionService` / `MEDIA_BUTTON` intent-filters in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) to `MusicPlaybackService`.

2. **Playback Controller, Queue Persistence & Cover Content Provider**
   - [PlaybackModels.kt](../app/src/main/java/com/veritas/musicplayer/playback/PlaybackModels.kt), [PlaybackMediaHelper.kt](../app/src/main/java/com/veritas/musicplayer/playback/PlaybackMediaHelper.kt), and [PlaybackController.kt](../app/src/main/java/com/veritas/musicplayer/playback/PlaybackController.kt): `PlaybackActions` implementation supporting `play` (preserving current song at index 0 via `QueueLogic.shuffleKeepingCurrent`), `enqueue` (`NEXT`/`END`), `moveQueueItem`, `removeQueueItem`, `clearQueue`, `togglePlayPause`, `seekTo`, `seekToQueueIndex`, `skipToNext`, `skipToPrevious` (resets to start if >3s into track), `toggleShuffle` (persisting original track order for seamless un-shuffling), `cycleRepeatMode` (`OFF` -> `ALL` -> `ONE`), and `setPlaybackSpeed` (0.5x–2.5x), with `events` `SharedFlow` for UI event notifications (`PlaybackEvent.AudioFocusDenied`, `PlaybackEvent.TrackPlaybackError`).
   - Debounced `queue_item` / `playback_state` persistence in [Daos.kt](../app/src/main/java/com/veritas/musicplayer/data/Daos.kt) and startup queue restoration.
   - [CoverContentProvider.kt](../app/src/main/java/com/veritas/musicplayer/CoverContentProvider.kt): Content provider (`content://${applicationId}.covers/${songId}`) registered in [AndroidManifest.xml](../app/src/main/AndroidManifest.xml) serving 512px square center-cropped JPEG thumbnails from `CoverCache` to Media3 notifications via content URIs (avoiding Binder `TransactionTooLargeException` on large queue transfers).

3. **Mini Player, Now Playing, Queue, Song Details & First-Run Wizard**
   - [MiniPlayerAndNavBar.kt](../app/src/main/java/com/veritas/musicplayer/ui/playback/MiniPlayerAndNavBar.kt): unified rounded floating container holding the mini player (thumbnail, title/artist, play/pause, thin display-only progress line, tap to expand, horizontal swipe to skip) above the 4-tab bottom bar.
   - [NowPlayingScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/playback/NowPlayingScreen.kt): full-screen player with drag-down collapse gesture, "Playing from …" header, overflow menu (Go to album, Add to playlist [M9 placeholder], Edit tags [M8 placeholder]), 16:9 blurred/cropped art, title, clickable artist chips, interactive scrubbing seek bar with elapsed/remaining times, transport row (shuffle, prev, accent play/pause, next, repeat), and utility row (queue, EQ [M6 placeholder], sleep timer [M7 placeholder], playback speed modal sheet).
   - [QueueScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/playback/QueueScreen.kt): current-item highlight with animated/graphic EQ indicator icon, "Up next" section header, reordering via move up/down buttons, swipe-to-remove via `SwipeToDismissBox`, clear queue, auto-scroll to current track, and save as playlist action [M9 placeholder].
   - [SongInfoDialog.kt](../app/src/main/java/com/veritas/musicplayer/ui/components/SongInfoDialog.kt): metadata inspection dialog (artist, album, genre, year, track #, duration, format, file size, path, `SONG_ID`/UUID, track & album ReplayGain).
   - [FirstRunWizardScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/onboarding/FirstRunWizardScreen.kt), [AppSettings.kt](../app/src/main/java/com/veritas/musicplayer/settings/AppSettings.kt), and [SettingsStore.kt](../app/src/main/java/com/veritas/musicplayer/settings/SettingsStore.kt): 3-step first-run wizard (scan folders with `/storage/emulated/0/Music` suggestion, all-files access with retry, skippable battery optimization exemption).
   - Wired playback into [MusicPlayerApp.kt](../app/src/main/java/com/veritas/musicplayer/ui/MusicPlayerApp.kt), [LibraryScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/library/LibraryScreen.kt) (including ordered multi-select Play / Play next / Add to queue), [DetailScreens.kt](../app/src/main/java/com/veritas/musicplayer/ui/library/DetailScreens.kt), and [SearchScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/search/SearchScreen.kt).

### Verification
- `.\gradlew.bat testDebugUnitTest --no-configuration-cache --no-daemon` passed (26/26 unit tests passing across 12 test suites, 0 failures, 0 skipped), including [QueueLogicTest.kt](../app/src[...]) and updated [SettingsStoreTest.kt](../app/src[...]).
- `.\gradlew.bat assembleDebug --no-configuration-cache --no-daemon` passed (`BUILD SUCCESSFUL`).

---

## M4: Export and import

**Status:** Completed (2026-12-10)

### Implemented

1. **Export Format & Exporter**
   - Added kotlinx.serialization (JSON runtime and compiler plugin) in [gradle/libs.versions.toml](../gradle/libs.versions.toml) and [app/build.gradle.kts](../app/build.gradle.kts). It is plain JVM, so the mapper and parser run in unit tests (`org.json` and `android.util.JsonWriter` are stubs there).
   - [ExportDao.kt](../app/src/main/java/com/veritas/musicplayer/data/ExportDao.kt), exposed as `MusicDatabase.exportDao()`: read-only snapshot queries (songs referenced by listens or playlist items, all listens, playlists, playlist items, EQ presets), plus `insertListensIgnore` (`OnConflictStrategy.IGNORE`), name lookups for playlists and presets, and `insertEqPreset`. No entity changes, so the schema stays at v1 with no migration.
   - [ExportModel.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ExportModel.kt) and [ExportMapper.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ExportMapper.kt): version 1 format (`music-player-export`). Listens and playlist items point into the `songs` list by position. Only songs referenced by listens or playlists are exported, including songs flagged missing. `band_gains` parsing accepts `"1,2,3"` and `"[1,2,3]"`.
   - [Exporter.kt](../app/src/main/java/com/veritas/musicplayer/library/export/Exporter.kt): reads all five tables in one Room transaction for a consistent snapshot, then streams JSON to an `OutputStream`. `exportToFile` writes a hidden `.tmp` file in the target folder, fsyncs, then atomically renames it into place, so a crash never leaves a half-written file under the real name.

2. **Importer**
   - [ImportParser.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ImportParser.kt): checks `format` and `version` before decoding, then validates the whole file (song indices in range, non-negative listen time, `is_play` 0 or 1, exactly 10 EQ bands). Any structural problem throws `ImportException` and imports nothing.
   - [ImportPlanner.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ImportPlanner.kt): pure planning step. Songs match by UUID first, then path. `local_day` is recomputed with `floorDiv` (correct for negative offsets). Playlists and EQ presets whose names already exist are skipped (case-insensitive, also against duplicates inside one file). `added_at` is made strictly increasing in add order by bumping collisions by 1 ms. Positions are renumbered over the matched items.
   - [Importer.kt](../app/src/main/java/com/veritas/musicplayer/library/export/Importer.kt): parses the stream before opening a transaction (lock-order rule), then applies the plan in a single `withTransaction`. Listens are deduplicated on `(song_id, started_at)`. Returns an `ImportReport` with added, already-present and skipped counts.

3. **Scheduled Export**
   - [ExportSchedule.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ExportSchedule.kt): pure rules. Due when enabled, a folder is set, and the last export is at least 7 days old, never made, or in the future (a clock moved backwards counts as due). File names are `music-player-export-YYYYMMDD-HHmmss.json` in UTC so name order is chronological. Manual exports use `music-player-manual-…json`, which retention ignores.
   - [ExportRetention.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ExportRetention.kt): keeps the newest 5 export files, never deletes the file just written, never touches files that do not match the export name pattern, and removes stale `.tmp` files older than one hour.
   - [ScheduledExporter.kt](../app/src/main/java/com/veritas/musicplayer/library/export/ScheduledExporter.kt): `runIfDue()` reads settings, exports, records `lastExportAtMs` only after the file is in place, prunes, and logs to the diagnostics log (`EXPORT`). A missing folder is a failure and is not created. Failures retry on the next app open.

4. **Wiring & UI**
   - [AppContainer.kt](../app/src/main/java/com/veritas/musicplayer/AppContainer.kt) and [LibraryRepository.kt](../app/src/main/java/com/veritas/musicplayer/library/LibraryRepository.kt): `exporter`, `importer` and `scheduledExporter`, with `LibraryRepository.export` / `import` delegating to them.
   - [MusicPlayerApp.kt](../app/src/main/java/com/veritas/musicplayer/ui/MusicPlayerApp.kt): a `LaunchedEffect` runs `scheduledExporter.runIfDue()` once per app open after first run is complete and permission is granted.
   - [SettingsScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/settings/SettingsScreen.kt), Data group (replaces the M4 placeholder row): **Export now** (system create-document picker, opened with `"wt"` so overwriting truncates, partial file deleted on failure), **Import** (open-document with `*/*`, import report dialog, `ImportException` message shown for bad files), **Scheduled export** switch, and **Export folder** (tree picker, shows the last scheduled export time).

### Verification
- `.\gradlew.bat testDebugUnitTest --no-configuration-cache --no-daemon` passed, including the new suites [ExportMapperTest.kt](../app/src/test/java/com/veritas/musicplayer/library/export/ExportMapperTest.kt) (3 tests), [ImportPlannerTest.kt](../app/src/test/java/com/veritas/musicplayer/library/export/ImportPlannerTest.kt) (6), [ExportScheduleTest.kt](../app/src/test/java/com/veritas/musicplayer/library/export/ExportScheduleTest.kt) (4) and `ExportRetentionTest` (1, a temp-folder test).
- `.\gradlew.bat connectedDebugAndroidTest --no-configuration-cache --no-daemon` passed for [ExportImportRoundTripTest.kt](../app/src/androidTest/java/com/veritas/musicplayer/library/export/ExportImportRoundTripTest.kt) (7 tests, in-memory Room seeded through the DAOs): full round trip after a wipe and rescan (including a manually reordered playlist, a negative timezone offset, a pass crossing local midnight, and unreferenced songs not exported), UUID match across a move with an unmatched song skipped, importing the same file twice changes nothing, empty database export and import, bad files rejected with nothing written, colliding `added_at` made unique in add order, and `exportToFile` leaving no `.tmp` file.
- Manual check on the phone: export and import work end to end.

### Notes and follow-ups
- **Design doc 5.3.2 needs updating.** Version 1 differs from its example in two ways: playlist items are `{ "song": index, "added_at": ms }` (the example shows a bare index list), and playlists carry `updated_at` so the "date modified" sort survives a restore. No exports existed before M4, so no version bump was needed.
- **Import matches only songs already in the library**, so restore order is: scan first, then import. The Import row in Settings says this.
- **Playlist and EQ preset import is skip-by-name**, not merge. A restore never updates a playlist that already exists locally.
- **`ScheduledExporter` has no automated test.** It is a thin wrapper over tested pieces and was checked on the phone.
- **Not done:** a diagnostics entry when scheduled export is on but no folder is set (the Settings row currently says so), a call to `runIfDue()` from the away-rescan hook for long-lived processes, and a progress indicator beyond the "Working…" subtitle.
- **M5 gate cleared.** The design doc rule that stats recording must not be used day to day until M4 is done is now satisfied. Set the export folder in Settings before relying on listening history.

---

## M5: Stats

**Status:** Completed (2026-12-10)

### Implemented

1. **Pass accumulation (pure logic)**
   - `PassAccumulator` and `PassSnapshot` in the `stats` package, with no Media3 or Android types. It takes explicit positions and a monotonic clock reading. Seeks credit time up to the old position and then reset the reference, so skipped sections never count. Pause, resume and speed changes credit time up to that moment and reset the reference. A per-tick sanity cap (`2 x wall time x speed + 250 ms`) discards seeks that slip past the event. Listened time is media time, so it is speed-independent.
   - `is_play` is set when `listened x 100 >= duration x 60` (integer math). An unknown duration gives `is_play = 0` until `onDurationKnown`. Passes under 1 second are never stored (A11). `local_day` uses `floorDiv`, so negative offsets work.

2. **Recorder and writer**
   - `StatsRecorder`: a `Player.Listener` adapter attached once in `MusicPlaybackService.onCreate`, right after the ExoPlayer is built. It ticks once per second only while `isPlaying`, checkpoints about every 30 seconds and on pause, and closes the pass on item change, repeat-one loop, stop and queue end. The current speed is copied into every new pass. Start times use `max(clock, lastStartedAt + 1)`, so `(song_id, started_at)` stays unique even for very fast skips. `checkpointNow()` runs from `onTaskRemoved` and `release()` runs from `onDestroy`, before `player.release()`.
   - `ListenWriter` and `RoomListenStore`: a sequential, off-main-thread writer on a scope that outlives the service. It inserts on the first snapshot and updates by row id afterwards. A failed checkpoint is dropped because the next snapshot is cumulative. A failed final write is retried up to 5 times. Playback never waits on it.

3. **Queries and repository**
   - `StatsRange` (Day, Sunday-start Week, Month, Year, AllTime) with inclusive `local_day` bounds, plus `step()` for the previous and next arrows. Week math uses `floorMod`.
   - `StatsDao`: totals, top songs (optionally within an artist or genre), top artists and top genres, each returning plays and listened time with the metric only choosing the sort order. Artist and genre credit goes through `song_artist` and `song_genre`, so a multi-artist song credits each artist in full (FR-19). Missing songs stay counted. No entity changes, so the schema stays at v1 with no migration.
   - `RoomStatsRepository` and `allTimeFor()`: the all-time per-artist and per-genre figures with a rank by each. Ties are ranked by name, then id. An entity with no listens is "Not ranked yet".

4. **UI**
   - `StatsViewModel` and `StatsScreen` replace the M5 placeholder: range chips, previous and next arrows (next disabled on the current period), metric toggle, totals strip, Songs/Artists/Genres switch, top-3 hero cards and the ranked list. Artists and genres use a colored initial tile for now, because the entity collage is not wired.
   - `EntityStatsBlock` on the artist and genre pages shows all-time play time and plays with their ranks.
   - **Drill-down:** `StatsScope` (range plus metric) is carried by `AppRoute.ArtistDetail` and `AppRoute.GenreDetail`. A "Top songs" section (10 rows) follows that scope when the page is opened from the Stats tab, and defaults to all time by listen time otherwise. Rows use string keys (`top-<id>`) to avoid duplicate keys with the full song list.

### Verified on the device
- **Media3 callback order:** when the player auto-advances, when previous or next is pressed, and when a song is tapped directly from the library, `onPositionDiscontinuity` fires first and `onMediaItemTransition` second. A seek within a track fires only `onPositionDiscontinuity`.
- This matches what the recorder relies on. The discontinuity closes the pass at the old position, so the final fraction of a track counts. The transition then finds no active pass and only opens the next one. A seek inside one item reaches `onSeek` and never closes the pass.

### Verification
- All unit tests pass, including the new suites for `PassAccumulator`, `ListenWriter`, `StatsRange` bounds, entity rank and the stats formatters.
- All instrumented tests pass, including the in-memory Room `StatsDao` tests.

### Notes and follow-ups
- **Design doc updates needed:**
  - 5.4 (Flow A): record that the recorder closes passes in `onPositionDiscontinuity` (auto transition, remove, and seeks that change item) and uses `onMediaItemTransition` only to open the next pass or to close a pass when no discontinuity came first.
  - 5.2.2: `StatsRepository` also exposes `artistAllTime` and `genreAllTime`.
  - Visual design 9 says a rank is "the count of entities with a greater total, plus one", while 4.2 says ties are ranked by name. The implementation follows 4.2.
- **Known limits:**
  - The Stats ViewModel reads "today" when created and on each action, so a phone left on the tab past midnight keeps the old period until the next tap.
  - The all-time block on artist and genre pages re-queries on every 30-second checkpoint while a track plays. Measure it in M11.
  - Tapping a missing song in Stats tries to play a file that is gone. The playback error handler skips it.
- **Not done:** collage art for artist and genre rows, a `StatsViewModel` test with a fake repository, and a `FakePlayer`-based recorder test.
- **Before relying on the history:** set the export folder in Settings (M4).

---

## M6: Sound

**Status:** Completed (2026-12-11). Crossfade (FR-10) is not part of this milestone and stays with M10 and spike S4.

### Implemented

1. **Processor (promoted from spike S2)**
   - `EqualizerAudioProcessor` in the `sound` package (renamed from `SpikeS2EqualizerAudioProcessor`). Signal chain: ReplayGain and preamp as one gain, then ten peaking biquads (31 Hz to 16 kHz, Q 1.414, ±12 dB), then the peak limiter (threshold 0.98, instant attack, about 50 ms release). Float DSP for both float and 16-bit input, with about 15 ms parameter slewing.
   - **Changes from the spike:**
     - ReplayGain is applied independently of the EQ switch. The spike's `enabled = false` path copied the input untouched, so RG would have been skipped with EQ off.
     - EQ off now ramps the bands and preamp to flat instead of bypassing, so toggling does not click.
     - When the EQ is flat and the RG gain is 0, the buffer is copied bit-exact and the limiter does not touch it, so full-scale masters are not altered with everything off.
     - Settings are published as one immutable snapshot behind a `@Volatile` and read once per buffer by the audio thread (the spike wrote a plain array from the UI thread).
     - Band state is cleared when a band goes inactive, so reactivating it starts clean. `onFlush` clears filter and limiter state, so seeks leave no stale tail.
     - The unused attack coefficient was removed.
   - API: `setEq(enabled, preampDb, bandGainsDb)` and `setReplayGainDb(db)` replace `enabled`, `setPreampDb`, `setBandGainDb` and `setAllBandGainsDb`.

2. **ReplayGain**
   - `ReplayGain.kt`: pure `replayGainDb(mode, tags)` returning dB. Off, null tags or a null gain give 0. Album mode falls back to the track values when the album gain is missing. A boost is capped so the tagged peak does not pass full scale (`-20 x log10(peak)`). Attenuation is never capped. A missing or non-positive peak means no cap.
   - Values ride on each `MediaItem` through the metadata extras (`PlaybackMediaHelper`), so `readReplayGain` in the transition listener is synchronous with no database lookup.

3. **Presets and repository**
   - `EqPreset.kt`: `EqPreset`, `parseBandGains` (accepts `"1,2,3"` and `"[1,2,3]"`, exactly 10 finite values, clamped to ±12), `formatBandGains`, `normalizePresetName` and `matchingPreset` (drives the "Custom" label).
   - `BuiltInPresets`: Flat, Bass boost, Treble boost, Vocal and Loudness, shipped in code and never stored in `eq_preset`. The curves are starting points, not measured.
   - `SoundRepository`: `settings` and `presets` flows (built-ins first, then saved presets by name, rows with unparseable gains skipped), `set(settings)`, `savePreset(name, from)` returning `SavePresetResult` (`Saved`, `NameEmpty`, `NameTooLong` for more than 40 characters, `NameTaken` compared case-insensitively), and `deletePreset`. No entity or DAO changes, so the schema stays at v1 with no migration.

4. **Service wiring**
   - `MusicPlaybackService.onCreate` builds ExoPlayer with a `DefaultRenderersFactory` whose `buildAudioSink` uses `DefaultAudioSink.Builder(...).setEnableFloatOutput(true).setAudioProcessors(arrayOf(eqProcessor))`.
   - The existing settings collector pushes the EQ and the ReplayGain mode into the processor. A `Player.Listener.onMediaItemTransition` pushes the current item's RG gain.

5. **Sound page**
   - `SoundScreen` and `SoundViewModel` (`ui/sound`), reached from the Now Playing equalizer button (replaces the M6 placeholder message) and shown full-screen without the floating bar.
   - Header with the EQ switch, preset dropdown (label is the matching preset or "Custom"), save (enabled only for a custom curve), delete (enabled only for a saved preset) and reset. Preamp slider and ten vertical band sliders in 0.5 dB steps from -12 to +12 dB. ReplayGain selector (Off, Track, Album). No crossfade row until S4 passes.
   - The ViewModel keeps one draft of `SoundSettings` as the single source of truth and persists the latest value, which avoids read-modify-write races during fast drags. The audio follows while dragging.
   - TalkBack: each band announces its frequency and gain, for example "62 hertz, plus 3 decibels" (`SoundFormat.kt`).

### Verification
- Unit tests pass: `ReplayGainTest`, the updated spike S2 processor tests (sine sweep, no-click gain change, limiter) against the promoted class, plus new processor tests, and the preset and formatter tests.
- The in-memory Room test for `SoundRepository` passes (save, duplicate name, delete, and a corrupted `band_gains` row being skipped).
- On the phone, with a library whose songs all carry ReplayGain tags: the EQ and presets change the sound, and ReplayGain evens out the level between tracks.

### Notes and follow-ups
- **Known limit: gain timing at track boundaries (M11).** The processor runs ahead of playout, and `onMediaItemTransition` fires when the new item starts, so the first fraction of a second of a track is processed with the previous track's RG gain before the 15 ms slew catches up. It is audible only as a brief level difference and causes no click. Decided to leave it until M11. Options noted: accept it, or tie the gain to the stream boundary through the audio sink.
- **EQ off also ignores the preamp.** The processor treats EQ off as flat, so only ReplayGain still applies. The sliders are disabled while EQ is off.
- **Design doc updates needed:**
  - 5.2.2: `SoundRepository.savePreset` returns `SavePresetResult` and takes the curve to save, and `SoundRepository` exposes `set`. The processor API is `setEq` and `setReplayGainDb`.
  - 5.4 (Flow A): the order is ReplayGain and preamp, then EQ, then the limiter, and a flat chain with 0 gain is a bit-exact passthrough.
  - 7.6 item 4 (real ReplayGain field names): the tags on the owner's files are read correctly on the phone. Record the exact field names per format if they should be pinned for fixtures.
- **Boundary test:** `sound` may depend on `settings` and `data`.
- **For M11:** EQ CPU on the phone with a release build (the spike's 8% of one core was a debug emulator figure), and a check of TalkBack output on the band sliders.
- **Not done:** crossfade (S4, M10). R128 (Opus) ReplayGain is not handled, as noted in design 5.3.1, because the current files are MP3 and AAC.


---

## M7: Focus and extras

**Status:** Completed (2026-12-11)

Most of the planned scope already existed from M3 (own focus manager, playback speed). The new work was the sleep timer, plus extracting the focus decisions so they can be tested.

### Implemented

1. **Sleep timer**
   - `SleepTimer` (`Minutes`, `EndOfTrack`, `Off`), `SleepTimerState` (`Idle`, `Counting`, `UntilTrackEnd`) and `SleepTimerController` in the `playback` package. The controller takes its scope, clock and callbacks as parameters, so it is plain Kotlin and is tested with virtual time.
   - **Minutes** uses a wall-clock deadline on `SystemClock.elapsedRealtime()`, so pausing does not extend it. It ticks once per second.
   - **EndOfTrack** uses `ExoPlayer.setPauseAtEndOfMediaItems(true)`. The flag is cleared in `onPlayWhenReadyChanged` when `playWhenReady` is false and the reason is `PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM`. A manual skip leaves it armed for the next track.
   - **When it fires:** a plain pause that also clears `pausedByFocus`, so a later focus gain cannot resume playback. The recorder already checkpoints on pause. No fade-out in v1.
   - The timer is cancelled on `STATE_ENDED` and in the service's `onDestroy`, so the shared state never stays on `Counting` after the service is gone.
   - `SleepTimerHub` (in `AppContainer`, also read by the service) holds the state flow and the attached controller. `PlaybackController` exposes `sleepTimerState` and `setSleepTimer`, and `PlaybackActions` gained `setSleepTimer`. A session command was not used: the session callback grants controllers no custom commands, and the UI and service share a process. The countdown is deliberately not part of `PlaybackUiState`, so the mini player and queue do not recompose every second.

2. **Sleep timer UI**
   - The Now Playing sleep icon is tinted while armed and shows the countdown under it (`m:ss`, `h:mm:ss`, or "End" for end of track). The label is drawn with an offset, so no control moves when the timer arms.
   - `SleepTimerSheet`: 15, 30, 45 and 60 minutes, End of track, and Turn off, with a live "Stops in ..." line. The icon's content description updates at minute granularity so TalkBack does not re-announce every second.
   - `NowPlayingScreen` gained `sleepState` and `onSetSleepTimer`. The "Sleep timer arrives in Milestone M7" placeholder is gone.

3. **Focus policy**
   - `FocusPolicy.decide(event, settings, state)` is a pure function in `playback`. Events: permanent loss, transient loss, duckable loss, gain, headphones unplugged. The service maps Android callbacks to events and applies the result in one `applyFocusEvent` function.
   - "Was playing" now means `playWhenReady` with a READY or BUFFERING state, not `isPlaying`, so a call arriving in the buffering gap between tracks is not missed.
   - Headphones unplugged clears `pausedByFocus`, so music does not resume on the speaker after a call.
   - **Bug fixed:** the end-of-media-item branch in `onPlayWhenReadyChanged` had been placed under `if (playWhenReady)`, where that reason never arrives. It now sits on the `playWhenReady == false` side, so EndOfTrack clears its flag.

4. **Playback speed** was built in M3. No code change in this milestone.

### Verification
- Unit tests pass: `SleepTimerControllerTest` (fires once at the deadline, a new timer replaces the old one, EndOfTrack clears its flag), a test for the countdown formatter, and `FocusPolicyTest` (permanent loss with Ignore keeps playing, permanent loss with Pause never auto-resumes, call pause and resume, resume disabled, a call arriving while already paused, the owner pressing play during a call, duck and restore with clamping, unplug during a call, unplug setting off).
- On the phone, the sleep timer and the focus behavior work as intended.

### Notes and follow-ups
- **Design doc updates needed:**
  - 5.2.2: `PlaybackActions.setSleepTimer(timer)` is implemented. The countdown comes from `PlaybackController.sleepTimerState`, backed by a `SleepTimerHub`.
  - 5.4 (Flow D): the focus decisions are a pure function. Unplugging headphones and the sleep timer firing both clear the "paused by focus" flag, so neither can be auto-resumed.
- **Known limits:**
  - The timer is not persisted across service death. If the service dies, playback has stopped anyway.
  - EndOfTrack saves the position at the end of the finished track. After a process kill, a headset resume restores at that end position and should roll into the next track.
  - Minutes ticks on `delay()`, which does not advance in deep sleep. The deadline is wall-clock, so a late wake only makes the pause late.
- **Not individually reported when M7 was closed** (carry to M11 if not yet done): a check that Settings exposes every `FocusSettings` field; speed surviving a process kill, with a listen row recorded at 1.5x still showing media time; whether `setWakeMode(C.WAKE_MODE_LOCAL)` was added to the player builder, with a screen-off timer run; and the navigation-prompt check for double ducking (Ignore should not dip the volume at all, and Duck 20% should dip once).

---

## M8: Tag editor

**Status:** Completed (2026-12-14). Built in six steps: M8a safe write, M8b database re-derive, M8c editor screen, M8d cover art, M8e batch, M8f entry points.

### Implemented

1. **Safe write (M8a)**
   - `TagService` gained `readRaw` (the full, unparsed property map plus a SHA-256 per embedded picture) and `writeInPlace` (low-level, only ever called on a temp copy). [TagLibTagService.kt](../app/src/main/java/com/veritas/musicplayer/tags/TagLibTagService.kt) reads the full property map, changes only the requested keys, and saves the whole map back, so `SONG_ID`, ReplayGain and encoder frames are carried over untouched.
   - `TagEditModels.kt`: `TagField`, `CoverChange` (`Keep`, `Remove`, `Replace`), `FileFingerprint`, `TagEdit` (set semantics: absent is unchanged, null or blank clears), `TagWriteResult` and `RawTags`. `TagWriteResult.isSystemic` marks permission denied and not enough space.
   - `TagPropertyEditor` (pure, JVM-tested): builds the map to save, removing any alias or casing of an edited key (`ALBUM ARTIST`, `YEAR`, and so on). It also verifies the re-read result: edited fields equal the request, every other property is identical, and covers match. Failure reasons name fields only, never tag values.
   - `SafeTagWriter` (flow B steps 3 to 6): MP3 and M4A only (A7), fingerprint check (`StaleFile`), free-space check, hidden temp copy in the same folder (`.<name>.mptmp-<n>.<ext>`), write into the copy, verify, a second fingerprint check just before the rename, then `renameTo` over the original. Any failure deletes the temp file and leaves the original untouched. `VerifyFailed` carries a value-free reason saying which check failed.
   - C6 playability check (`MediaExtractorPlayabilityChecker`): compares the platform's duration for the original with the temp copy, with a 1 s tolerance (spike S1 saw 0 to 16 ms). A file the platform cannot parse at all is refused up front.
   - **MP4 cover remover:** removing a cover from an M4A through TagLib left an empty `covr` atom that `MediaExtractor` could not read. Cover removal on M4A now removes the `covr` atom itself and updates the box sizes and chunk offsets.
   - Replacement covers must be JPEG or PNG, non-empty and at most 20 MB, else `InvalidCover` (new result).

2. **Database re-derive and batch (M8b)**
   - `LibraryScanner.reindexAfterEdit(songId, fingerprint, tags)`: one Room transaction that deletes the song's artist and genre links, sets `album_id` to null, deletes orphaned albums, artists and genres, then resolves the new names and replaces the links with the scanner's own helpers. Detaching first is what lets "Drake" retagged "DRAKE" take the new casing when it was the last "Drake". `date_added` is never touched, so date created survives an edit, and `file_modified` takes the new fingerprint. It also calls `coverCache.invalidateSong`.
   - The scanner's stale-temp cleanup now also collects old hidden temp files containing `SafeTagWriter.TEMP_MARKER` (the old cleanup only deleted `*.tmp`, and hidden files were skipped entirely).
   - `TagEditService.edit(songIds, fields, cover)` holds the shared file mutex for the whole batch, so an edit started during a scan waits. Per file: stored fingerprint, `SafeTagWriter.write`, re-read, `reindexAfterEdit`. Continues past per-file failures, stops on systemic ones and returns `null` for the songs it did not attempt. If the re-read or the database update fails after the file was written, the result stays `Success` and the next scan catches up from the new fingerprint. Logs hold field names, the cover action and the result, never values.

3. **Editor screen (M8c)**
   - `AppRoute.TagEditor(songIds)`, a full-screen route without the floating bar. `TagEditorViewModel`, `TagEditorScreen`, and `TagEditorForm` (pure logic).
   - Single song: title, artist, album, album artist, genre, then year, track and disc in one row. Only changed fields are sent, edge whitespace is trimmed, an emptied field is cleared. Save is disabled until something changes and the input is valid (year 1000 to 9999, track and disc whole numbers above 0).
   - Artist and Genre: live chips show how the text splits and flag names no existing entity has ("· new", as text and color), plus autocomplete from existing names (accent and case insensitive, skips names already in the field). Display aid only. The app still writes exactly the typed string (FR-16).
   - Saving shows "Writing the file safely…", runs under `NonCancellable`, and blocks back. Single-song failures show the doc section 5 wording inline, with a Reload button for `StaleFile` that runs a manual scan and reloads the form. Unsaved changes ask before discarding.

4. **Cover art (M8d)**
   - Change (system picker), Remove, Undo. `CoverPreparer` keeps a JPEG or PNG of up to 4 MB as is, and re-encodes anything else (WebP, HEIC, large files) to a JPEG with the longest side at most 2048 px. Input is capped at 20 MB.

5. **Batch (M8e)**
   - Shared fields only (artist, album, album artist, genre, year, disc, cover). Title and track are hidden. A field whose values differ shows "Multiple values" and is left untouched unless typed into or cleared with "Clear for all". Cover replace or remove applies to every selected song. A per-file results list follows the save.

6. **Entry points (M8f)**
   - Library selection bar (songs only, in selection order), Now Playing overflow, a new "Edit tags" item in the song overflow menu, and the Files with issues rows (duplicate `SONG_ID` and no `SONG_ID`; unreadable files have nothing to open). The issue rows only carry a path, so the song is found with `songDao.getByPath`.

### Verification
- Unit tests pass: `TagPropertyEditorTest`, `SafeTagWriterTest` (fake `TagService` and playability checker: success, stale, verify failure, duration shift, unparseable files, ENOSPC and EACCES mapping, no leftover temp files, original byte-identical after every failure), `TagEditServiceTest` (batch rules, systemic stop, failures after the write, no values in logs, waiting on the mutex) and `TagEditorFormTest` (diff, mixed fields, validation, chips, autocomplete).
- Instrumented tests pass: the spike S1 test now runs `SafeTagWriter` with the real `TagLibTagService` on copies of all 15 MP3 fixtures and the M4A. It seeds `SONG_ID` and ReplayGain, then checks the requested edits, untouched tags, cover keep, remove and replace, and audio hashes. The `reindexAfterEdit` tests against in-memory Room also pass.

### Notes and follow-ups
- **Design doc updates needed:**
  - 5.2.2: `TagService` gains `readRaw` and `writeInPlace`. `SafeTagWriter` and `TagEditService` are new, and `editTags` returns `List<TagEditOutcome>`.
  - 5.3.1: values are trimmed, and blank clears. Writes are limited to MP3 and M4A.
  - 5.3.3: new `InvalidCover` result, and `VerifyFailed` carries a value-free reason.
  - 5.4 (Flow B): the playability check compares the platform's duration for the original and the temp copy within 1 s, and refuses a file it cannot parse. The fingerprint is re-checked just before the rename. `reindexAfterEdit` detaches and deletes orphans before resolving the new names. The M4A cover removal edits the atoms directly.
  - 5.4 (Flow C) and 5.5: the scan removes stale hidden temp files named `.<name>.mptmp-<n>.<ext>`. The `AfterEdit` scan trigger is unused, because an edit updates the database directly.
  - [spike-results.md](spike-results.md): S1 now includes the `SafeTagWriter` run on the real fixtures and the MP4 `covr` finding.
- **Known limits:**
  - **A playing song keeps its old title and artist** in the notification, mini player and queue until the next track change, because the queue's `MediaItem` metadata is built when the queue is loaded. Decided to accept it for now. The notification art URI (`covers/{songId}`) has no version component either.
  - Album and album artist are shown from the album row, so a file with an album artist but no album tag shows it blank.
  - Track and disc accept whole numbers only, so `3/12` cannot be typed (an existing `3/12` reads as `3`).
  - Editing a file that has no `SONG_ID` does not add one (the app never writes it), so it stays in Files with issues.
  - A casing change that recreates an artist row gives it a new id, so an artist page open at that moment shows empty.
  - After a batch with failures there is no "retry failed" action.
  - The C7 timeout for a hung write is not part of `SafeTagWriter`. The caller owns it, and a `withTimeout` around blocking file calls does not fire until they return.
- **Not individually reported when M8 was closed** (carry to M11 if not yet done): the on-phone checklist (artist edit `A, B` crediting both artists and stats, a batch genre edit, a stale file inside a batch, cover replace and remove on an MP3 and an M4A, retagging the last "Drake" as "DRAKE", editing the playing song and letting it finish, and the leftover-temp cleanup after a forced stop).
- **For M11:**
  - The M4A cover remover has been tested on a single fixture. Add one with `moov` before and one after `mdat`, one with `co64`, and one with no cover.
  - Tag the 16-file instrumented test so it does not run on every connected test run.
  - Fix the stale metadata for the playing song if it bothers you. It needs a check of how `replaceMediaItem` on the current item affects position.

---

## M9: Playlists

**Status:** Completed (2026-12-15). Built data layer first (with tests), then the UI. No schema change: the database stays at v1 with no migration.

### Decisions

- **Duplicates are allowed.** A playlist can hold the same song more than once, because each `playlist_item` has its own id. A **Remove duplicates** action keeps the first entry of each song (in playlist order) and deletes the rest.
- **Entries for missing songs stay.** They are shown dimmed with "File missing", skipped by Play and Shuffle, and can still be removed.
- **Playlist names reuse the EQ preset naming rules** (trim, collapse whitespace, not empty, at most 40 characters, case-insensitive uniqueness).

### Implemented

1. **Shared naming rule**
   - [NameRules.kt](../app/src/main/java/com/veritas/musicplayer/common/NameRules.kt) (new `common` package): `NameRules.normalize`, `NameRules.check(raw, existing)` returning `NameCheck` (`Ok`, `Empty`, `TooLong`, `Taken`), checked in that order. `existing` is compared case-insensitively in Kotlin (SQLite `LOWER()` is ASCII only).
   - `normalizePresetName` now delegates to it and `SoundRepository.savePreset` uses `NameRules.check` against built-in and saved presets, so EQ behavior is unchanged. Playlists check only against playlist names.

2. **Sort plumbing**
   - `SortField` gained `PLAYLIST_ORDER` and `ORDER_ADDED`. `SortTab.PLAYLISTS` is used for the Playlists tab sort, remembered like the other tabs.
   - `RoomLibraryRepository.songComparator(field)` extracted from `sortSongs`, so playlist pages reuse the song sorts.
   - `SortBottomSheet` has an overload that takes an explicit field list, used by the playlist page.

3. **Pure logic**
   - [PlaylistLogic.kt](../app/src/main/java/com/veritas/musicplayer/library/playlist/PlaylistLogic.kt): `duplicateItemIds` (keeps the first entry), `addedAtValues` (strictly increasing even if the clock is behind the newest existing value), `moved`, `playbackPlan` (skips missing entries, starts at the tapped entry, null when the tapped entry is missing or nothing is playable), `sortEntries` (Playlist order, Order added, and every song sort, with ties broken by position) and `sortPlaylists` (plain lowercase name, no "The" stripping).

4. **DAO**
   - `PlaylistDao` gained `observeSummaries` (playable and missing counts), `observeSongRefs` (collage samples, missing songs excluded), `observePlaylist`, `observeItems` (an `@Embedded` item with a `@Relation` song, **no `is_missing` filter**), `allNames`, `itemRefs`, `maxPosition`, `maxAddedAt`, `setPosition` and `touch`.

5. **Repository**
   - [PlaylistRepository.kt](../app/src/main/java/com/veritas/musicplayer/library/playlist/PlaylistRepository.kt): `playlists(sort)`, `playlist(id, sort)` (entries, playable and missing counts, `duplicateCount`), `create(name, songIds)`, `rename`, `delete`, `add` (returns `AddResult` with how many were already present), `remove(playlistId, itemIds)`, `move`, `removeDuplicates` (returns the number deleted).
   - Names go through `NameRules` and return `PlaylistSaveResult` (`Saved`, `NameEmpty`, `NameTooLong`, `NameTaken`). A case-only rename of the playlist's own name is allowed.
   - Positions are kept dense (0 to n-1), `added_at` is strictly increasing within a playlist so items added together keep their order, and every change (rename, add, remove, move, dedupe) updates `updated_at`. Every multi-statement operation runs in one transaction.

6. **UI**
   - [PlaylistsScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/playlists/PlaylistsScreen.kt) replaces the Playlists placeholder: global list or grid, collage covers (`playlist_<id>`), the tab sort sheet, and a New playlist button. The count shown is playable songs, plus "· N missing" when there are any.
   - [PlaylistDetailScreen.kt](../app/src/main/java/com/veritas/musicplayer/ui/library/PlaylistDetailScreen.kt) (`AppRoute.PlaylistDetail`, floating bar visible): header with Play and Shuffle (Play disabled when nothing is playable), compact tiles, overflow with Rename, Remove duplicates (with a count and a confirmation) and Delete (confirmation). Sort sheet: Playlist order (default), Order added, title, artist, album, year, duration, date created, date modified. Play and Shuffle use the displayed order. The page sort is not persisted and resets to Playlist order on each visit.
   - **Missing entries:** dimmed, "File missing" as text in the error color (state is not shown by color alone, and TalkBack reads it with the title). Tapping shows "File missing". The row menu keeps Song info and Remove only.
   - **Reorder:** Move up and Move down in the row menu, shown only while the sort is Playlist order ascending. **Remove:** swipe or the menu item.
   - [PlaylistDialogs.kt](../app/src/main/java/com/veritas/musicplayer/ui/playlists/PlaylistDialogs.kt): `PlaylistNameDialog` (shared by create and rename, with the three name errors inline) and `AddToPlaylistSheet` (existing playlists plus New playlist, reporting "N already in the playlist" when songs were added again).
   - `SongListTile` gained `missing`, `onAddToPlaylist` and `extraMenuItems`. `DetailHeader` became `internal` with `playEnabled`. `EntityListRow` and `songCountLabel` became `internal`.
   - Wiring: `AppContainer.playlistRepository`, one `AddToPlaylistSheet` hosted in `MusicPlayerApp`, the Library selection bar's Add to playlist action, the song overflow menu in the Songs and Folders tabs, and the Queue's Save as playlist (it adds all queued songs, duplicates included).

7. **Fixed during testing**
   - A red border showed around the song tiles on the playlist page. The swipe-to-dismiss background filled the whole item, including the 2 dp vertical padding that `SongListTile` adds around itself. The background is now drawn only while a swipe is in progress and uses the same padding as the tile.

### Verification
- Unit tests pass: `NameRulesTest` (trim and collapse, empty, the 40-character limit after normalizing, case-insensitive taken, check order, `normalizePresetName` delegation) and `PlaylistLogicTest` (duplicates keep the first entry, strictly increasing `added_at`, move cases, playback plans with missing entries and duplicates, entry and playlist sorts). The existing EQ and sound tests pass unchanged.
- Instrumented tests pass: `PlaylistRepositoryTest` against in-memory Room (duplicates allowed, add order and `added_at`, `already present` count, remove duplicates keeping the first and renumbering, missing entries kept and counted separately, removing a missing entry, purge cascade, move and no-op move, Order added as a view only, naming rules, rename rules, `updated_at` on every edit, deleting a playlist keeps the songs).
- Checked on the phone by the owner: playlists work as expected.

### Notes and follow-ups
- **Design doc updates needed:**
  - 2.1: new requirements for playlists with duplicates, a remove-duplicates action, and missing entries kept, dimmed, and skipped on play.
  - 5.2.2: the playlist methods move from `LibraryRepository` to `PlaylistRepository`. `createPlaylist` and `renamePlaylist` return `PlaylistSaveResult`, `removeFromPlaylist(itemIds)` becomes `remove(playlistId, itemIds)`, and `add` returns `AddResult`. New `removeDuplicates`, and `playlists(sort)` and `playlist(id, sort)` replace the plain flows.
  - 5.1.5: playlist entries of missing songs stay and are shown, until the owner purges missing songs.
  - 4.1/4.2 and 3.2: the new `common` package holds `NameRules` and is allowed for every component (update the boundary test list).
  - Visual design 4.3: reorder is Move up and Move down, not drag handles. The page sort is not persisted. Counts exclude missing songs, and the page header adds "· N missing".
- **Known limits:**
  - Swipe-to-remove has no undo, and a removed entry loses its original `added_at`.
  - Move up and Move down rewrite every position in the playlist. This is fine for hand-made playlists.
  - The playlist page re-sorts its rows in the composable whenever the playlist or the sort changes. This is fine for hand-made playlists and would need revisiting only for very large ones.
  - A playlist cover collage is keyed by `playlist_<id>`. Whether it refreshes when the first songs change has not been verified against `CoverCache`.
  - The "Remove missing songs" confirmation still shows only the number of listens that will be deleted, not the number of playlist entries.
- **Entry points not confirmed in this log** (add or check): the Now Playing overflow "Add to playlist" (was an M9 placeholder in M3), the song overflow in Search, and the song tiles on the Album, Artist and Genre pages. These need an `onAddToPlaylist` parameter passed down to `SongListTile`.
- **For M11:**
  - Check that shuffling a queue that contains the same song twice works (`QueueLogic.shuffleKeepingCurrent` and the saved original order for un-shuffle), and add an `[A, B, A]` case to `QueueLogicTest`.
  - Add an export and import round trip for a playlist with duplicate entries to `ExportImportRoundTripTest`, to confirm `ImportPlanner` keeps them.
  - Check the collage refresh above, and TalkBack output for a missing row.
  - Show the playlist-entry count in the purge confirmation.
