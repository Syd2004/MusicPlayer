package com.veritas.musicplayer.ui.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.veritas.musicplayer.AppContainer
import com.veritas.musicplayer.data.AlbumEntity
import com.veritas.musicplayer.data.SongEntity
import com.veritas.musicplayer.library.EntityResolver
import com.veritas.musicplayer.library.ScanTrigger
import com.veritas.musicplayer.library.TagEditOutcome
import com.veritas.musicplayer.tags.CoverChange
import com.veritas.musicplayer.tags.TagField
import com.veritas.musicplayer.tags.TagWriteResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Phase { Loading, NotFound, Editing, Saving, Results, Done }

data class ResultRow(val title: String, val message: String, val ok: Boolean)

data class TagEditorUiState(
    val phase: Phase = Phase.Loading,
    val songCount: Int = 0,
    val firstSongPath: String = "",
    val form: EditorForm? = null,
    val cover: CoverChange = CoverChange.Keep,
    val focused: TagField? = null,
    val suggestions: List<String> = emptyList(),
    val message: String? = null,
    val canReload: Boolean = false,
    val results: List<ResultRow> = emptyList(),
    val artistKeys: Set<String> = emptySet(),
    val genreKeys: Set<String> = emptySet(),
) {
    val isBatch: Boolean get() = songCount > 1
    val hasChanges: Boolean get() = form?.hasChanges(cover) == true
    val canSave: Boolean get() = phase == Phase.Editing && hasChanges && form?.errors().isNullOrEmpty()
}

/** Wording from the visual design doc, section 5 (which maps design doc 5.6). */
internal fun TagWriteResult?.userMessage(): String = when (this) {
    null -> "Not attempted"
    is TagWriteResult.Success -> "Saved"
    is TagWriteResult.StaleFile -> "File changed since loaded. Reload?"
    is TagWriteResult.VerifyFailed -> "Couldn't save safely, file unchanged"
    is TagWriteResult.NotEnoughSpace -> "Not enough free space to save safely"
    is TagWriteResult.PermissionDenied -> "Permission denied. Check the all-files access permission"
    is TagWriteResult.FileMissing -> "File not found"
    is TagWriteResult.UnsupportedFormat -> "This file format can't be edited"
    is TagWriteResult.InvalidCover -> "That image can't be used as a cover"
    is TagWriteResult.IoError -> "Couldn't write the file, it is unchanged"
}

class TagEditorViewModel(
    private val songIds: List<Long>,
    private val loadSongs: suspend (List<Long>) -> List<SongEntity>,
    private val loadAlbums: suspend () -> Map<Long, AlbumEntity>,
    private val loadArtistNames: suspend () -> List<String>,
    private val loadGenreNames: suspend () -> List<String>,
    private val editTags: suspend (List<Long>, Map<TagField, String?>, CoverChange) -> List<TagEditOutcome>,
    private val rescan: suspend () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(TagEditorUiState())
    val state: StateFlow<TagEditorUiState> = _state.asStateFlow()

    private var artistNames: List<String> = emptyList()
    private var genreNames: List<String> = emptyList()
    private var titles: Map<Long, String> = emptyMap()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            _state.value = TagEditorUiState()
            val songs = loadSongs(songIds).sortedBy { songIds.indexOf(it.id) }
            if (songs.isEmpty()) {
                _state.update { it.copy(phase = Phase.NotFound) }
                return@launch
            }
            artistNames = loadArtistNames()
            genreNames = loadGenreNames()
            titles = songs.associate { it.id to it.title }
            _state.value = TagEditorUiState(
                phase = Phase.Editing,
                songCount = songs.size,
                firstSongPath = songs.first().path,
                form = EditorForm.from(songs, loadAlbums()),
                artistKeys = keysOf(artistNames),
                genreKeys = keysOf(genreNames),
            )
        }
    }

    private fun keysOf(names: List<String>): Set<String> =
        names.mapNotNullTo(HashSet()) { EntityResolver.resolveList(it).firstOrNull()?.key }

    private fun suggest(field: TagField?, text: String): List<String> = when (field) {
        TagField.Artist -> EntityTextTools.suggestions(text, artistNames)
        TagField.Genre -> EntityTextTools.suggestions(text, genreNames)
        else -> emptyList()
    }

    fun onText(field: TagField, text: String) = _state.update { s ->
        val form = s.form ?: return@update s
        val next = form.withText(field, text)
        s.copy(
            form = next,
            message = null,
            canReload = false,
            suggestions = if (s.focused == field) suggest(field, text) else s.suggestions,
        )
    }

    fun onFocus(field: TagField, focused: Boolean) = _state.update { s ->
        when {
            focused -> s.copy(focused = field, suggestions = suggest(field, s.form?.fields?.get(field)?.text.orEmpty()))
            s.focused == field -> s.copy(focused = null, suggestions = emptyList())
            else -> s
        }
    }

    fun onSuggestion(field: TagField, name: String) = _state.update { s ->
        val form = s.form ?: return@update s
        val current = form.fields[field]?.text.orEmpty()
        val next = form.withText(field, EntityTextTools.applySuggestion(current, name))
        s.copy(form = next, suggestions = emptyList(), message = null)
    }

    fun onToggleClearAll(field: TagField) = _state.update { s ->
        s.copy(form = s.form?.toggleClearAll(field), message = null, canReload = false)
    }

    fun setCover(change: CoverChange) = _state.update { it.copy(cover = change, message = null) }

    /** [read] runs off the main thread. It returns the picked image's bytes, or null if unreadable. */
    fun onCoverPicked(read: () -> ByteArray?) {
        viewModelScope.launch {
            val prepared = withContext(io) { runCatching { read()?.let(CoverPreparer::prepare) }.getOrNull() }
            _state.update {
                if (prepared == null) it.copy(message = "Couldn't use that image")
                else it.copy(cover = CoverChange.Replace(prepared), message = null)
            }
        }
    }

    fun save() {
        val s = _state.value
        val form = s.form ?: return
        if (!s.canSave) return
        _state.update { it.copy(phase = Phase.Saving, message = null) }

        viewModelScope.launch {
            // Never cancel mid-edit: the file replace and the database update must both finish.
            val outcomes = withContext(NonCancellable) { editTags(songIds, form.changedFields(), s.cover) }

            if (!s.isBatch) {
                val result = outcomes.singleOrNull()?.result
                if (result is TagWriteResult.Success) {
                    _state.update { it.copy(phase = Phase.Done) }
                } else {
                    _state.update {
                        it.copy(
                            phase = Phase.Editing,
                            message = result.userMessage(),
                            canReload = result is TagWriteResult.StaleFile,
                        )
                    }
                }
            } else {
                val rows = outcomes.map { o ->
                    ResultRow(titles[o.songId] ?: "Song ${o.songId}", o.result.userMessage(), o.result is TagWriteResult.Success)
                }
                _state.update { it.copy(phase = Phase.Results, results = rows) }
            }
        }
    }

    /** After "File changed since loaded": rescan so the stored fingerprint matches the file, then reload the form. */
    fun reload() {
        viewModelScope.launch {
            _state.value = TagEditorUiState()
            rescan()
            load()
        }
    }

    companion object {
        /**
         * Adjust the `container.*` names to your AppContainer. `libraryRepository.scan` and `tagEditService`
         * are the ones M8b added.
         */
        fun factory(songIds: List<Long>, container: AppContainer): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val db = container.database
                TagEditorViewModel(
                    songIds = songIds,
                    loadSongs = db.songDao()::getByIds,
                    loadAlbums = { db.albumDao().observeAll().first().associateBy { it.id } },
                    loadArtistNames = { db.artistDao().observeAll().first().map { it.name } },
                    loadGenreNames = { db.genreDao().observeAll().first().map { it.name } },
                    editTags = container.tagEditService::edit,
                    rescan = { container.libraryRepository.scan(ScanTrigger.MANUAL, forceRescan = false) },
                )
            }
        }
    }
}
