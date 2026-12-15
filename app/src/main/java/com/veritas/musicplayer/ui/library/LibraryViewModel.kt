package com.veritas.musicplayer.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.veritas.musicplayer.library.AlbumRow
import com.veritas.musicplayer.library.EntityRow
import com.veritas.musicplayer.library.FolderContents
import com.veritas.musicplayer.library.LibraryRepository
import com.veritas.musicplayer.library.ScanState
import com.veritas.musicplayer.library.ScanTrigger
import com.veritas.musicplayer.library.SongRow
import com.veritas.musicplayer.settings.AppSettings
import com.veritas.musicplayer.settings.SettingsStore
import com.veritas.musicplayer.settings.SortPreference
import com.veritas.musicplayer.settings.SortTab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val libraryRepository: LibraryRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = settingsStore.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val scanState: StateFlow<ScanState> = libraryRepository.scanState

    private val _currentFolderPath = MutableStateFlow("")
    val currentFolderPath: StateFlow<String> = _currentFolderPath.asStateFlow()

    private val _selectedItems = MutableStateFlow<List<SelectionItem>>(emptyList())
    val selectedItems: StateFlow<List<SelectionItem>> = _selectedItems.asStateFlow()

    val songs: StateFlow<List<SongRow>?> = settings
        .filterNotNull()
        .map { it.tabSorts[SortTab.SONGS] ?: SortPreference.defaultFor(SortTab.SONGS) }
        .distinctUntilChanged()
        .flatMapLatest { sort -> libraryRepository.songs(sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val albums: StateFlow<List<AlbumRow>?> = settings
        .filterNotNull()
        .map { it.tabSorts[SortTab.ALBUMS] ?: SortPreference.defaultFor(SortTab.ALBUMS) }
        .distinctUntilChanged()
        .flatMapLatest { sort -> libraryRepository.albums(sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val artists: StateFlow<List<EntityRow>?> = settings
        .filterNotNull()
        .map { it.tabSorts[SortTab.ARTISTS] ?: SortPreference.defaultFor(SortTab.ARTISTS) }
        .distinctUntilChanged()
        .flatMapLatest { sort -> libraryRepository.artists(sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val genres: StateFlow<List<EntityRow>?> = settings
        .filterNotNull()
        .map { it.tabSorts[SortTab.GENRES] ?: SortPreference.defaultFor(SortTab.GENRES) }
        .distinctUntilChanged()
        .flatMapLatest { sort -> libraryRepository.genres(sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val folderContents: StateFlow<FolderContents?> = combine(
        _currentFolderPath,
        settings.filterNotNull()
            .map { it.tabSorts[SortTab.FOLDERS] ?: SortPreference.defaultFor(SortTab.FOLDERS) }
            .distinctUntilChanged(),
    ) { path, sort -> path to sort }
        .flatMapLatest { (path, sort) -> libraryRepository.folder(path, sort) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setFolderPath(path: String) {
        _currentFolderPath.value = path
    }

    fun navigateUpFolder() {
        _currentFolderPath.value = folderContents.value?.parentPath ?: ""
    }

    fun toggleSelection(item: SelectionItem) {
        val current = _selectedItems.value
        _selectedItems.value = if (item in current) current - item else current + item
    }

    fun selectAll(items: List<SelectionItem>) {
        if (items.isEmpty()) return
        val current = _selectedItems.value
        val allSelected = items.all { it in current }
        _selectedItems.value = if (allSelected) {
            current - items.toSet()
        } else {
            current + items.filter { it !in current }
        }
    }

    fun clearSelection() {
        _selectedItems.value = emptyList()
    }

    fun triggerScan(trigger: ScanTrigger) {
        viewModelScope.launch {
            libraryRepository.scan(trigger)
        }
    }

    class Factory(
        private val libraryRepository: LibraryRepository,
        private val settingsStore: SettingsStore,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(libraryRepository, settingsStore) as T
        }
    }
}
