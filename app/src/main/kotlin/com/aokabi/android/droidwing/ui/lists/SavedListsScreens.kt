package com.aokabi.android.droidwing.ui.lists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.ArticleRef
import com.aokabi.android.droidwing.ui.components.ArticleList
import com.aokabi.android.droidwing.ui.components.EmptyState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    selected: ArticleRef?,
    onOpen: (List<ArticleItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    val items by container.articles.bookmarks.collectAsState(emptyList())
    var removing by remember { mutableStateOf<ArticleItem?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_bookmarks)) }) },
    ) { padding ->
        if (items.isEmpty()) {
            EmptyState(Icons.Outlined.BookmarkBorder, stringResource(R.string.no_bookmarks), Modifier.padding(padding))
        } else {
            ArticleList(
                items = items,
                selected = selected,
                onClick = { onOpen(items, it) },
                onLongClick = { removing = items[it] },
                modifier = Modifier.padding(padding),
            )
        }
    }

    removing?.let { item ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_remove_bookmark, item.title.plainText),
            confirm = stringResource(R.string.remove),
            onConfirm = { scope.launch { container.articles.setBookmarked(item.ref, item.title, false) } },
            onDismiss = { removing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    selected: ArticleRef?,
    onOpen: (List<ArticleItem>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalContext.current.appContainer
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(0) }
    val recent by container.articles.recent.collectAsState(emptyList())
    val mostViewed by container.articles.mostViewed.collectAsState(emptyList())
    val items = if (tab == 0) recent else mostViewed
    var removing by remember { mutableStateOf<ArticleItem?>(null) }
    var clearing by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.tab_history)) },
                actions = {
                    if (recent.isNotEmpty()) {
                        IconButton(onClick = { clearing = true }) {
                            Icon(Icons.Default.DeleteSweep, stringResource(R.string.clear_history))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_recent)) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_most_viewed)) })
            }
            if (items.isEmpty()) {
                EmptyState(Icons.Outlined.History, stringResource(R.string.no_history))
            } else {
                ArticleList(
                    items = items,
                    selected = selected,
                    onClick = { onOpen(items, it) },
                    onLongClick = { removing = items[it] },
                )
            }
        }
    }

    removing?.let { item ->
        ConfirmDialog(
            message = stringResource(R.string.confirm_remove_history, item.title.plainText),
            confirm = stringResource(R.string.remove),
            onConfirm = { scope.launch { container.articles.removeFromHistory(item.ref) } },
            onDismiss = { removing = null },
        )
    }
    if (clearing) {
        ConfirmDialog(
            message = stringResource(R.string.confirm_clear_history),
            confirm = stringResource(R.string.clear_history),
            onConfirm = { scope.launch { container.articles.clearHistory() } },
            onDismiss = { clearing = false },
        )
    }
}

@Composable
fun ConfirmDialog(message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
