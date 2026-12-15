# Android Music Player Design Document

**Status:** Design agreed; ready to build (spikes pending, see section 7.1).
**Date:** 2026-12-07
**Scope:** A single-user, fully offline Android music player for a local library, with a tag editor that edits the real files and Spotify-style listening stats built on separate artist and genre entities.

## 1. Overview

### 1.1 Purpose and users
A personal music player for local files on one Android 14 phone. The only user is its owner, who also builds and maintains it. There are no accounts, no server and no network use.

The central design feature is that artist and genre are first-class entities. Existing tags hold one comma-separated string (for example `Drake, Bad Bunny`). The app splits those strings and matches names case-insensitively, so each artist and genre exists once and stats are accurate per artist. For a song such as *Con Calma* with artist `Daddy Yankee, Snow`, Daddy Yankee and Snow are two separate artists.

### 1.2 Priorities (in order)
1. File safety: a tag edit must never corrupt a file.
2. Stats accuracy.
3. Playback reliability.
4. Battery use.
5. Speed of delivery.
6. UI polish.

### 1.3 Non-goals
Streaming, cloud sync, podcasts, social features, lyrics, Android Auto, Wear OS, widgets, per-device EQ profiles, an exceptions list for artist names containing commas, validation of the tag convention (the owner follows it when editing tags), and remapping of headset press patterns.

## 2. Requirements

### 2.1 Functional requirements

**Library and scanning**
- **FR-1** The app scans the folders the owner chooses (with an exclude list) automatically: on app open, on returning to the app after a configurable time away, on manual refresh, and after the app's own tag edits. There is no import step.
- **FR-2** The scan reads tags and duration from MP3 and AAC/M4A, and from common formats (FLAC, OGG Vorbis, Opus, WAV).
- **FR-3** The library can be browsed by song, album, artist, genre and folder, and searched.

**Artist and genre entities**
- **FR-4** The artist tag string is split on commas into separate artist entities. The genre tag string is split the same way.
- **FR-5** Matching trims whitespace, collapses repeated spaces and is case-insensitive. Accents are not folded.
- **FR-6** A song links to many artists and many genres. Browsing and stats treat each artist and genre as its own entity.

**Playback**
- **FR-7** Standard player features: queue, shuffle, repeat, playlists, gapless playback, playback speed, sleep timer, notification and lock-screen controls, background playback.
- **FR-8** The queue and position are restored after the app or process is killed.

**Sound**
- **FR-9** A 10-band graphic equalizer with presets and preamp gain.
- **FR-10** ReplayGain support (reading the existing ReplayGain tags) and crossfade. Crossfade is built last and may be dropped after a spike (see section 7.1).

**Audio focus and headset**
- **FR-11** Audio focus behavior is configurable: pause, duck or ignore per interruption type, resume after an interruption, and pause when headphones are unplugged.
- **FR-12** Media keys from wired and Bluetooth headsets (play/pause, next, previous, stop) control playback. When no playback session is active, play/pause restores the saved queue and starts playing. There is no remapping.

**Tag editor**
- **FR-13** Edits write to the actual audio files. Editable fields: title, artist, album, album artist, genre, year, track and disc number, and cover art.
- **FR-14** Batch editing of shared fields.
- **FR-15** After a write, the library updates and the entities are re-derived under the FR-4 and FR-5 rules.
- **FR-16** The app does not validate the comma convention. The owner follows it when editing tags.

**Stats**
- **FR-17** A play is recorded when 60% of the track's duration has been played.
- **FR-18** Listen time is the audio actually played. Sections skipped by seeking are not counted.
- **FR-19** A song with several artists or genres credits each of them the full listen time and a full play.
- **FR-20** Top songs, artists and genres ranked by plays or by listen time, with totals and an artist or genre drill-down to its top songs.
- **FR-21** Time ranges are day, week (starting Sunday), month, year and all time, in local time.
- **FR-22** The stats history is kept forever, with manual export and import.

**Maintenance and diagnostics**
- **FR-23** A Files-with-issues screen lists files without a `SONG_ID`, files with a duplicate `SONG_ID`, and unreadable files.
- **FR-24** A scheduled export runs on app open if the last export is older than 7 days. It writes to a folder the owner chooses and keeps the last 5.
- **FR-25** An in-app diagnostics log keeps the last ~500 events and can be viewed and shared from settings.

### 2.2 Non-functional requirements
Numbers marked "proposed" are targets to validate by measurement, not promises.

- **NFR-1 File safety (top priority):** a tag edit never leaves a file corrupt or half-written, even if the app dies mid-write.
- **NFR-2 Stats accuracy:** play and listen events survive crashes, process death and reboots. At most the current track's in-progress time (about 30 seconds plus the current tick) may be lost.
- **NFR-3 Playback reliability:** playback continues with the screen off and the app in the background, and survives interruptions. The app prompts for a battery-optimization exemption on first run.
- **NFR-4 Battery:** no wakeups beyond what playback needs.
- **NFR-5 Responsiveness (proposed):** the library shows from the local cache within about 1 second of app open, and playback starts within about 0.5 seconds of a tap.
- **NFR-6 Offline:** the app declares no internet permission.

### 2.3 Constraints
- Android 14 (API 34) on a single device, installed by sideloading.
- Kotlin, Jetpack Compose and Media3.
- Solo project, hobby pace.
- Android 14 requires a media-playback foreground service and restricts file access. Writing tags into files requires the all-files access permission (see section 4.1, D3).
- Distribution is a signed APK installed by file or adb. Updates require the same signing key.

### 2.4 Scale estimates
- **Library:** 750 songs now (mostly MP3, a few AAC). The design headroom is 10,000 songs, about 13 times the current size (10,000 ÷ 750 ≈ 13.3).
- **Play history:** assume a heavy case of 100 plays per day, which is about 7 hours of 4-minute songs.
  - 100 × 365 = 36,500 rows per year
  - 36,500 × ~150 bytes ≈ 5.5 MB per year
  - 10 years ≈ 55 MB
- **Entities:** a few hundred artists and a few dozen genres (a guess).
- **EQ load:** 10 bands × 2 channels × 48,000 samples per second ≈ 960,000 filter updates per second. This is small for a modern phone, but it must be measured on the target device.
- **Thumbnail cache:** capped at 50 MB (assumption A8).
- **Conclusion:** one small local SQLite database is more than enough. Scan time at 10,000 files and stats query times cannot be promised until measured (see section 7.3).

### 2.5 Assumptions
Anything below that the owner did not state directly is an assumption.

- **A1** The app has no INTERNET permission, which makes "offline" verifiable.
- **A2** Design headroom is 10,000 songs.
- **A3** Genre follows the same comma-only rule as artist.
- **A4** A "play" means at least 60% of the duration played cumulatively, not merely reaching that position. A repeat-one loop counts as a new play each time. There is no 30-second floor.
- **A5** The stats screen defaults to the current period, and the owner can step back to earlier periods.
- **A6** The export covers listens, playlists and EQ presets. It does not cover audio files or settings.
- **A7** Tag editing is supported for MP3 and M4A at minimum. Other formats are supported where the chosen library can do it safely (to verify), and read-only otherwise.
- **A8** The thumbnail cache is capped at 50 MB.
- **A9** At most 20 MB of an embedded cover image is read. Larger covers are ignored.
- **A10** The 10 EQ bands are at 31 Hz, 62 Hz, 125 Hz, 250 Hz, 500 Hz, 1 kHz, 2 kHz, 4 kHz, 8 kHz and 16 kHz, with ±12 dB per band and ±12 dB preamp.
- **A11** Listen rows with less than 1 second listened are not stored.
- **A12** Rescan on return to the app happens after 30 minutes away.

## 3. System Decomposition

The app is one process, one Gradle module, organized as a modular monolith with a package per component (see section 4.1, D1).

```mermaid
flowchart TB
  UI[UI - Compose]
  PB[Playback]
  SN[Sound]
  ST[Stats]
  LB[Library]
  TG[Tags]
  DB[(Local database)]
  AF[(Audio files)]
  UI --> PB
  UI --> ST
  UI --> LB
  UI --> TG
  PB --> SN
  PB -->|player events| ST
  PB --> DB
  LB --> TG
  LB --> DB
  ST --> DB
  TG --> AF
```

### 3.1 Components

| Component | Responsibility | Owns | Depends on |
|---|---|---|---|
| **UI** | Compose screens: browse, now playing, queue, stats, EQ, tag editor, settings, Files with issues, diagnostics | Screen state only | All modules, through interfaces |
| **Playback** | Media3 service, queue, shuffle and repeat, gapless, speed, sleep timer, own audio focus manager, media keys and resume, notification and lock screen, queue restore | Queue snapshot (`queue_item`, `playback_state`) | Sound, Database |
| **Sound** | 10-band EQ, presets, preamp gain, ReplayGain, limiter, crossfade | EQ presets and sound settings | Android audio pipeline and Media3 audio processing (to verify) |
| **Stats** | Recorder (watches the player, accumulates listen time, writes a play at 60%) and queries (top lists by range and metric) | `listen` rows | Playback events, Library tables (read-only) |
| **Library** | Folder scan and change detection, identity rules, entity resolver, indexing, browse and search, playlists, export and import | Songs, albums, artists, genres, links, playlists, scan settings | Tags (read), file access |
| **Tags** | Read and write tags per format, safe write (temp copy, verify, replace) | Nothing persistent | A tag library (chosen by spike), file access |
| **Database** | One local SQLite database (Room) shared by Library, Stats and Playback | Storage only | None |

Settings such as audio focus behavior, EQ state and scan folders live in a small preferences store (DataStore) used by whichever module needs them.

### 3.2 Boundaries and rationale
- **Tags** is separate because file safety is the top priority. Format-specific write code needs its own tests.
- **Stats** is separate because accuracy is the second priority.
- **Sound** is separate because EQ and ReplayGain are the most complex audio logic. It runs inside the Playback service's lifecycle.
- **The entity resolver** lives inside Library as a pure function, so the central rule (FR-4, FR-5) is easy to unit-test.
- **Dependency direction:** Stats reads Library's tables to rank artists and genres, but Library never depends on Stats. A boundary test enforces the allowed dependencies (see section 4.2, C10).

### 3.3 Core vs derived data
- **Derived** (rebuildable by rescanning the files): songs, albums, artists, genres and their links. Song identity is stored in the files themselves (see section 5.3.4), so ids can be re-matched.
- **Irreplaceable:** `listen` rows, playlists, EQ presets, the saved queue. The export and the scheduled export cover these (FR-22, FR-24).

### 3.4 External actors and systems
The owner, the Android audio system (output, focus, media buttons), Bluetooth and wired headsets, the media notification and lock screen, and the file system.

### 3.5 Main flows (summary)
Details and failure paths are in section 5.4.
1. **Scan and index** (Flow C): Library walks the chosen folders, Tags reads changed files, the resolver splits and normalizes artist and genre strings, and Library upserts songs, entities and links in batched transactions.
2. **Play and record** (Flow A): UI starts playback, Sound shapes the audio, and the Recorder accumulates listen time and checkpoints it.
3. **Tag edit** (Flow B): Tags performs a safe write, then Library re-reads the file and re-derives the entities. The song keeps its id, so its stats follow it.
4. **Audio focus and headset** (Flow D).

### 3.6 Requirement traceability

| Requirements | Component(s) |
|---|---|
| FR-1, FR-2, FR-4 to FR-6 | Library, Tags |
| FR-3 | Library, UI |
| FR-7, FR-8, FR-11, FR-12 | Playback |
| FR-9, FR-10 | Sound |
| FR-13 to FR-15 | Tags, Library, UI |
| FR-16 | Deliberately none (the owner follows the convention) |
| FR-17 to FR-21 | Stats |
| FR-22, FR-24 | Library (export and import), Stats |
| FR-23 | Library, UI |
| FR-25 | UI, a diagnostics log (see section 5.8) |
| NFR-1 | Tags |
| NFR-2 | Stats, Database |
| NFR-3 | Playback |
| NFR-6 | App manifest (no internet permission) |

## 4. Architectural Decisions

### 4.1 Decision log

| # | Decision | Choice | Alternatives | Rationale |
|---|---|---|---|---|
| D1 | Packaging | One Gradle module, a package per component | One module per component | Solo project, faster builds, simplest setup. Boundaries are enforced by a test (C10) |
| D2 | Library discovery | Own walk of the chosen folders with raw tag reads. Rescans on app open, return after time away, manual refresh and after own edits. No live directory watching | MediaStore; hybrid (MediaStore finds files, we read tags) | The design depends on exact raw tag strings. Excludes are trivial. No dependence on a system index. Live watching is unreliable on large trees |
| D3 | File access | All-files access permission, granted once in system settings | System folder picker (SAF) per folder | Direct file I/O and simple safe writes. Play Store restrictions don't apply to a sideloaded app |
| D4 | Tag library and writes | A `TagService` interface, with the library chosen by spike S1. Writes go to a temp copy, are verified, then renamed over the original | Write in place; in place plus a kept backup copy | NFR-1. No backup copies were wanted |
| D5 | Engine and EQ | Media3 (ExoPlayer plus a media session service). Own 10-band EQ in the audio processing chain, with preamp and a limiter. ReplayGain applied from existing tags. Crossfade built last | Android's system equalizer effect; a native audio engine | A true 10-band EQ identical on every device. The system effect's band count is device-dependent |
| D6 | Audio focus | Own focus manager | ExoPlayer's built-in focus handling | FR-11 needs per-interruption behavior and "ignore" |
| D7 | Stats recording | Accumulate in memory, write on pause, stop, skip and track end, and checkpoint about every 30 seconds | Write only at track end; write every second | NFR-2 |
| D8 | Song identity | A UUID in a custom `SONG_ID` tag field, with path as the fallback key. No move heuristic | Path key with a size-and-duration move heuristic; the track number field | Survives renames, moves and fresh installs. The M4A track number cannot hold a UUID |
| D9 | Headset control | Standard media-key handling, no remapping UI | Remappable press patterns | The owner's Bluetooth headset sends discrete play/pause, next and previous keys |

**Smaller decisions (applied):**
- Kotlin, Jetpack Compose, Material 3, following the system light and dark theme. Min and target SDK are 34.
- Room (SQLite) with coroutines and Flow. Migrations from day one.
- Jetpack DataStore for scalar settings. Simple manual wiring instead of a DI framework.
- Entity matching keys use a locale-independent lowercase of the trimmed, NFC-normalized string, stored with a unique index. The first-seen casing is the display name.
- Day, week and month buckets use local time, stored as a timestamp plus the timezone offset at play time. Entity credit in stats is computed at query time from the song's current links.
- Cover art is read from the embedded art only, extracted when needed and cached as thumbnails.
- Export is one human-readable, versioned JSON file.
- Logging goes to logcat plus the in-app diagnostics log (C9). There is no crash-reporting service.

### 4.2 Changes adopted during quality evaluation

| # | Change | Affects |
|---|---|---|
| C1 | Scheduled export: on app open, if the last export is older than 7 days, write an export file to a chosen folder and keep the last 5 | 5.2, 5.4, 5.8 |
| C2 | Android's automatic cloud backup of app data is disabled; the exports provide protection | 5.8 |
| C3 | Crash-loop guard in the scan: write a marker with the file's path before reading it and clear it afterward. A file with a stale marker is skipped and listed as an issue. Cap the embedded cover data read | 5.4 (Flow C) |
| C4 | `search_text` and `sort_key` columns (lowercase, NFC, accents folded for search only) on songs, artists, genres and albums | 5.1, 5.2 |
| C5 | `cover_hash` is computed lazily on first display, not during the scan | 5.1, 5.4 |
| C6 | The tag write's verify step also opens the temp copy with the platform media extractor to confirm it parses and its duration matches. The spike also compares audio data hashes before and after | 5.4 (Flow B), 7.1 |
| C7 | Timeouts on scan reads and tag writes; the file mutex is always released | 5.5 |
| C8 | First-run prompt to exempt the app from battery optimization | 5.8 |
| C9 | In-app diagnostics log (rolling, about 500 events) | 5.8 |
| C10 | Architecture boundary test | 7.3 |
| C11 | Back up the APK signing key, and export data before any key change | 7.4 |

## 5. Detailed Design

### 5.1 Data model

#### 5.1.1 Conventions
- **Ids:** auto-generated integers. A song's integer id is its identity everywhere inside the app (stats, playlists, queue). Its `uuid` is the stable identity stored in the file (see section 5.3.4).
- **Timestamps:** epoch milliseconds in UTC. Durations are in milliseconds.
- **Foreign keys** are enforced. Link tables (`song_artist`, `song_genre`, `playlist_item`) cascade when their parent is deleted.
- **No silent data loss:** songs are never deleted automatically (see 5.1.5).

#### 5.1.2 Schema

```mermaid
erDiagram
  ALBUM |o--o{ SONG : contains
  SONG ||--o{ SONG_ARTIST : has
  ARTIST ||--o{ SONG_ARTIST : credited
  SONG ||--o{ SONG_GENRE : has
  GENRE ||--o{ SONG_GENRE : tagged
  SONG ||--o{ LISTEN : played
  PLAYLIST ||--o{ PLAYLIST_ITEM : holds
  SONG ||--o{ PLAYLIST_ITEM : appears
  SONG {
    int id PK
    string uuid UK
    string path UK
    string folder
    int file_size
    int file_modified
    string format
    int duration_ms
    string title
    int album_id FK
    int track_no
    int disc_no
    int year
    string artist_raw
    string genre_raw
    float rg_track_gain_db
    float rg_track_peak
    float rg_album_gain_db
    float rg_album_peak
    string cover_hash
    string search_text
    string sort_key
    int date_added
    int is_missing
    int missing_since
  }
  ALBUM {
    int id PK
    string title
    string album_artist
    string key UK
    string search_text
    string sort_key
  }
  ARTIST {
    int id PK
    string name
    string key UK
    string search_text
    string sort_key
  }
  GENRE {
    int id PK
    string name
    string key UK
    string search_text
    string sort_key
  }
  SONG_ARTIST {
    int song_id PK
    int artist_id PK
    int position
  }
  SONG_GENRE {
    int song_id PK
    int genre_id PK
    int position
  }
  LISTEN {
    int id PK
    int song_id FK
    int started_at
    int updated_at
    int tz_offset_min
    int local_day
    int listened_ms
    int is_play
  }
  PLAYLIST {
    int id PK
    string name
    int created_at
    int updated_at
  }
  PLAYLIST_ITEM {
    int id PK
    int playlist_id FK
    int song_id FK
    int position
  }
```

`song.uuid` and `song.cover_hash` are nullable. `uuid` is NULL for files without a `SONG_ID` and for duplicates. `cover_hash` is filled lazily (C5).

**Additional tables (not in the diagram):**
- `queue_item` (`position`, `song_id`) and a one-row `playback_state` (current index, position in ms, shuffle, repeat, speed). Playback owns both (FR-8).
- `eq_preset` (`id`, `name`, `preamp_db`, `band_gains` as a JSON list of 10 numbers). Built-in presets ship in code.

**DataStore (scalar settings):** scan folders and excludes, audio focus options, the current EQ curve and on/off state, the ReplayGain mode, crossfade length, theme, and the time of the last export. See section 5.8 for the defaults.

#### 5.1.3 Entity resolution rules (FR-4 to FR-6)
1. Split `artist_raw` (and `genre_raw`) on commas.
2. Trim each piece and collapse repeated spaces. Drop empty pieces, so `Drake, , Bad Bunny` gives two artists.
3. The matching key is that text normalized to Unicode NFC and lowercased with a locale-independent rule. NFC only ensures the same accented letter written two ways compares equal. It does not fold accents (Beyoncé ≠ Beyonce).
4. Look up the key in `artist`. If a row exists, link to it. Otherwise create a row with the text as typed, which becomes the display name.
5. If the same artist appears twice in one string, it is linked once, at its first position.
6. `position` is the 0-based order in the tag string, so the display order matches the tag.
7. A song with no artist or genre tag gets no links. The UI shows it as "Unknown". It still counts in top songs and is left out of artist and genre rankings.

*Example:* `Con Calma` with artist `Daddy Yankee, Snow` creates two artist rows and two `song_artist` links. Each artist gets the song's full listen time and play.

**Display-name edge case:** if the last song using "Drake" is retagged "DRAKE", the old row is deleted first (it is orphaned), so the new casing is created. If other songs still use "Drake", the retagged song links to the existing "Drake" row. Stats merge correctly and the display name stays as first seen.

**Albums:** keyed by normalized title plus album artist. When the album artist tag is empty, the key is normalized title plus folder, so two different "Greatest Hits" albums don't merge. Album artist is a plain string on the album, not an entity, and stats do not use it.

**Search and sort keys (C4):** `search_text` is the lowercased, NFC-normalized, accent-folded concatenation of the title, artist, album and genre strings (for artists, genres and albums, their own name). `sort_key` is the lowercased NFC title (or name). Both are computed in code on every scan and edit. Accent folding applies to search only and never to entity identity. The `%` and `_` characters are escaped in `LIKE` queries.

#### 5.1.4 Listening records (`listen`)
- **One row per pass through a track.** A pass is from when a queue item starts until the player moves to another item, stops, or the track loops under repeat-one. Pausing does not end it.
- **The row is updated in place** at each checkpoint (about every 30 seconds) and on pause, stop and skip. A crash therefore leaves the last checkpoint.
- **`listened_ms`** is the audio actually played, excluding seeks and independent of speed.
- **`is_play`** becomes 1 when `listened_ms` reaches 60% of the song's duration (A4).
- **`local_day`** is the whole number of days since 1970-01-01 of the local date when the pass started: `floor((started_at + tz_offset_min × 60000) / 86400000)`. A pass that crosses midnight counts toward its start day.
- **Time ranges** are indexed ranges on `local_day`. A Sunday-start week begins at `d − ((d + 4) mod 7)`, because 1970-01-01 was a Thursday. Month and year bounds are computed in code from the local date. All time has no bound.
- **Rankings** are computed at query time:
  - Songs: `SUM(listened_ms)` and `SUM(is_play)` grouped by `song_id`.
  - Artists and genres: the same sums joined through `song_artist` or `song_genre`.
  - No rollup tables until a measured slowness justifies them.

#### 5.1.5 Missing files
- If a scan no longer finds a song's file, the row is flagged `is_missing` with `missing_since`. It is hidden from browsing, and its stats and playlist entries stay.
- If the file reappears at the same path, the flag clears.
- A manual "remove missing songs" action deletes the song, its playlist entries and its listen history, after a confirmation showing how many listens will go.
- Moves and renames are handled by the identity rules (section 5.3.4).

#### 5.1.6 Indexes and constraints
- **Unique:** `song.path`, `song.uuid` (nullable), `artist.key`, `genre.key`, `album.key`, and `listen(song_id, started_at)`.
- **Indexes:** `song(folder)`, `song(album_id)`, `song_artist(artist_id)`, `song_genre(genre_id)`, `listen(local_day)`, `listen(song_id, local_day)`, `playlist_item(playlist_id, position)`.
- **Checks:** `listened_ms ≥ 0`, and `is_play` is 0 or 1.
- Search is a substring match on `search_text`, with no index. That is acceptable at the planned scale and is measured in section 7.3.

#### 5.1.7 Derived data, ReplayGain and migrations
- **Rebuildable by scanning:** song metadata, albums, artists, genres, links.
- **Not rebuildable:** `listen`, playlists, `eq_preset`, the queue. Song ids are what `listen` and playlists point to, so the song table is never dropped to "rescan from scratch".
- **ReplayGain:** four numeric columns (track and album gain in dB, track and album peak) parsed from the tags during the scan. If a tag is missing or unparseable the column is NULL and no gain is applied.
- **Migrations:** Room schema export is committed to the repo, there is no destructive fallback, and the database file is copied once before each schema migration (only the latest copy is kept).

### 5.2 APIs and interfaces
There is no network API. The interfaces are Kotlin interfaces between components, plus the contracts in section 5.3.

#### 5.2.1 Conventions
- **Reads** are `Flow`s straight from the database, so screens update by themselves.
- **Writes** are `suspend` functions. Expected failures (file missing, permission, stale file) come back as typed results, not exceptions.
- **Ids** are `Long` internally. `uuid` is a `String` used for identity matching only.
- **Serialization of file work:** one mutex covers scans and tag writes, so a scan never reads a half-written file.
- **Idempotency:** a scan can be repeated safely, and a tag edit uses "set these fields" semantics.
- **Optimistic concurrency:** a tag edit carries the file fingerprint (size and modified time) from when it was last read. If the file changed since, the write is refused.

#### 5.2.2 Interfaces (signatures)
```kotlin
interface LibraryRepository {
  fun songs(sort: SongSort, filter: SongFilter = All): Flow<List<SongRow>>   // filter: All | Album | Artist | Genre
  fun albums(sort: AlbumSort): Flow<List<AlbumRow>>
  fun artists(sort: EntitySort): Flow<List<EntityRow>>
  fun genres(sort: EntitySort): Flow<List<EntityRow>>
  fun folder(path: String): Flow<FolderContents>
  fun search(query: String): Flow<SearchResults>
  suspend fun song(id: Long): SongDetail?

  fun playlists(): Flow<List<PlaylistRow>>
  fun playlist(id: Long): Flow<PlaylistDetail>
  suspend fun createPlaylist(name: String): Long
  suspend fun renamePlaylist(id: Long, name: String)
  suspend fun deletePlaylist(id: Long)
  suspend fun addToPlaylist(id: Long, songIds: List<Long>)
  suspend fun removeFromPlaylist(itemIds: List<Long>)
  suspend fun movePlaylistItem(itemId: Long, toPosition: Int)

  val scanState: StateFlow<ScanState>
  suspend fun scan(trigger: ScanTrigger): ScanReport     // AppOpen | Resume | Manual | AfterEdit(songId)
  fun fileIssues(): Flow<List<FileIssue>>                // no SONG_ID, duplicate SONG_ID, unreadable
  suspend fun purgeMissing(): PurgeReport
  suspend fun export(out: OutputStream): ExportReport
  suspend fun import(input: InputStream): ImportReport
}

interface TagService {
  suspend fun read(path: String): TagReadResult
  suspend fun readCover(path: String): ByteArray?
  suspend fun write(edit: TagEdit): TagWriteResult
}
data class TagEdit(path: String, expected: FileFingerprint,
                   fields: Map<TagField, String?>, cover: CoverChange)  // Keep | Remove | Replace(bytes)
// TagField: Title, Artist, Album, AlbumArtist, Genre, Year, TrackNo, DiscNo

// UI uses Media3's MediaController for play, pause, seek, next, previous, shuffle, repeat, speed.
interface PlaybackActions {
  suspend fun play(songIds: List<Long>, startIndex: Int = 0, shuffle: Boolean = false)
  suspend fun enqueue(songIds: List<Long>, at: QueuePosition)       // Next | End
  fun setSleepTimer(timer: SleepTimer)                              // Minutes(n) | EndOfTrack | Off
}

data class SoundSettings(eqEnabled: Boolean, bandGainsDb: List<Float> /*10*/, preampDb: Float,
                         replayGain: ReplayGainMode /*Off | Track | Album*/, crossfadeMs: Int)
interface SoundRepository {
  val settings: Flow<SoundSettings>;  suspend fun update(s: SoundSettings)
  val presets: Flow<List<EqPreset>>;  suspend fun savePreset(name: String): Long;  suspend fun deletePreset(id: Long)
}

sealed interface StatsRange { Day(date); Week(date) /*Sunday start, any date inside*/; Month(ym); Year(y); AllTime }
enum class Metric { ListenTime, Plays }
interface StatsRepository {
  fun topSongs(range: StatsRange, metric: Metric, limit: Int = 50, within: Within? = null): Flow<List<SongStat>>  // Within: Artist(id) | Genre(id)
  fun topArtists(range: StatsRange, metric: Metric, limit: Int = 50): Flow<List<EntityStat>>
  fun topGenres(range: StatsRange, metric: Metric, limit: Int = 50): Flow<List<EntityStat>>
  fun totals(range: StatsRange): Flow<Totals>
}
// Every stat row carries both plays and listenedMs. The metric only chooses the sort order.
class StatsRecorder { fun attach(player: Player) }   // listens to the player; Playback calls this once

data class FocusSettings(
  onTransientLoss: Pause | Ignore,                    // calls, alarms
  onDuckableLoss: Duck(percent) | Pause | Ignore,     // navigation prompts, notifications
  onPermanentLoss: Pause | Ignore,                    // another media app takes over
  resumeAfterTransient: Boolean,
  pauseOnHeadphonesUnplugged: Boolean)
```

#### 5.2.3 Rules that follow from the interfaces
- `SONG_ID` and the ReplayGain fields are never edited by the app and must survive every tag write untouched.
- A tag edit uses set semantics. An absent field is unchanged, and a null or empty value clears it.
- A batch edit is per-file atomic, not all-or-nothing. It continues past per-file failures, stops on systemic ones (permission, no space), and reports a result for each file.
- The scan and tag-write mutex means a tag edit waits while a scan is running.
- Editing the song that is currently playing is allowed (see section 5.4, Flow B).

### 5.3 Cross-boundary contracts

#### 5.3.1 Tag fields in the audio files
These are the field names expected per format. They must be verified against the owner's real files (see section 7.6), since rsgain and the owner's script chose the custom ones.

| Logical field | MP3 (ID3v2) | M4A | FLAC / Vorbis |
|---|---|---|---|
| Title, Artist, Album | TIT2, TPE1, TALB | ©nam, ©ART, ©alb | TITLE, ARTIST, ALBUM |
| Album artist | TPE2 | aART | ALBUMARTIST |
| Genre | TCON | ©gen | GENRE |
| Year | TDRC (v2.4) or TYER (v2.3) | ©day | DATE |
| Track, disc | TRCK, TPOS | trkn, disk | TRACKNUMBER, DISCNUMBER |
| Cover | APIC | covr | picture block |
| `SONG_ID` | TXXX:SONG_ID | freeform atom | SONG_ID |
| ReplayGain | TXXX:REPLAYGAIN_* | freeform atoms | REPLAYGAIN_* |

Rules:
- `SONG_ID` and the ReplayGain fields are read-only for the app and preserved on write.
- The app writes exactly the string typed, with no reformatting. The resolver does the trimming and splitting on read (FR-16).
- A field is always written as a single string.
- If a tool left several values in one frame, they are joined with ", " on read (to verify against the chosen library).
- If Opus files are ever added, ReplayGain is stored in a different scale (R128 fields). The current MP3 and AAC files are unaffected.

#### 5.3.2 Export file (JSON, version 1)
The file lists only the songs that are referenced by listens or playlists. Listens and playlist items point into the `songs` list by position. `local_day` is recomputed on import.

```json
{
  "format": "music-player-export",
  "version": 1,
  "exported_at": 1765100000000,
  "songs": [
    { "uuid": "3f2b8c1e-5a7d-4e9b-b1c2-9d0e4f6a7b81", "path": "/storage/emulated/0/Music/Con Calma.mp3",
      "title": "Con Calma", "artist": "Daddy Yankee, Snow" }
  ],
  "listens": [
    { "song": 0, "started_at": 1765000000000, "tz_offset_min": 60, "listened_ms": 190000, "is_play": 1 }
  ],
  "playlists": [
    { "name": "Gym", "created_at": 1760000000000, "items": [0] }
  ],
  "eq_presets": [
    { "name": "Warm", "preamp_db": -2.0, "band_gains_db": [3,2,1,0,0,0,0,-1,-1,-2] }
  ]
}
```

**Import rules:**
- Songs are matched by UUID first, with path as the fallback.
- Import is additive and repeatable: listens are deduplicated by song and start time, playlists whose name already exists are skipped and reported, and songs that cannot be matched are skipped and reported.
- Import runs in a single transaction. A bad format or version imports nothing.

#### 5.3.3 Tag write request and responses
Request:
```json
{ "path": "/storage/emulated/0/Music/Con Calma.mp3",
  "expected": { "size": 4812334, "modified": 1764500000000 },
  "fields": { "artist": "Daddy Yankee, Snow", "genre": "Reggaeton, Pop" },
  "cover": "keep" }
```
Responses:
```json
{ "result": "success", "fingerprint": { "size": 4812410, "modified": 1765100123000 } }
{ "result": "stale_file", "actual": { "size": 4812500, "modified": 1765099000000 } }
{ "result": "verify_failed", "original_untouched": true }
```
- `success` is returned only after the temp copy is written, verified and renamed over the original.
- `stale_file` means nothing was written.
- `verify_failed` means the temp copy did not match what was intended. It is discarded and the original is untouched.
- The other failures are `file_missing`, `permission_denied`, `unsupported_format`, `not_enough_space` and `io_error`.

#### 5.3.4 Song identity rules
Identity is the UUID in the `SONG_ID` field when present, and the path otherwise. A scan applies these rules to each file it reads:

| Case | Result |
|---|---|
| File has a UUID, and a song with that UUID is at this path | Same song, update its fields |
| UUID matches a song at a different path whose file still exists | Duplicate ID. This file is path-only (`uuid` NULL) and flagged |
| UUID matches a song at a different path whose file is gone | Moved. Update the path |
| UUID found nowhere, and a song exists at this path | Adopt: set or replace that song's UUID (first script run, or a regenerated UUID) |
| UUID found nowhere, and no song at this path | New song |
| No UUID in the file, and a song exists at this path | Keep the song and flag "ID missing in file" |
| No UUID, no song at this path | New song, flagged "no ID" |

A regenerated UUID on an existing path keeps the song and its history, because the path is unique. The app never writes a UUID itself during a scan. UUIDs are written only by the owner's separate script (UUID v4, skipping files that already have one) and preserved by the tag editor.

### 5.4 Component interactions

#### Flow A: play and record stats (NFR-2, NFR-3)
1. **UI** calls `play(songIds, startIndex)`.
2. **Playback service** loads the song rows, builds the media items (file URI, song id, UUID, ReplayGain values), requests audio focus, and starts playing. It saves `queue_item` and `playback_state`, debounced.
3. **Sound** applies ReplayGain (per the chosen mode), then preamp, EQ and the limiter.
4. **Recorder** listens to the player:
   - At the start of each queue item it opens an in-memory pass: song id, start time, timezone offset, duration, listened time 0.
   - While playing, it ticks about once per second and adds the change in playback position since the last tick, unless a seek happened. Seek events reset the reference position without counting. At speeds other than 1x the added time is media time, so it is speed-independent.
   - Pass boundaries: a transition to another item, a repeat-one loop, stop, or the end of the queue. Pause and resume do not end a pass.
   - Checkpoint every 30 seconds, and on pause, stop, skip and track end: insert the `listen` row on the first checkpoint, then update it in place. When `listened_ms` reaches 60% of the duration, set `is_play`.
5. Rows with less than 1 second listened are never written (A11).

**Failure paths:**
- **Kill or crash:** the row keeps its last checkpoint, so at most about 30 seconds plus the current tick are lost.
- **Database write fails:** the pass stays in memory and retries at the next checkpoint. Playback is never blocked.
- **Unknown duration:** the player's duration is used once prepared. Until then `is_play` stays 0.
- **Clock or timezone change mid-pass:** the pass keeps the values it started with.

#### Flow B: tag edit (NFR-1)
1. **UI** shows the current values from the database. On save it sends a `TagEdit` with the song's stored fingerprint.
2. **Library** takes the file mutex. If a scan is running, the edit waits.
3. **Pre-checks:** the file exists, its size and modified time match the fingerprint (else `stale_file`), and there is enough free space for a temporary copy (else `not_enough_space`).
4. **Tags** copies the file to a hidden temp file in the same folder, so the final rename stays on one filesystem. It writes the tags into the copy.
5. **Verify** the copy by re-reading it: every edited field equals the request exactly, `SONG_ID` and the ReplayGain fields are unchanged, and the duration is unchanged. Then open the copy with the platform media extractor to confirm it parses and its duration matches (C6).
6. **Replace** the original by renaming the temp file over it. Then read the new fingerprint.
7. **Library** (still holding the mutex) re-reads the file and updates the database in one transaction. It deletes the song's old artist and genre links, deletes entities left without songs, resolves the new names, inserts the new links, regroups the album and recomputes `search_text` and `sort_key`. The UI updates from its flows.

**Failure paths:**
- **Any failure before step 6:** the temp file is deleted and the original is untouched.
- **Crash before step 6:** a leftover temp file stays. Scans ignore hidden temp files and clean up old ones.
- **Crash after step 6 but before step 7:** the next scan sees the changed fingerprint and re-reads the file, so the database always catches up with the file.
- **Editing the song that is playing:** allowed. If playback errors afterward, the service re-prepares the item at the same position (to verify: how Android's storage layer behaves when a file is replaced while open).
- **What verification cannot prove:** it compares tags and duration and checks that the file parses, not the audio bytes. Spike S1 must show that the chosen library never changes audio data, by hashing the audio portion before and after on real files (see section 7.1).

#### Flow C: scan
1. **Trigger:** app open, return to the app after 30 minutes away, manual refresh, or after an own edit. Take the mutex.
2. **Enumerate** audio files under the chosen folders. Skip excluded folders and hidden or temp files.
3. **Compare** with the database by path. Unchanged files (same size and modified time) are skipped. Files that failed to read last time are retried.
4. **Read tags** for new or changed files first, before any database transaction. For each file, write a crash marker with its path before reading and clear it after (C3). A file with a stale marker is skipped and listed as unreadable. Embedded cover data is capped at 20 MB (A9).
5. **Resolve identity** with the table in section 5.3.4, then apply changes in batches of about 200 songs per transaction: update the song, resolve entities, replace links, regroup the album, and compute `search_text` and `sort_key`.
6. **Mark missing:** files in the database that were not found become `is_missing`. Then delete orphaned entities and clean up old temp files.

**Safety rule:** if a scan root could not be listed (for example an unmounted card, or revoked permission), or enumeration returned nothing while the database has songs, step 6 is skipped and the problem is reported. A failed listing never hides the library.

Scan reads have timeouts (C7). The cover hash is not computed here (C5).

#### Flow D: audio focus and headset
1. **Start playing:** request audio focus (music usage). If denied, stay paused and show a short message.
2. **On a focus change,** read the focus settings:
   - Pause: remember "paused by focus".
   - Duck: lower the volume to the set percentage, and restore it when focus returns.
   - Ignore: do nothing. For a permanent loss this is the default: playback continues at the same volume. A play press by the owner re-requests focus.
3. **Focus returns after a temporary pause:** resume only if "resume after interruption" is on, the flag is set, and the owner did not pause or play in between. A permanent loss set to Pause pauses with no auto-resume.
4. **Headphones unplugged:** pause if the setting is on, with no auto-resume.
5. **Media keys:** play/pause toggles, and next, previous and stop do what they say. If no session is active and play/pause arrives (for example the power button after the app was closed), the service restores the saved queue and starts playing (to verify: the Media3 mechanism for resuming from a media button).

### 5.5 Internal design rules
- **Lock order:** file mutex first, then file I/O, then a database transaction. Never hold a database transaction during file I/O.
- **Timeouts (C7):** scan reads and tag writes have timeouts, and the mutex is always released in a `finally` block, so a hung operation on unmounted storage cannot freeze scans or edits.
- **Transactions:** scan batches; one per tag-edit database update; one per playlist operation; import in a single transaction.
- **Idempotency:** scan, import and checkpoint updates are all safe to repeat.
- **Threads:** the player and recorder ticks run on the main thread. Database and file work goes through I/O dispatchers.
- **Retention:** listens forever; temp files cleaned on scan; only the latest pre-migration database copy; the thumbnail cache is capped at 50 MB (A8).
- **Scheduled export (C1):** on app open, if the last export is older than 7 days, the app writes an export file to the chosen folder and keeps the last 5. The time of the last export is stored in DataStore.

### 5.6 Error handling

| Situation | Response | What the owner sees |
|---|---|---|
| All-files access not granted | No scan, empty library | A prompt with a button to the system setting |
| Scan folder unreadable | Skip the missing step | "Couldn't read folder X, library unchanged" |
| File unreadable during scan | Skip it, list as an issue, retry next scan | Entry in Files with issues |
| File with a stale crash marker | Skip it, list as an issue | Entry in Files with issues |
| File missing or undecodable at play time | Skip to the next item | Brief message, playback continues |
| Tag write: `stale_file` | Nothing written | "File changed since loaded. Reload?" |
| Tag write: `verify_failed` | Temp discarded | "Couldn't save safely, file unchanged" |
| Tag write: `not_enough_space` | Nothing written | "Not enough free space to save safely" |
| Tag write: `permission_denied` | Stop the batch | Prompt to check the permission |
| Stats write fails | Keep in memory, retry at the next checkpoint | Nothing (logged) |
| Database won't open or migrate | Never wipe it | A screen offering to restore the last pre-migration copy |
| Import: bad format or version | Import nothing | Error message |
| Import: unmatched songs | Skip them | Counts of imported and skipped |
| Scheduled export fails | Retry on the next app open | Entry in the diagnostics log |
| Audio focus denied | Stay paused | "Another app is using audio" |

### 5.7 Security and privacy specifics
- **No network:** the app declares no INTERNET permission (A1, NFR-6).
- **No cloud backup (C2):** Android's automatic backup of app data is disabled, so listening history is never uploaded by the system. Protection comes from the scheduled export.
- **Exports** contain listening history and file paths. They are plain JSON written to a folder the owner chooses, and protecting that folder is the owner's responsibility.
- **Parser safety (C3):** the crash-loop guard and the cover size cap protect against a malformed file crashing the scan on every launch.
- **Exported components:** only the media session service is exported, as the system and Bluetooth media controls require.
- **Queries** are parameterized, and `LIKE` wildcards are escaped in search input.
- **Dependencies:** versions are pinned. The tag library sits behind an interface, so it can be swapped if it becomes unmaintained.
- **Never logged:** audio data, and tag contents beyond field names and paths.

### 5.8 Configuration and secrets
There are no secrets, accounts or network settings.

**Permissions (to verify for Android 14):** all-files access; foreground service with the media-playback type; notifications (for the media notification); wake lock for screen-off playback; ignoring battery optimizations (C8). No internet permission.

**First run:** the owner picks scan folders (suggestion: the Music folder) and is prompted for all-files access and the battery-optimization exemption.

**Diagnostics log (C9):** a rolling file of the last ~500 events (scan summaries, tag write results, errors, recorder failures, export results), viewable and shareable from settings.

| Setting | Default |
|---|---|
| Scan folders, excludes | Chosen on first run, no excludes |
| Rescan after being away | 30 minutes |
| Transient loss (calls, alarms) | Pause |
| Duckable loss (navigation, notifications) | Duck to 20% |
| Permanent loss (another media app) | Ignore |
| Resume after interruption | On |
| Pause when headphones unplugged | On |
| EQ | Off, all bands 0 dB, preamp 0 dB |
| ReplayGain mode | Track |
| Crossfade | Off |
| Scheduled export | On, every 7 days, keep 5 |
| Theme | Follow system |

**Constants in code, not settings:** play threshold 60%, checkpoint every 30 s, minimum 1 s listened to store a row, cover read cap 20 MB, thumbnail cache cap 50 MB.

## 6. Quality Evaluation

### 6.1 Verdict

| Attribute | Verdict | Main gap | Addressed by |
|---|---|---|---|
| Security | Adequate | A bad file could crash the scan on every launch; backup policy was implicit | C2, C3 |
| Performance | Adequate | Non-ASCII search and sorting; scan, EQ and stats timings unmeasured | C4, C5, section 7.3 |
| Scalability | Strong | None at 10x growth | None needed |
| Reliability | Needs work | Stats backup depended on the owner; a tag-write bug could damage audio undetected; background killing | C1, C2, C3, C6, C7, C8 |
| Maintainability | Adequate | Boundaries rely on discipline; several logic hot spots | C10 |
| Observability | Needs work | Logcat only, not readable on the phone | C9 |
| Cost and operations | Strong | Loss of the signing key forces a reinstall | C11 |

### 6.2 Security
- **Approach:** no internet permission, an app-private database, all-files access, parameterized queries, and one exported component (the media service).
- **Gaps closed:** the crash-loop guard and cover size cap (C3), and an explicit decision to disable cloud backup (C2). Search input escaping is an implementation rule.
- **Accepted risks:** all-files access is broad, which is acceptable for an offline personal app. A native tag library may become unmaintained, and the `TagService` interface limits the damage.

### 6.3 Performance
- **Hot paths:** library lists (served from the database), search, the scan, the EQ in the audio path, and the stats queries.
- **Gaps closed:** SQLite's built-in case-insensitivity covers only ASCII, so search and sort use `search_text` and `sort_key` computed in code (C4). Cover hashes are computed lazily instead of during the scan (C5).
- **Cannot be promised until measured:** scan speed at 10,000 files, EQ CPU use on the target phone (about 960,000 filter updates per second, see section 2.4), and startup on a cold library. These are measured in milestone M11 (section 7.1).
- **Stats queries:** indexed `local_day` ranges stay cheap even after years of data.

### 6.4 Scalability
- **What breaks first at 10x (about 7,500 songs):** scan time, then list smoothness. Neither is close to a limit.
- **Data growth:** about 5.5 MB of listens per year in the heavy case.
- **Large queues:** "play all" on a very large library writes every queue row in one transaction, debounced.
- **Accepted risks:** none.

### 6.5 Reliability
- **Approach:** temp-copy-then-replace tag writes, checkpointed stats, the "never hide the library on a failed scan" rule, and a pre-migration database copy.
- **Gaps closed:**
  - Scheduled export and disabled cloud backup protect the listening history (C1, C2).
  - The playability check adds a second layer to tag-write verification (C6).
  - Timeouts keep a hung operation from freezing scans and edits (C7).
  - A battery-optimization prompt reduces background killing (C8).
- **Accepted risks:**
  - Verification compares tags and duration and checks that the file parses. Whether the library ever alters audio bytes is settled by spike S1.
  - Atomic rename on shared storage is unverified until spike S1.
  - Background killing depends on the phone vendor.
  - A restore is only a backup if it works, so the restore drill is part of the test plan (section 7.3).

### 6.6 Maintainability
- **Approach:** one module with a package per component, a pure entity resolver, a `TagService` interface, and injected clock and player in the recorder for testing.
- **Gap closed:** a boundary test enforces the allowed package dependencies (C10).
- **Hot spots needing table-driven tests:** the identity rules (seven cases), the recorder's pass logic, the EQ filter math, and the safe write.
- **Contract drift:** the tag field names per format are hard-coded, so fixture files for each format must be tested.
- **Biggest scope risk:** crossfade, which is built last and may be dropped.

### 6.7 Observability
- **Gap closed:** an in-app diagnostics log of the last ~500 events, viewable and shareable from settings (C9).
- **Accepted risks:** no remote telemetry, by design. Debugging beyond the log requires a computer.
- **Never logged:** audio data, and tag contents beyond field names and paths.

### 6.8 Cost and operations
- **Running cost:** none. There is no server, account or subscription.
- **Operational burden:** yearly Android and Media3 upgrades, and tag library maintenance.
- **Gap closed:** a backed-up signing key, and an export before any change of key (C11).

## 7. Implementation Guidance

### 7.1 Build order
Sizes are relative (S, M, L). No time estimates were requested.

| # | Milestone | Delivers | Size | Notes |
|---|---|---|---|---|
| M0 | Spikes | Answers to the biggest unknowns (below) | M | Do first |
| M1 | Foundations | Project, Room schema with exported schemas, entity resolver, identity rules with tests, settings store, diagnostics log, boundary test | M | Pure logic, low risk |
| M2 | Scan and browse | Permission flow, scan with crash guard, timeouts and lazy covers, library screens, search, Files with issues | L | First end-to-end slice, read-only |
| M3 | Playback core | Media3 service, queue, shuffle, repeat, notification, queue restore, media keys and resume, battery prompt | L | |
| M4 | Export and import | Export, import, scheduled export | S | Must come before M5 |
| M5 | Stats | Recorder, listen rows, queries, stats screens | L | Needs M3 and M4 |
| M6 | Sound | EQ, preamp, ReplayGain, limiter, presets | L | Needs spike S2 |
| M7 | Focus and extras | Own focus manager, sleep timer, speed | M | Slot anywhere after M3 |
| M8 | Tag editor | Safe write, batch, cover art, stale handling, playability check | L | Needs spike S1 |
| M9 | Playlists | Playlist screens and playback | M | Slot anywhere after M3 |
| M10 | Crossfade | Crossfade, if spike S4 says it is feasible | M to L | Last, optional |
| M11 | Hardening | Restore drill, measurements on a synthetic dataset, edge-case tests, release build | M | |

**Safety net first:** stats recording must not be used day to day until M4 is done, because that is when the listening history gains a backup. Until then, treat the data as disposable.

**Spikes (timeboxed, on copies of the real files):**
1. **S1: tags and safe write.** Try the candidate tag libraries: read `SONG_ID`, the rsgain fields, covers and multi-value frames. Write with the temp-copy-and-rename approach and confirm the custom fields survive. Hash the audio data before and after, and test rename semantics with all-files access on Android 14.
2. **S2: EQ.** Prove a Media3 audio processor can run 10 biquad filters in float, measure CPU, and check there are no clicks when gains change.
3. **S3: playback shell.** A minimal service that resumes from the headset's play/pause key when the app is closed, and behaves correctly with permanent focus loss set to Ignore. Also check gapless playback on MP3 and AAC files.
4. **S4: crossfade.** Only after M6. The result decides M10.

### 7.2 Project structure
```
app/src/main/kotlin/<package>/
  ui/            Compose screens and view models
  playback/      Media3 service, focus manager, sleep timer, resume
  sound/         EQ processor, ReplayGain, presets
  stats/         recorder, queries
  library/       scan, identity rules, entity resolver, playlists, export/import
  tags/          TagService interface, implementation, safe write
  data/          Room database, DAOs, migrations
  settings/      DataStore, settings types
  diagnostics/   rolling event log
app/schemas/     exported Room schemas (committed)
app/src/test/    unit tests
app/src/androidTest/   instrumented tests and fixture audio files
docs/            this design document
```

### 7.3 Testing
- **Unit:** entity resolver; the identity rules table (all seven cases); stats range math (Sunday-start weeks, month and year bounds); ReplayGain gain with peak limiting; EQ filters against reference sine sweeps; recorder pass logic using a fake clock and a fake player (seeks, speed changes, repeat-one, pauses, kills); the boundary test (C10).
- **Integration:** scan against fixture files for each format; tag read and write round trips; Room migrations; import and export round trip.
- **Real-file safety (instrumented):** tag writes on copies of real files with audio hashes compared before and after; crash simulation between write steps; custom fields preserved.
- **Security fixtures:** truncated MP3, zero-byte file, wrong extension, huge cover image, duplicate `SONG_ID`. These exercise the crash guard and the Files-with-issues screen.
- **End to end:** play a song, then the listen row and stats appear; edit a tag, then the entities and stats update.
- **Performance:** a synthetic dataset of 10,000 songs and a year of heavy listens, to measure scan time, search, stats queries and EQ CPU.
- **Restore drill:** export, install fresh, import, and compare the stats.

### 7.4 Deployment
- **Builds:** debug and release. The debug build has a separate application id suffix, so test data never mixes with real listening history.
- **Install:** a signed release APK installed by file or adb, with no update channel. Updates install over the old version only with the same signing key.
- **Signing key (C11):** keep a backed-up copy of the key. Export data before any change of key, since a key change forces an uninstall and wipes app data.
- **CI:** none needed to start. Local Gradle builds are enough, and CI can be added later.
- **Migrations:** schemas exported, migration tests, no destructive fallback, and one pre-migration database copy (section 5.1.7).
- **Backups:** the scheduled export (C1).

### 7.5 Risk register

| Risk | Likelihood / impact | Mitigation |
|---|---|---|
| Tag library can't preserve custom fields, or alters audio data | Medium / High | Spike S1, the `TagService` interface allows swapping, playability check (C6) |
| Replace-by-rename isn't allowed or atomic on Android 14 shared storage | Medium / High | Spike S1. Fallback: a verified temp-copy write-back |
| Custom EQ is too heavy or glitchy | Low / Medium | Spike S2. Fallback: the system equalizer with fewer bands |
| Crossfade turns out too costly | Medium / Low | Built last, and can be dropped |
| Phone vendor kills the playback service | Medium / Medium | Battery prompt (C8), foreground service |
| Stats inaccurate around seeks, speed changes and repeats | Medium / High | Fake-player tests plus manual scenarios |
| Loss of listening history | Medium / High | Scheduled export (C1), no cloud backup (C2), keystore backup (C11) |
| A malformed file crashes the scan | Low / High | Crash guard (C3), security fixtures |
| rsgain or `SONG_ID` field names differ by format | Low / Medium | Test against the real files |
| Android changes in a future version | Medium / Medium | Update dependencies yearly |

### 7.6 Verify when building
1. Direct file write and rename with all-files access on Android 14.
2. Replace semantics for the temp-then-replace write on shared storage.
3. Tag library choice, maintenance and Android 14 compatibility, plus custom field read, write and preservation, multi-value frame reporting, byte-for-byte audio preservation, and which ID3v2 version it writes.
4. The exact field names in the real files for `SONG_ID`, ReplayGain and the M4A atoms.
5. Media3's audio processor API and sample formats (EQ).
6. Crossfade feasibility.
7. The Media3 setting that turns off its built-in audio focus handling.
8. How the Media3 session reports headset keys, and the media-button resume mechanism when no session is active.
9. Android 14's behavior when an app ignores a permanent focus loss.
10. Behavior when a playing file is replaced.
11. The manifest permissions for Android 14 (all-files access, media-playback foreground service, notifications, wake lock, battery-optimization exemption).
12. The playability check API (C6).
13. Gapless playback on the real MP3 and AAC files.
14. Architecture-test tooling (C10).
15. Media3 test utilities for a fake player.

### 7.7 First steps
1. Run spike S1 on copies of the real files, since it decides whether the Tags design holds.
2. Create the project, with the Room schema from section 5.1, the entity resolver and the identity rules, all with tests (M1).
3. Build the scan and the library screens on the existing 750 songs (M2), then run spike S3 before starting playback.

## 8. Open Questions

### 8.1 Unresolved decisions
- **Tag library:** which library to use is decided by spike S1 (section 7.1). The `TagService` interface keeps the choice swappable.
- **Crossfade:** whether it stays in scope is decided by spike S4.
- **Safe-write fallback:** if rename-over is not allowed on Android 14 shared storage, the fallback write-back strategy needs its own short design after spike S1.

### 8.2 Items to verify
See section 7.6 for the full list.

### 8.3 Assumptions to confirm during the build
A8 to A12 in section 2.5 (thumbnail cache cap, cover read cap, EQ band layout and ranges, the 1-second minimum row, the 30-minute rescan delay) were proposed, not stated by the owner, and can be changed cheaply.

### 8.4 Not covered by this document
- Screen layouts, navigation and visual design.
- Accessibility and localization.
- DSP parameters beyond the band layout (limiter attack and release, filter Q values).
- Notification layout and onboarding copy.
- Sort rules such as ignoring a leading "The".
- A plan for future Android versions beyond yearly dependency updates.
