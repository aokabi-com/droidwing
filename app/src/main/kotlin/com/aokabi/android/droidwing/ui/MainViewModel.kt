package com.aokabi.android.droidwing.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

/** The list an opened article belongs to, so the pager can move through it. */
data class ArticleSelection(val items: List<ArticleItem>, val index: Int) {
    val current: ArticleItem? get() = items.getOrNull(index)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = application.appContainer

    val settings: StateFlow<Settings?> =
        container.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    var selection by mutableStateOf<ArticleSelection?>(null)
        private set

    private val _incomingQuery = MutableStateFlow<String?>(null)

    /** A query received from another app (search, share, text selection). */
    val incomingQuery: StateFlow<String?> = _incomingQuery.asStateFlow()

    fun select(items: List<ArticleItem>, index: Int) {
        selection = ArticleSelection(items, index)
    }

    fun moveTo(index: Int) {
        selection = selection?.let { if (index in it.items.indices) it.copy(index = index) else it }
    }

    fun clearSelection() {
        selection = null
    }

    fun receiveQuery(query: String) {
        _incomingQuery.value = query.trim().take(256)
    }

    fun consumeIncomingQuery() {
        _incomingQuery.value = null
    }
}
