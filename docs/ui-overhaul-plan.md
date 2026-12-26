# Music Player: UI/UX overhaul plan

## How to use this
Work through the phases in order. Each phase should build, run and be committed on its own. Tick tasks as you go, and don't start a phase until the previous "Done when" list passes on your phone.

**Based on:** the source you shared and two screenshots. Your installed build is newer (it shows a queue counter), so check each task against the current files.

**Keep:** the rose palette, Barlow Condensed, the floating mini player, and the database schema.

## Decisions (change any you disagree with)

| Topic | Default |
|---|---|
| Navigation | Navigation Compose with type-safe routes |
| Tapping the current bottom tab | Returns to that tab's first screen |
| Switching bottom tabs | Each tab remembers where you were |
| Playlist sort | Saved per playlist, survives restarts |
| Playlist search | Filters the view. Tapping a result plays the whole playlist from that song |
| Undo | Restores everything removed since the snackbar appeared |
| Top songs | Collapsed, but expanded when opened from Stats |

---

## Phase 1: Quick fixes

- [x] **Queue jump** (`QueueScreen`): delete the `LaunchedEffect`; use `rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))`.
- [x] **Double top gap** (`MusicPlayerApp`): after `.padding(top = topPad)`, add `.consumeWindowInsets(PaddingValues(top = topPad))`.
- [x] **Add to playlist** (`NowPlayingScreen`): replace the M9 message with an `onAddToPlaylist` callback that sets `addToPlaylistSongIds`.
- [x] **Search flicker** (`SearchScreen`): use `null` as the "loading" value, so "No results" only shows after a real result.
- [x] **Shuffle-off drops songs** (`PlaybackController.toggleShuffle`): songs added to the queue while shuffle is on aren't in `unshuffledSongIds`, so turning shuffle off removes them. Append those songs after the restored order.

**Done when:** removing a queue song doesn't move the list; no extra gap above titles; a song queued during shuffle survives turning shuffle off.

---

## Phase 2: Foundations

### 2.1 Navigation
- [x] Add `navigation-compose` and replace `backStack` and `currentTop` with a `NavHost`.
- [x] Make routes `@Serializable`. `StatsScope` holds dates in a sealed type, so pass it as simple values (range kind, epoch day, metric).
- [x] Use `popUpTo`, `saveState`, `restoreState` and `launchSingleTop` for the bottom tabs.

### 2.2 Scroll restoration
Navigation alone won't fix every screen. The artist and genre screens start with empty lists, which can clamp the restored position to the top.

- [x] Move detail screen data into ViewModels (`stateIn`).
- [x] Use `null` for "loading", and show the list only once its sections have loaded.

### 2.3 Shared pieces
- [x] `SongActions`: one class for play next, queue, add to playlist, edit tags, info, go to album and go to artist.
- [x] **Queue entry ID:** in `buildMediaItem`, put a random UUID in the extras and expose it on `QueueItemUi`. Use it as the list key, and to restore the order when shuffle goes off (song IDs break with duplicates).
- [x] Expose `currentSongId` as its own `distinctUntilChanged` flow. The app root currently collects the whole playback state, including the position that changes every 250 ms.
- [x] Replace the `156.dp` / `88.dp` padding with the measured height of the floating bar.

### 2.4 Playlist sort
- [x] Add `playlist_sort_<id>` to `SettingsStore` and read it in `PlaylistDetailScreen`.

**Done when:** scroll position survives going to another screen and back, and rotating; playlist sort survives an app restart.

---

## Phase 3: Undo and safe swiping

- [ ] App-level `showUndo(message, onUndo)` using `showSnackbar(actionLabel = "Undo")`. Run the restore in an app-level scope, not the screen's.
- [ ] Playlist remove and remove duplicates: snapshot the item rows first; undo rewrites them in one transaction.
- [ ] Delete playlist: snapshot the playlist and its items; restore with the same IDs.
- [ ] Queue remove: keep the `MediaItem` and index; reinsert on undo.
- [ ] Clear queue: keep the items, index and position.
- [ ] Allow swipe in one direction only, in both the queue and playlists.
- [ ] Show the song title in the message; combine quick removals ("Removed 3 songs").

**Done when:** every removal above can be undone with the original order intact.

**Watch for:** undoing removal of the playing song restores the entry, but may not resume it.

---

## Phase 4: Finding things

- [ ] **Playing indicator:** icon plus accent-colored title on `SongListTile` and `MediaGridCard`.
- [ ] **Locate button:** on song lists (Library, Folders, artist, genre, album, playlist, queue). Show it only when the current song is in the list and off screen.
- [ ] **Fast scroller:** one composable for lists and grids, with a large enough touch target. Letter bubble for name sorts; no bubble for other sorts at first.
- [ ] **Search filters:** chips for All, Songs, Albums, Artists, Genres. All shows five per section with "Show all". Keep the chosen filter when you come back.
- [ ] **Playlist search:** filter by title and artist, reusing the accent-insensitive matching in `EntityResolver`. Disable reordering while filtering.

**Done when:** you can reach any song in a long list in a few seconds.

---

## Phase 5: Layout

- [ ] **Selection:** top bar has close, count and select all. A bottom bar replaces the floating bar, with Play next, Queue, Playlist and More (Play, Edit tags; Info when one song is selected). Apply to Library and detail screens.
- [ ] **Artist and genre:** collapsible "Top songs" with a chevron, then an "All songs (N)" header on both.
- [ ] **Queue rows:** drag handle replaces the arrows; keep Move up/down in a menu for accessibility. Consider the `sh.calvin.reorderable` library.
- [ ] **Library tabs:** make all five visible, including Folders.

**Done when:** selection actions fit without truncating the count, and nobody could mistake Top songs for the full list.

---

## Phase 6: Visual polish

Review on the phone first, then decide. Candidates:
- [ ] More compact mini player and navigation bar (they cover much of the grid).
- [ ] Grid titles: two lines or a smaller grid gap.
- [ ] Consistent spacing and type roles across screens.
- [ ] Artwork with black bars baked in: decide whether to crop or leave it.
- [ ] TalkBack labels on the EQ sliders (currently commented out).

---

## Testing
**Unit tests:** unshuffle with added and duplicate songs, undo snapshot and restore, search and playlist filtering.

**Manual check after each phase:**
1. Use a queue of 300+ songs.
2. Navigate away and back from every list.
3. Rotate, and switch dark and light themes.
4. Increase the system font size.
5. Play in the background and return to the app.
