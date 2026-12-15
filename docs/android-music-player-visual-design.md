# Android Music Player Visual Design Document

**Status:** Design agreed in a guided session. All defaults proposed during the session were confirmed by the owner on 2026-12-08 (sections 8.2 and 8.3). Remaining open items are verification tasks in section 10.
**Date:** 2026-12-08
**Scope:** Visual design, navigation and screen layouts for the offline Android music player. This is a companion to `android-music-player-design.md` and covers what that document lists as not covered in its section 8.4: screen layouts, navigation, visual design, accessibility, notification layout and onboarding. It does not change the architecture. Where this document needs a small addition to the design document, section 9 lists it.

## 1. Overview

### 1.1 Purpose and scope
The app is a single-user, fully offline music player for local files (design doc section 1.1). This document defines how it looks and how the owner moves through it. Visual references come from the owner's current music app, whose card grid and floating mini player the owner likes.

### 1.2 Design principles
1. **Stock Material 3 first, customize on purpose.** UI polish is last in the owner's priority list (design doc section 1.2). Use standard Material 3 components, with a few deliberate customizations: a fixed palette, a bundled font, a card grid and a floating bottom bar.
2. **The artist and genre entities show in the UI.** Each artist and genre is its own entity (design doc FR-4 to FR-6), so each is reachable on its own and has its own page and stats.
3. **No surprise layout shifts.** Controls stay where they are when cover art changes shape.
4. **Dense by default.** Lists are compact. The grid is opt-in.
5. **Failures use the design doc's wording.** Messages follow the error table in design doc section 5.6.

### 1.3 Not covered
- Localization.
- Sorting inside album, artist, genre and folder pages. Only playlist pages have a sort sheet (section 4.3).
- Tablet, foldable and landscape layouts, except that the grid column count is user-configurable (section 2.6).
- Animation design beyond honoring the system reduce-motion setting (section 6).
- Icon design and the app launcher icon.

## 2. Visual Foundations

### 2.1 Theme and color
- Light and dark themes, following the system setting (design doc section 4.1).
- The owner chose a **fixed custom palette** with the accent **#d36b73**, not Material You dynamic color.
- The palette is generated from #d36b73 as the Material 3 seed color. The values below were produced with the `@material/material-color-utilities` library (version 0.3.0, `themeFromSourceColor`). Re-generate them with the same tool if the accent changes.

| Role | Light | Dark |
|---|---|---|
| primary | #9c4049 | #ffb3b6 |
| onPrimary | #ffffff | #5f121e |
| primaryContainer | #ffdada | #7e2933 |
| onPrimaryContainer | #40000c | #ffdada |
| secondary | #765657 | #e6bdbe |
| onSecondary | #ffffff | #44292b |
| secondaryContainer | #ffdada | #5d3f40 |
| onSecondaryContainer | #2c1516 | #ffdada |
| tertiary | #76592f | #e6c08d |
| onTertiary | #ffffff | #432c06 |
| background / surface | #fffbff | #201a1a |
| onBackground / onSurface | #201a1a | #ece0df |
| surfaceVariant | #f4dddd | #524343 |
| onSurfaceVariant | #524343 | #d7c1c2 |
| outline | #857373 | #9f8c8c |
| outlineVariant | #d7c1c2 | #524343 |
| error | #ba1a1a | #ffb4ab |
| onError | #ffffff | #690005 |

**Important:** #d36b73 is the seed, not the primary color. Material 3 maps the seed to a darker tone in light theme (#9c4049) and a lighter tone in dark theme (#ffb3b6). The exact #d36b73 does not appear in the generated roles. The owner reviewed this palette and accepted it.

**Contrast.** The role pairs above come from Material 3's tonal system, which is designed to give at least 4.5:1 for text pairs. The raw #d36b73 on white is only about 3.4:1, so it should not be used for body text or as a filled button with white text.

**Backdrop (default).** The screenshots the owner shared use a dark background with a slight warm gradient. Use the flat `background` role in both themes. A gradient is not required.

### 2.2 Typography
- The app font is **Barlow Condensed**, or the owner can switch to **follow the system font** (setting in section 4.10).
- The Barlow Condensed font files are bundled in the app. The app has no internet permission (design doc A1), so downloadable fonts are not possible.
- Barlow Condensed is the default (confirmed by the owner).
- Weights used: Regular, Medium and SemiBold. Titles and headers use Medium or SemiBold.
- Condensed type reads smaller than a regular face at the same size. Minimum sizes (default): 14 sp for body text, 12 sp for secondary lines such as the artist line under a title. These must be checked on the device (section 10, item 2).
- Text in a script that Barlow does not include (for example Hangul in tags) should fall back to the system font automatically. Verify this (section 10, item 3).

### 2.3 Shape and surfaces
- Rounded shapes throughout, following the owner's current app: rounded cover art, a rounded highlight behind a selected item, and a rounded floating container for the mini player and bottom bar (section 3.2).
- Corner radii use the Material 3 shape scale. Exact values are an implementation choice.
- Elevation is expressed through tonal surface color, as in Material 3, rather than heavy shadows.

### 2.4 Cover art rules
The owner's library has mostly wide 16:9 covers (video thumbnails) mixed with square album art.

| Place | Rule |
|---|---|
| Grid cards and list tile thumbnails | Square cell, **center-cropped** (decided) |
| Now Playing | Fixed **16:9 frame**. A wide cover fills the frame. A square cover sits centered over a blurred copy of itself (decided) |
| Detail page header (default) | Same rule as Now Playing |
| Notification and lock screen | The system crops the art, so supply a square center-cropped image (default, see section 7.1) |
| Artist or genre with no art of its own (default) | A collage of covers from its songs, with a colored initial tile when none exist |

Covers come from the embedded art only and are cached as thumbnails (design doc section 4.1, cache cap A8). Now Playing needs the full-size art, extracted when needed. The 20 MB embedded-art read cap (A9) still applies.

### 2.5 Song list tile
The compact list tile is the default view for the Library tabs. It is always used inside detail pages (section 4.2).
- A square thumbnail on the left.
- Two lines: title, then the artist names as plain joined text (for example `Daddy Yankee, Snow`). Artist names in lists are not separate tappable chips (decided).
- An overflow menu button on the right. It holds the song actions, including "Go to artist". When a song has several artists, "Go to artist" opens a small picker sheet.
- Selected tiles get a rounded highlight behind them.
- Songs with no artist show "Unknown" (design doc section 5.1.3, rule 7).

### 2.6 Card grid
- An alternative to list tiles, switched by one **global** setting (list or grid) with one column count of **2 to 4**. It applies to every Library tab and to the Playlists tab (decided).
- A card is: square center-cropped art, then the title and the artist line beneath it, one line each, truncated with an ellipsis. At 4 columns this is the layout the owner showed in screenshots of their current app.
- The text sits directly below the art, with no large gap (an improvement on the reference screenshots, where there is a visible empty gap).
- Selected cards get a rounded highlight behind them, as in the reference.
- Not carried over from the reference: star ratings. Ratings are not in the design doc's scope.
- Albums, artists, genres and folders use the same card with their own art (section 2.4) and a count line instead of an artist line, for example "12 songs".

## 3. Navigation

### 3.1 Structure

```mermaid
flowchart TB
  BAR[Bottom bar]
  LIB[Library]
  PL[Playlists]
  ST[Stats]
  SE[Settings]
  BAR --> LIB
  BAR --> PL
  BAR --> ST
  BAR --> SE
  LIB --> TABS[Songs / Albums / Artists / Genres / Folders]
  LIB --> SRCH[Search]
  TABS --> DET[Detail pages]
  PL --> DET
  ST --> DRILL[Artist and genre drill-down]
  MINI[Mini player] --> NP[Now Playing]
  NP --> Q[Queue]
  NP --> SND[Sound / EQ]
  NP --> SLP[Sleep timer and speed]
  DET --> TAG[Tag editor]
  SE --> ISS[Files with issues]
  SE --> DIAG[Diagnostics]
```

The bottom bar has four destinations (decided): **Library, Playlists, Stats, Settings.** The search icon is in the top bar (decided).

### 3.2 Floating bar and mini player
- The mini player and the bottom bar sit together in one rounded floating container, following the owner's current app.
- The mini player shows a small thumbnail, the title and artist (joined text), a play/pause button and a thin **display-only** progress line (decided).
- Tap the mini player to expand it to Now Playing. Swipe sideways on it to skip to the next or previous song (decided).
- The container stays visible on the top-level tabs and on detail pages, and is hidden on full-screen screens (Now Playing, tag editor, first-run wizard).
- If nothing is loaded, the mini player is hidden and the bottom bar is shown alone. The restored queue (design doc FR-8) means this is normally only true on first run.

### 3.3 Library tabs and top bar
- Five sub-tabs in a scrollable top tab row, in this order: **Songs, Albums, Artists, Genres, Folders**. Songs is the default (default). Tabs can be swiped.
- The top bar has a **search** icon and a **sort** icon (section 4.1). Selection mode replaces the top bar (section 3.4).

### 3.4 Selection mode
- Long-press an item to start selecting. Tapping other items adds or removes them.
- The top bar becomes a selection bar with the count and these actions: play, play next, add to queue, add to playlist, and edit tags (batch edit, FR-14). Edit tags appears only when the selection is songs.
- Selection on albums, artists and genres applies to all of their songs.
- **Selection order is remembered (decided).** The app keeps the order in which items were selected. Songs added to a playlist go in that order and are recorded that way in their `added_at` values (section 4.3). Play, play next and add to queue use the same order (default, section 8.3).
- Selected items show a small number badge with their position in the selection, in addition to the highlight (default, section 8.3). Deselecting an item and selecting it again puts it at the end. When albums, artists or genres are selected, their songs are taken one item at a time in selection order, each in its own natural order (default, section 8.3).

### 3.5 Back behavior
- Detail pages push onto the current tab. The system back gesture goes back one page.
- Back from a top-level tab other than Library goes to Library, and back from Library leaves the app (default).
- Now Playing collapses with the back gesture or by dragging down.

## 4. Screens

### 4.1 Library lists and sorting
Each Library tab shows a list or grid (section 2.5, section 2.6) with the shared top bar (section 3.3).

**Sorting.** The sort icon opens a bottom sheet with the sort options for the current tab and an ascending/descending toggle. The chosen sort is remembered per tab.

The owner asked for sorting in the Library tabs, including **number of songs**, and for **date created** and **date modified** as two separate sorts, in the Library tabs and in playlists. The Playlists tab and playlist pages are covered here and in section 4.3.

| Tab | Sort options |
|---|---|
| Songs | Title, artist, album, year, duration, **date created**, **date modified** |
| Albums | Title, album artist, **number of songs**, **date created**, **date modified** |
| Artists | Name, **number of songs**, **date created**, **date modified** |
| Genres | Name, **number of songs**, **date created**, **date modified** |
| Folders | Name, number of songs, date created, date modified |
| Playlists | Name, number of songs, date created, date modified |

Rules:
- **Leading "The" is ignored** in name and title sorts (decided). "The Weeknd" sorts under W. Only the English word "The" followed by a space is ignored, and only when something remains after it, so a name that is just "The" still sorts normally. The displayed name is unchanged. This applies to songs, albums, artists and genres, which have a `sort_key` (design doc C4). Playlists and folders sort by their plain lowercase name.
- **Song dates.** Date created is the song's stored creation date (see section 10, item 1). Date modified is the file's last modified time. A tag edit rewrites the file, so it updates the modified date but must not change the created date.
- **Album, artist, genre and folder dates** use the most recent value among their songs (decided), so sorting newest first brings recently added or changed items to the top. Folders include the songs in their subfolders.
- **Playlist dates.** Created is when the playlist was created. Modified is the last time its name or contents changed.
- **Number of songs** counts songs linked to the item, excluding songs flagged missing (design doc section 5.1.5).

### 4.2 Detail pages
Album, artist, genre, folder and playlist pages share one structure. **Song lists inside detail pages are always compact list tiles**, regardless of the global grid setting (decided), so track order and numbers stay readable.

Common elements: a header with art (section 2.4), the name and counts, **Play** and **Shuffle** buttons, then the songs.

| Page | Specifics |
|---|---|
| Album | Songs in disc and track order, showing track numbers (the field is often empty in the owner's files, so fall back to title order) |
| Artist | An Albums row above the songs. Includes the stats block below |
| Genre | The songs. Includes the stats block below |
| Folder | Subfolders first, then songs |
| Playlist | See section 4.3 |

**Artist and genre stats block (decided).** Each artist and genre page shows, near the top, two all-time figures, each with its rank:
- **Total play time**, for example `41 h 12 min · #3`.
- **Plays**, for example `612 plays · #5`.

Rules:
- A song with several artists credits each of them the full listen time and a full play (design doc FR-19).
- Rank is the position among all artists (or among all genres) by that figure, so the two ranks can differ.
- Ties are ranked by name. An entity with no listens shows "Not ranked yet". The "Unknown" placeholder for untagged songs is not ranked (design doc section 5.1.3, rule 7).
- This needs a small addition to the stats interface (section 9).

### 4.3 Playlists
- The Playlists tab lists the playlists in the global list or grid style, with a button to create one.
- A playlist page has a header with Play and Shuffle, then its songs as compact tiles. Songs can be reordered by dragging and removed by swiping (default). Rename and delete are in the page's overflow menu.
- **Sorting inside a playlist (decided).** The sort sheet offers **Playlist order** (the manual order, the default), **Order added** (the order the songs were added to the playlist), title, artist, album, year, duration, **date created** and **date modified** (the songs' own dates, section 4.1). Ascending or descending applies to each.
- A sort other than Playlist order is a view only. It does not change the stored order, and the drag handles are hidden while it is active. Songs added later appear at the end of Playlist order.
- Songs added in one action, such as from selection mode, are stored in the order they were selected (section 3.4). Each song gets its own `added_at`, strictly increasing within the playlist, so Order added is exact even for songs added together.
- The Playlists tab has its own sort for the playlists themselves (section 4.1).
- These actions map to `LibraryRepository` playlist calls (design doc section 5.2.2).

### 4.4 Now Playing
Opens full-screen from the mini player. Top to bottom (draft agreed in session):

1. **Top bar:** collapse chevron, "Playing from ..." (album, playlist or folder), overflow menu (edit tags, add to playlist, go to album).
2. **Cover art** in the fixed 16:9 frame (section 2.4).
3. **Title** (up to two lines), with **artist chips** beneath it. Each artist is a separate chip and opens that artist's page (decided). Chips wrap or scroll sideways when there are many.
4. **Seek bar** with elapsed and remaining time.
5. **Transport row:** shuffle, previous, a large play/pause, next, repeat. Play/pause uses the accent color roles.
6. **Utility row:** queue, EQ (opens the Sound page), sleep timer, playback speed.

The sleep timer and speed open as small bottom sheets (default). The sleep timer offers minutes, end of track and off (design doc section 5.2.2 `SleepTimer`).

### 4.5 Queue
Opened from Now Playing.
- A list with the current item highlighted, drag handles to reorder and swipe to remove.
- Songs added with "play next" appear first under "Up next" (default).
- Top bar actions: clear queue, save as playlist.
- The queue persists across process death (design doc FR-8).

### 4.6 Sound page (EQ)
**Reached from Now Playing only** (decided). It requires a loaded song, which is normally always the case because the queue is restored. It is not under Settings.

Top to bottom:
1. **Header row:** EQ on/off switch, a preset dropdown, and save, delete and reset actions.
2. **Preamp:** a horizontal slider, -12 to +12 dB (design doc A10).
3. **Ten vertical band sliders** at 31 Hz, 62 Hz, 125 Hz, 250 Hz, 500 Hz, 1 kHz, 2 kHz, 4 kHz, 8 kHz and 16 kHz, each with its frequency label and dB value, -12 to +12 dB. Plain sliders only, with no response curve drawn (decided; a display-only curve can be added later without changing data).
4. **Below the bands:** ReplayGain mode (Off, Track, Album) and crossfade length. The crossfade row appears only if crossfade survives spike S4 (design doc FR-10).

Because the Sound page is the only home for sound settings, ReplayGain and crossfade live here too and Settings has no sound section.

### 4.7 Stats
The Stats tab (design doc FR-17 to FR-22). Top to bottom:

1. **Range chips:** Day, Week, Month, Year, All time. Weeks start on Sunday and ranges use local time (design doc FR-21). Below the chips, a period label (for example "Dec 6 to 12") with previous and next arrows to step back through earlier periods. It opens on the current period (design doc A5). The next arrow is disabled on the current period (default).
2. **Metric toggle:** Plays or Listen time. It only changes the sort order, because every row carries both numbers (design doc section 5.2.2).
3. **Totals strip:** total listen time and total plays for the range.
4. **Entity switch:** Songs, Artists, Genres.
5. **Ranking.** The **top 3 are larger hero cards**, followed by the plain ranked list (decided). Hero cards show the art, the name and the main metric. List rows show the rank number, thumbnail, name, the main metric on the right and the other metric in smaller text beneath it.
6. **Drill-down.** Tapping an artist or genre opens its page (section 4.2). Its top songs follow the range and metric chosen in Stats (FR-20). Opened from anywhere else, that section defaults to all time by listen time (default).

An empty period shows "Nothing played in this period" and keeps the arrows usable (section 5).

### 4.8 Tag editor
Opened from a song's menu, and from selection mode for batch edits (design doc FR-13, FR-14). Full screen.

1. **Cover art** at the top, with Change and Remove actions. Change opens the system image picker.
2. **Fields:** title, artist, album, album artist, genre, year, track, disc. Year sits beside track and disc on one row (default).
3. **Artist and Genre fields help while typing (decided):** live chips under the field show how the text will split, and autocomplete suggests existing artists and genres. This is a display aid and does not validate anything. The app still writes exactly the typed string (design doc FR-16, section 5.3.1).
4. **Save and cancel** in the top bar. Save is disabled until something changes. While saving, show a progress state saying the file is being written safely.
5. **Batch mode:** the same screen, showing only shared fields. A field whose values differ across the selection shows "Multiple values" as its placeholder and is left untouched unless typed in. After saving, a per-file result list is shown, because batches continue past per-file failures (design doc section 5.2.3).
6. **Errors** use the exact messages in the table in section 5 of this document, for example "File changed since loaded. Reload?" for `stale_file`.

`SONG_ID` and ReplayGain fields are never shown as editable (design doc section 5.2.3).

### 4.9 Search
- The search icon in the Library top bar opens a full-screen search.
- Results are grouped: songs, albums, artists, genres, matching the `SearchResults` result of `search()` in design doc section 5.2.2.
- Matching is accent-insensitive through `search_text` (design doc C4).

### 4.10 Settings
One scrolling page of grouped rows. Sub-pages only for scan folders and audio focus options (default).

| Group | Contents |
|---|---|
| Library | Scan folders and excludes, rescan after being away (default 30 minutes), Files with issues, remove missing songs |
| Playback | Audio focus behavior (calls and alarms, navigation and notifications, other media apps), resume after interruption, pause when headphones are unplugged |
| Appearance | Theme (follow system, light, dark), list or grid, column count (2 to 4), **font (Barlow Condensed or system)** |
| Data | Export now, import, scheduled export (folder, last export time) |
| Diagnostics | View and share the log |

Defaults for these settings are in design doc section 5.8. The font is a new setting (section 9). There is no sound group, because the Sound page lives under Now Playing (section 4.6).

### 4.11 Files with issues
Settings, Library group (design doc FR-23). Three sections, matching the design doc: no `SONG_ID`, duplicate `SONG_ID`, unreadable. Each row shows the file name, its path and a one-line reason. Tapping a row opens the song's tag editor, except for unreadable files, which have nothing to open (default). An empty list shows "No issues found".

### 4.12 Diagnostics
Settings, Diagnostics group (design doc FR-25). A list of the last ~500 events, newest first, with filter chips (scan, tag write, stats, export, errors) and a Share button in the top bar (default for the layout; the log content is defined in design doc section 5.8).

### 4.13 First-run wizard
A step-by-step wizard, one task per screen, with a Back button (decided). It covers the three first-run tasks in design doc section 5.8.

| Step | Screen | Notes |
|---|---|---|
| 1 | Choose scan folders | Suggest the Music folder. Excludes can be added later in Settings |
| 2 | Grant all-files access | Opens the system settings page. On returning without access granted, stay on this step, explain that the library cannot be read without it, and offer a retry button (default) |
| 3 | Battery optimization exemption | The prompt from design doc C8. Skippable (default) |
| End | First scan | The Library opens and shows scan progress (section 5) |

Draft copy (default, to refine): step 1 "Where is your music?"; step 2 "To read and edit your files, the app needs all-files access"; step 3 "Allow background playback so music keeps playing with the screen off".

## 5. States and Errors
These are defaults mapped from the error table in design doc section 5.6.

| Situation | What the screen shows |
|---|---|
| All-files access not granted | Empty Library with an explanation and a button to the system setting |
| Scan running | The Library shows from the cache immediately, with a thin progress line at the top. The screen is never blocked |
| Scan folder unreadable | A dismissible banner: "Couldn't read folder X, library unchanged" |
| File missing or undecodable at play time | A brief message. Playback continues with the next item |
| Tag write `stale_file` | "File changed since loaded. Reload?" |
| Tag write `verify_failed` | "Couldn't save safely, file unchanged" |
| Tag write `not_enough_space` | "Not enough free space to save safely" |
| Tag write `permission_denied` | A prompt to check the permission. The batch stops |
| Database won't open or migrate | A screen offering to restore the last pre-migration copy |
| Import: bad format or version | An error message. Nothing imported |
| Import: unmatched songs | Counts of imported and skipped |
| Audio focus denied | "Another app is using audio" |
| Empty stats period | "Nothing played in this period" |
| Files with issues is empty | "No issues found" |
| Search with no results | "No results" (default) |

## 6. Accessibility
Defaults, confirmed by the owner (section 8.2).

- **Touch targets:** at least 48 dp for every tappable element.
- **Contrast:** use the Material 3 role pairs in section 2.1. Never use raw #d36b73 for body text.
- **Font scaling:** layouts survive large system font sizes. Titles wrap in list tiles. In grids, titles truncate to one line. Minimum text sizes are in section 2.2.
- **Screen reader labels:** every icon button has a content description. EQ sliders announce their value, for example "62 hertz, plus 3 decibels". Artist chips announce as buttons that open the artist.
- **Not by color alone:** state is never shown only by color. A selected item has a highlight, a number badge, and a selected state announced to the screen reader, including its selection number. The current queue item has a marker as well as a highlight.
- **Motion:** animations follow the system reduce-motion setting.
- **Gestures have alternatives:** every swipe (skip on the mini player, remove from the queue) has a button or menu equivalent.

## 7. System Surfaces

### 7.1 Notification and lock screen
- On Android 13 and later the media notification and lock screen player are drawn by the system from the Media3 session. The app controls the metadata and which buttons appear, not the layout.
- Buttons: **previous, play/pause and next only** (decided).
- Artwork: the system crops it, so supply a square center-cropped image (default). Whether Media3's session metadata accepts this directly is to verify (section 10, item 5).
- The foreground-service notification text for media playback is the standard one. Custom copy is not needed (default).

## 8. Decisions and Assumptions

### 8.1 Agreed in the design session
| # | Decision |
|---|---|
| V1 | Fixed custom palette from accent #d36b73, not dynamic color. The generated Material 3 roles in section 2.1 are accepted |
| V2 | Bottom bar with four tabs: Library, Playlists, Stats, Settings. Search is a top-bar icon. The mini player sits above the bar |
| V3 | Song lists as compact list tiles or a card grid of 2 to 4 columns. One global setting applies to every Library tab and the Playlists tab |
| V4 | Grid cards use a square cell with center-cropped art |
| V5 | Song lists inside detail pages are always compact tiles |
| V6 | Now Playing uses a fixed 16:9 art frame, with square covers over a blurred copy of themselves |
| V7 | Multiple artists show as chips under the title on Now Playing, and as plain joined text in lists |
| V8 | The Sound page (EQ, ReplayGain, crossfade) is reached from Now Playing only, with ten plain vertical sliders |
| V9 | Mini player: tap expands, swipe sideways skips, thin display-only progress |
| V10 | Stats ranking: top 3 as hero cards, then the plain list |
| V11 | Tag editor: live split chips and autocomplete on Artist and Genre |
| V12 | First run is a step-by-step wizard |
| V13 | Notification and lock screen show previous, play/pause and next only |
| V14 | Artist and genre pages show all-time total play time and plays, each with its rank |
| V15 | Library tabs and playlists have sorting, including number of songs. Date created and date modified are separate sorts. Playlist pages also sort by the order songs were added |
| V16 | App font: Barlow Condensed (the default), or follow the system font |
| V17 | This visual design is a separate document, not merged into the design document |
| V18 | A leading "The" is ignored in name and title sorts |
| V19 | All defaults proposed in the session are accepted (sections 8.2 and 8.3) |
| V20 | Album, artist, genre and folder dates use the most recent song's date |
| V21 | Playlists store `added_at` per item for the Order added sort. The export file records it |
| V22 | Selection mode remembers the order in which items were selected |
| V23 | Whether the platform gives a real creation time is tested on the phone, using `BasicFileAttributes.creationTime()`, before the date created sort is built |

### 8.2 Defaults proposed in the session, confirmed by the owner
- Weights, minimum text sizes and system-font fallback for Barlow Condensed (section 2.2).
- Rank ties broken by name, with "Not ranked yet" for no listens (section 4.2).
- The sort option lists per tab apart from the items in section 4.1 that the owner named, sort remembered per tab, and the number-of-songs, date created and date modified sorts on Folders and Playlists.
- Library tab order and Songs as the default tab (section 3.3).
- Back-button behavior (section 3.5).
- Selection on albums, artists and genres selects their songs (section 3.4).
- Collage art for artists and genres without art (section 2.4), and the detail-page header art rule.
- Wide card text layout, with no ratings (section 2.6).
- Stats drill-down scoped to the Stats range and metric (section 4.7), and the disabled next arrow on the current period.
- Playlist reorder and remove gestures (section 4.3).
- Settings page layout (section 4.10), Files with issues and Diagnostics layouts (sections 4.11 and 4.12).
- First-run step 3 skippable, retry behavior and draft copy (section 4.13).
- Empty and error states (section 5) and the accessibility rules (section 6).
- Square art for the notification (section 7.1).

### 8.3 Defaults added after that confirmation, also confirmed
These followed from the later decisions and were confirmed by the owner on 2026-12-08.
- The selection order is used by play, play next and add to queue, not only by add to playlist (section 3.4).
- Selected items show a number badge. Deselecting and reselecting moves an item to the end. Albums, artists and genres contribute their songs one item at a time (section 3.4).
- `added_at` values are strictly increasing within a playlist, so songs added together keep their selection order (section 4.3).
- The export file carries `added_at` for each playlist item, in version 1 of the format, since no exports exist yet (section 9).
- The `creationTime()` test is added to spike S1 (section 9).

## 9. Impact on the Design Document
Additions to `android-music-player-design.md`. Nothing here changes the architecture or the priorities. The schema changes are small and listed explicitly.

| Area | Change | Design doc section |
|---|---|---|
| Requirements | Proposed new requirements: sorting of Library tabs and playlists (number of songs, separate date created and date modified, playlist order added, leading "The" ignored), selection that remembers the order items were selected, and all-time play time, plays and ranks on artist and genre pages | 2.1 |
| Stats interface | Add an all-time per-entity query for one artist or genre: total listen time, plays, and the rank by each. Computed at query time from existing `listen` rows and the `song_artist` or `song_genre` links, with no new tables. A rank is the count of entities with a greater total, plus one. Include it in the M11 measurements | 5.2.2, 5.1.4, 7.1 |
| Sort keys | `sort_key` strips a leading "The " when something remains after it. Display names are unchanged | 4.1 (C4), 5.1.3 |
| Sort enums | `SongSort`, `AlbumSort` and `EntitySort` gain number of songs, date created and date modified where listed in section 4.1 of this document. Playlist sorts, including a song sort for playlist pages with "order added", are new | 5.2.2 |
| Schema: song dates | `song.date_added` is redefined as the song's date created. It is set at first sight, from the file's creation time if the platform provides a real one and otherwise from the first-seen time, and it is never overwritten by later scans or tag edits. `song.file_modified` already holds the date modified. Album, artist, genre and folder dates are computed at query time as the maximum over their songs, with no new columns | 5.1.2, 5.1.4 |
| Schema: playlists | Add `playlist_item.added_at` (epoch milliseconds) for the "order added" sort. Values are strictly increasing within a playlist, so songs added together from selection mode keep their selection order | 5.1.2 |
| Export format | Each playlist item carries `added_at`, with items listed in playlist order. No exports exist yet, so version 1 can include it from the start. Import restores `added_at` | 5.3.2 |
| Spike S1 | Add a short test of `BasicFileAttributes.creationTime()` on shared storage, before and after a rename-over write | 7.1 |
| DataStore settings | Add: list or grid, column count, font choice, and per-tab sort | 5.1.2, 5.8 |
| Assets | Bundle the Barlow Condensed font files with the app | 2.3 |
| Thumbnails | Square center-cropped thumbnails for grid and tiles, and collage thumbnails for entities, within the existing 50 MB cache cap (A8) | 4.1, 2.5 |
| Notification | Supply square-cropped artwork in the Media3 session metadata | 5.4 (Flow A) |
| Build order | Library screens, sorting and the grid come in M2. Mini player, Now Playing, queue and the first-run wizard come in M3. The artist and genre stats block comes in M5. The Sound page comes in M6. The tag editor UI comes in M8. Playlist screens, including their sorts, come in M9 | 7.1 |

## 10. Open Items and Verification
1. **Date created source (decided to test first).** `BasicFileAttributes.creationTime()` in `java.nio.file.attribute` is documented for Android. What is untested is whether it returns a real creation time for files on this phone's shared storage, rather than, for example, the modified time. Test it on the phone before building the date created sort, by checking a freshly copied file and a file that was rewritten by a rename-over write. If it does not give a real value, date created falls back to the first-seen time, which for the existing 750 songs would be the first-scan date for all of them, so the sort would not separate them until new songs arrive. An alternative fallback is the file's modified time at first sight, which would spread them out. Tag edits replace the file (design doc D4), so a creation time read from the file system can restart after an edit. The stored value is therefore kept, not re-read.
2. **Minimum text sizes in a condensed font.** Check legibility on the real device and at large system font sizes.
3. **Glyph coverage.** Verify that tags in scripts Barlow does not cover fall back to a system font cleanly.
4. **Font license and bundling.** Verify the license terms of the Barlow Condensed files before bundling them.
5. **Media3 notification artwork.** Verify how to supply the square-cropped image.
6. **Collage thumbnails.** Check their cost against the thumbnail cache cap and scan time.
