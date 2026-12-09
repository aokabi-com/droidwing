package com.aokabi.android.droidwing.ui.search

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.eb.SearchMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<ArticleItem> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(application: Application, private val savedState: SavedStateHandle) :
    AndroidViewModel(application) {

    private val container = application.appContainer

    var query by mutableStateOf(savedState.get<String>(KEY_QUERY).orEmpty())
        private set

    private var lastResults: List<ArticleItem> = emptyList()

    private data class Request(val query: String, val mode: SearchMode, val maxHits: Int, val dictionaries: Any)

    val state: StateFlow<SearchUiState> = combine(
        snapshotFlow { query }.debounce { if (it.isBlank()) 0 else DEBOUNCE_MS },
        container.settings.settings.map { it.searchMode to it.maxHits }.distinctUntilChanged(),
        container.library.dictionaries.map { list ->
            list.map { Triple(it.id, it.entity.enabled, it.available) to it.entity.sortOrder }
        }.distinctUntilChanged(),
    ) { q, (mode, maxHits), dicts -> Request(q, mode, maxHits, dicts) }
        .distinctUntilChanged()
        .transformLatest { request ->
            if (request.query.isBlank()) {
                emit(SearchUiState(request.query))
                return@transformLatest
            }
            emit(SearchUiState(request.query, searching = true, results = lastResults))
            val results = container.library.search(request.query, request.mode, request.maxHits)
            lastResults = results
            emit(SearchUiState(request.query, searching = false, results = results))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query))

    val searchMode: StateFlow<SearchMode> = container.settings.settings.map { it.searchMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchMode.StartsWith)

    val hasDictionaries: StateFlow<Boolean> = container.library.dictionaries
        .map { list -> list.any { it.entity.enabled && it.available } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val scanning: StateFlow<Boolean> = container.library.scanning

    fun updateQuery(value: String) {
        query = value
        savedState[KEY_QUERY] = value
    }

    fun setSearchMode(mode: SearchMode) {
        viewModelScope.launch { container.settings.update { it.copy(searchMode = mode) } }
    }

    companion object {
        private const val KEY_QUERY = "query"
        private const val DEBOUNCE_MS = 200L
    }
}
