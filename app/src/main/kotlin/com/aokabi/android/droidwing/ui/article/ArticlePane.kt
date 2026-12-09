package com.aokabi.android.droidwing.ui.article

import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.ArticleRef
import com.aokabi.android.droidwing.data.Settings
import com.aokabi.android.droidwing.data.expandUrlTemplate
import com.aokabi.android.droidwing.data.usesAdvancedRequest
import com.aokabi.android.droidwing.data.webRequest
import com.aokabi.android.droidwing.eb.EbPosition
import com.aokabi.android.droidwing.ui.ArticleSelection
import com.aokabi.android.droidwing.ui.components.HeadingText
import com.aokabi.android.droidwing.ui.theme.isDarkTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How many times the normal touch slop a horizontal drag needs to start paging. */
private const val PAGER_SLOP_MULTIPLIER = 3f

/**
 * Shows the selected entry and lets the user page through the list it came
 * from. [onClose] is shown as a back/close button when non-null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArticlePane(
    selection: ArticleSelection,
    settings: Settings,
    onIndexChange: (Int) -> Unit,
    onClose: (() -> Unit)?,
    closeIsBack: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = context.appContainer
    val scope = rememberCoroutineScope()
    val items = selection.items
    val pagerState = rememberPagerState(initialPage = selection.index) { items.size }

    // Keep pager and selection in sync in both directions.
    LaunchedEffect(selection.index) {
        if (pagerState.currentPage != selection.index) pagerState.scrollToPage(selection.index)
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.distinctUntilChanged().collect { page ->
            onIndexChange(page)
            items.getOrNull(page)?.let { container.articles.recordView(it.ref, it.title) }
        }
    }

    val current = items.getOrNull(pagerState.currentPage) ?: return
    val entity by remember(current.ref) { container.articles.observe(current.ref) }.collectAsState(null)
    val dictionary = container.library.dictionaries.collectAsState().value.firstOrNull { it.id == current.ref.dictionaryId }

    var editingNote by rememberSaveable { mutableStateOf(false) }
    var viewingImage by remember { mutableStateOf<ByteArray?>(null) }

    val onTarget: (ArticleHtml.Target) -> Unit = { target ->
        scope.launch {
            when (target) {
                is ArticleHtml.Target.ColorGraphic ->
                    viewingImage = container.library.colorGraphic(target.dictionaryId, target.position)
                is ArticleHtml.Target.MonoGraphic ->
                    viewingImage = container.library.monoGraphic(
                        target.dictionaryId, target.position, target.width, target.height,
                    )
                is ArticleHtml.Target.Sound -> MediaActions.playSound(context, target)
                is ArticleHtml.Target.Movie -> MediaActions.openMovie(context, target)
                is ArticleHtml.Target.Reference, is ArticleHtml.Target.Font -> Unit // handled by the page
            }
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (onClose != null) {
                        IconButton(onClick = onClose) {
                            if (closeIsBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                            } else {
                                Icon(Icons.Default.Close, stringResource(R.string.close))
                            }
                        }
                    }
                },
                title = {
                    Column {
                        HeadingText(current.title, current.ref.dictionaryId, maxLines = 1)
                        Text(
                            current.dictionaryName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                },
                actions = {
                    val bookmarked = entity?.bookmarked == true
                    IconButton(onClick = {
                        scope.launch { container.articles.setBookmarked(current.ref, current.title, !bookmarked) }
                    }) {
                        Icon(
                            if (bookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            stringResource(if (bookmarked) R.string.remove_bookmark else R.string.add_bookmark),
                        )
                    }
                    IconButton(onClick = { editingNote = true }) {
                        Icon(Icons.Default.EditNote, stringResource(R.string.note))
                    }
                    val ref = current.ref
                    if (ref is ArticleRef.Web && dictionary != null && !dictionary.entity.usesAdvancedRequest) {
                        IconButton(onClick = {
                            openExternally(context, Uri.parse(expandUrlTemplate(dictionary.location, ref.query)))
                        }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, stringResource(R.string.open_in_browser))
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (items.size > 1) {
                BottomAppBar {
                    IconButton(
                        enabled = pagerState.currentPage > 0,
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } },
                    ) { Icon(Icons.AutoMirrored.Filled.NavigateBefore, stringResource(R.string.previous_entry)) }
                    Text(
                        "${pagerState.currentPage + 1} / ${items.size}",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    IconButton(
                        enabled = pagerState.currentPage < items.lastIndex,
                        onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } },
                    ) { Icon(Icons.AutoMirrored.Filled.NavigateNext, stringResource(R.string.next_entry)) }
                }
            }
        },
    ) { padding ->
        // A vertical scroll that drifts sideways must not flip the page: the
        // pager needs a longer horizontal drag than usual to start, and a
        // gesture that moves vertically first is locked out of paging until
        // the finger lifts.
        val viewConfiguration = LocalViewConfiguration.current
        val pagerViewConfiguration = remember(viewConfiguration) {
            object : ViewConfiguration by viewConfiguration {
                override val touchSlop = viewConfiguration.touchSlop * PAGER_SLOP_MULTIPLIER
            }
        }
        var verticalGesture by remember { mutableStateOf(false) }
        CompositionLocalProvider(LocalViewConfiguration provides pagerViewConfiguration) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = settings.swipeBetweenEntries && !verticalGesture,
                beyondViewportPageCount = 0,
                key = { items[it].ref.hashCode() * 31 + it },
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .pointerInput(viewConfiguration) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            var dx = 0f
                            var dy = 0f
                            var decided = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) break
                                if (!decided) {
                                    val delta = change.position - change.previousPosition
                                    dx += delta.x
                                    dy += delta.y
                                    if (abs(dy) > slop && abs(dy) > abs(dx)) {
                                        verticalGesture = true
                                        decided = true
                                    } else if (abs(dx) > slop) {
                                        decided = true
                                    }
                                }
                            }
                            verticalGesture = false
                        }
                    },
            ) { page ->
                CompositionLocalProvider(LocalViewConfiguration provides viewConfiguration) {
                    ArticlePage(
                        item = items[page],
                        settings = settings,
                        isCurrent = page == pagerState.currentPage,
                        onTarget = onTarget,
                    )
                }
            }
        }
    }

    if (editingNote) {
        NoteDialog(
            initial = entity?.note.orEmpty(),
            onDismiss = { editingNote = false },
            onSave = { note ->
                editingNote = false
                scope.launch { container.articles.setNote(current.ref, current.title, note) }
            },
        )
    }

    viewingImage?.let { data -> ImageViewer(data, onDismiss = { viewingImage = null }) }
}

@Composable
private fun ArticlePage(
    item: ArticleItem,
    settings: Settings,
    isCurrent: Boolean,
    onTarget: (ArticleHtml.Target) -> Unit,
) {
    val dark = isDarkTheme(settings.themeMode)
    when (val ref = item.ref) {
        is ArticleRef.Epwing -> EpwingPage(ref, settings, dark, isCurrent, onTarget)
        is ArticleRef.Web -> WebPage(ref, settings, dark, isCurrent, onTarget)
    }
}

@Composable
private fun EpwingPage(
    ref: ArticleRef.Epwing,
    settings: Settings,
    dark: Boolean,
    isCurrent: Boolean,
    onTarget: (ArticleHtml.Target) -> Unit,
) {
    val container = LocalContext.current.appContainer
    // Cross references followed from this entry; Back returns through them.
    val references = remember(ref) { mutableStateListOf<EbPosition>() }
    val note = remember(ref) { container.articles.observe(ref) }.collectAsState(null).value?.note
    val colors = articleColors(dark)
    val unavailable = stringResource(R.string.entry_unavailable)

    val content by produceState<WebContent?>(null, ref, references.lastOrNull(), settings.inlineImages, colors, note) {
        val reference = references.lastOrNull()
        val fragment = container.library.articleHtml(
            ref.dictionaryId,
            heading = if (reference == null) ref.heading else null,
            text = reference ?: ref.text,
            inlineImages = settings.inlineImages,
        )
        value = WebContent.Html(
            ref.dictionaryId,
            ArticleHtml.page(fragment ?: "<p>${ArticleHtml.escape(unavailable)}</p>", colors, note),
        )
    }

    BackHandler(enabled = isCurrent && references.isNotEmpty()) { references.removeAt(references.lastIndex) }

    val html = content
    if (html == null) {
        Loading()
    } else {
        ArticleWebView(
            content = html,
            textZoom = settings.textZoom,
            darkTheme = dark,
            onTarget = { target ->
                if (target is ArticleHtml.Target.Reference) references += target.position else onTarget(target)
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun WebPage(
    ref: ArticleRef.Web,
    settings: Settings,
    dark: Boolean,
    isCurrent: Boolean,
    onTarget: (ArticleHtml.Target) -> Unit,
) {
    val context = LocalContext.current
    val dictionary = context.appContainer.library.dictionaries.collectAsState().value
        .firstOrNull { it.id == ref.dictionaryId } ?: return
    val url = expandUrlTemplate(dictionary.location, ref.query)

    if (dictionary.entity.openExternally) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(url, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { openExternally(context, Uri.parse(url)) }) {
                Text(stringResource(R.string.open_in_browser))
            }
        }
        return
    }

    var webView by remember { mutableStateOf<WebView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    BackHandler(enabled = isCurrent && canGoBack) { webView?.goBack() }
    ArticleWebView(
        content = WebContent.Url(dictionary.entity.webRequest(ref.query)),
        textZoom = settings.textZoom,
        darkTheme = dark,
        onTarget = onTarget,
        onWebViewCreated = { webView = it },
        onPageChanged = { canGoBack = it.canGoBack() },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun articleColors(dark: Boolean): ArticleHtml.Colors {
    val scheme = MaterialTheme.colorScheme
    fun Color.css() = "#%06X".format(toArgb() and 0xFFFFFF)
    return remember(scheme, dark) {
        ArticleHtml.Colors(
            text = scheme.onSurface.css(),
            background = scheme.surface.css(),
            link = scheme.primary.css(),
            keyword = scheme.tertiary.css(),
            divider = scheme.outlineVariant.css(),
            dark = dark,
        )
    }
}

@Composable
private fun Loading() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
private fun NoteDialog(initial: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.note)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (initial.isNotEmpty()) {
                    TextButton(onClick = { onSave("") }) { Text(stringResource(R.string.delete)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

@Composable
private fun ImageViewer(data: ByteArray, onDismiss: () -> Unit) {
    val bitmap = remember(data) { BitmapFactory.decodeByteArray(data, 0, data.size)?.asImageBitmap() }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val transform = rememberTransformableState { _, zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 8f)
        offset += pan
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.9f)),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .transformable(transform)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            } else {
                Text(stringResource(R.string.media_unavailable), color = Color.White)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Icon(Icons.Default.Close, stringResource(R.string.close), tint = Color.White)
            }
        }
    }
}
