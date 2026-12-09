package com.aokabi.android.droidwing.ui.search

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.ArticleRef
import com.aokabi.android.droidwing.data.Settings
import com.aokabi.android.droidwing.eb.SearchMode
import com.aokabi.android.droidwing.ui.components.ArticleList
import com.aokabi.android.droidwing.ui.components.EmptyState

@Composable
fun SearchScreen(
    settings: Settings,
    selected: ArticleRef?,
    incomingQuery: String?,
    onIncomingQueryConsumed: () -> Unit,
    onOpen: (List<ArticleItem>, Int) -> Unit,
    onOpenDictionaries: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val mode by viewModel.searchMode.collectAsState()
    val hasDictionaries by viewModel.hasDictionaries.collectAsState()
    val scanning by viewModel.scanning.collectAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(incomingQuery) {
        if (incomingQuery != null) {
            viewModel.updateQuery(incomingQuery)
            onIncomingQueryConsumed()
        }
    }

    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (settings.focusSearchOnStart && !focusedOnce) {
            focusedOnce = true
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(state.query) { listState.scrollToItem(0) }

    Scaffold(
        modifier = modifier,
        topBar = {
            SearchField(
                query = viewModel.query,
                onQueryChange = viewModel::updateQuery,
                voiceLanguage = settings.voiceSearchLanguage,
                onSearch = { keyboard?.hide() },
                modifier = Modifier.focusRequester(focusRequester),
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SearchOptions(mode, viewModel::setSearchMode)
            Box(Modifier.fillMaxWidth()) {
                if (state.searching || scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            when {
                !hasDictionaries && !scanning -> EmptyState(
                    Icons.AutoMirrored.Outlined.LibraryBooks,
                    stringResource(R.string.no_dictionaries),
                    action = { Button(onClick = onOpenDictionaries) { Text(stringResource(R.string.manage_dictionaries)) } },
                )
                state.query.isNotBlank() && !state.searching && state.results.isEmpty() ->
                    EmptyState(Icons.Default.SearchOff, stringResource(R.string.no_results))
                else -> ArticleList(
                    items = state.results,
                    selected = selected,
                    grouped = true,
                    state = listState,
                    onClick = { index ->
                        keyboard?.hide()
                        onOpen(state.results, index)
                    },
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    voiceLanguage: String,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val voiceIntent = remember(voiceLanguage) {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, voiceLanguage)
    }
    val voiceAvailable = remember(voiceIntent) {
        voiceIntent.resolveActivity(context.packageManager) != null
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(onQueryChange)
        }
    }
    val prompt = stringResource(R.string.speak_to_search)

    Box(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = modifier.fillMaxWidth(),
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                Row {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(Icons.Default.Clear, stringResource(R.string.clear))
                        }
                    } else if (voiceAvailable) {
                        IconButton(onClick = {
                            voiceLauncher.launch(Intent(voiceIntent).putExtra(RecognizerIntent.EXTRA_PROMPT, prompt))
                        }) {
                            Icon(Icons.Default.Mic, prompt)
                        }
                    }
                }
            },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
        )
    }
}

@Composable
private fun SearchOptions(
    mode: SearchMode,
    onModeChange: (SearchMode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (m in SearchMode.entries) {
            FilterChip(
                selected = m == mode,
                onClick = { onModeChange(m) },
                label = { Text(stringResource(m.label()), Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

fun SearchMode.label(): Int = when (this) {
    SearchMode.StartsWith -> R.string.search_mode_starts_with
    SearchMode.EndsWith -> R.string.search_mode_ends_with
    SearchMode.Exact -> R.string.search_mode_exact
}
