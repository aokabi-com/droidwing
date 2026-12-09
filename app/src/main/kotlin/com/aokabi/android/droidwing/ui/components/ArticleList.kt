package com.aokabi.android.droidwing.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.ArticleRef

/**
 * A list of entries. With [grouped], consecutive entries of the same
 * dictionary get a sticky dictionary header (used for search results).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArticleList(
    items: List<ArticleItem>,
    selected: ArticleRef?,
    onClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    grouped: Boolean = false,
    onLongClick: ((index: Int) -> Unit)? = null,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 16.dp),
) {
    LazyColumn(modifier = modifier.fillMaxSize(), state = state, contentPadding = contentPadding) {
        var lastDictionary: Long? = null
        items.forEachIndexed { index, item ->
            val dictId = item.ref.dictionaryId
            if (grouped && dictId != lastDictionary) {
                lastDictionary = dictId
                stickyHeader(key = "h$index") {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        Text(
                            item.dictionaryName,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            item(key = "i$index") {
                ListItem(
                    headlineContent = { HeadingText(item.title, dictId, maxLines = 2) },
                    supportingContent = if (grouped) null else {
                        { Text(item.dictionaryName, maxLines = 1) }
                    },
                    colors = if (item.ref == selected) {
                        ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    } else {
                        ListItemDefaults.colors()
                    },
                    modifier = Modifier.combinedClickable(
                        onClick = { onClick(index) },
                        onLongClick = onLongClick?.let { { it(index) } },
                    ),
                )
            }
        }
    }
}

/** Centered message used for empty lists. */
@Composable
fun EmptyState(
    icon: ImageVector,
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
            Spacer(Modifier.height(16.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                Spacer(Modifier.height(16.dp))
                action()
            }
        }
    }
}

/** Side-by-side list and detail on wide windows; just the list otherwise. */
@Composable
fun ListDetail(
    wide: Boolean,
    list: @Composable (Modifier) -> Unit,
    detail: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (!wide) {
        list(modifier.fillMaxSize())
        return
    }
    Row(modifier.fillMaxSize()) {
        list(Modifier.weight(0.4f).fillMaxSize())
        androidx.compose.material3.VerticalDivider()
        Box(Modifier.weight(0.6f).fillMaxSize()) {
            detail?.invoke(Modifier.fillMaxSize())
        }
    }
}

@Composable
internal fun ListDivider() = HorizontalDivider()
