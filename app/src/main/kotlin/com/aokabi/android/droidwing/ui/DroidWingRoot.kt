package com.aokabi.android.droidwing.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.aokabi.android.droidwing.R
import com.aokabi.android.droidwing.data.ArticleItem
import com.aokabi.android.droidwing.data.ArticleRef
import com.aokabi.android.droidwing.data.Settings
import com.aokabi.android.droidwing.data.expandUrlTemplate
import com.aokabi.android.droidwing.appContainer
import com.aokabi.android.droidwing.ui.article.ArticlePane
import com.aokabi.android.droidwing.ui.article.openExternally
import com.aokabi.android.droidwing.ui.components.ListDetail
import com.aokabi.android.droidwing.ui.dictionaries.DictionariesScreen
import com.aokabi.android.droidwing.ui.lists.BookmarksScreen
import com.aokabi.android.droidwing.ui.lists.HistoryScreen
import com.aokabi.android.droidwing.ui.search.SearchScreen
import com.aokabi.android.droidwing.ui.help.HelpDialog
import com.aokabi.android.droidwing.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import androidx.compose.ui.platform.LocalContext
import android.net.Uri

@Serializable object SearchRoute
@Serializable object BookmarksRoute
@Serializable object HistoryRoute
@Serializable object DictionariesRoute
@Serializable object SettingsRoute
@Serializable object ArticleRoute

private enum class TopLevel(
    val route: Any,
    val label: Int,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    Search(SearchRoute, R.string.tab_search, Icons.Outlined.Search, Icons.Filled.Search),
    Bookmarks(BookmarksRoute, R.string.tab_bookmarks, Icons.Outlined.Bookmarks, Icons.Filled.Bookmarks),
    History(HistoryRoute, R.string.tab_history, Icons.Outlined.History, Icons.Filled.History),
    Dictionaries(DictionariesRoute, R.string.dictionaries, Icons.AutoMirrored.Outlined.LibraryBooks, Icons.AutoMirrored.Filled.LibraryBooks),
    Settings(SettingsRoute, R.string.settings, Icons.Outlined.Settings, Icons.Filled.Settings),
}

@Composable
fun DroidWingRoot(viewModel: MainViewModel, settings: Settings) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val incomingQuery by viewModel.incomingQuery.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    if (!settings.helpShown) {
        val markShown = { scope.launch { context.appContainer.settings.update { it.copy(helpShown = true) } } }
        HelpDialog(
            onDismiss = { markShown() },
            onOpenDictionaries = {
                markShown()
                navController.navigateTopLevel(DictionariesRoute)
            },
        )
    }

    // A query from another app always lands on the search screen.
    LaunchedEffect(incomingQuery) {
        if (incomingQuery != null && destination?.hasRoute(SearchRoute::class) != true) {
            navController.navigateTopLevel(SearchRoute)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp
        val twoPane = maxWidth >= 840.dp
        val inArticle = destination?.hasRoute(ArticleRoute::class) == true
        val selection = viewModel.selection
        val selectedRef = if (twoPane) selection?.current?.ref else null

        val open: (List<ArticleItem>, Int) -> Unit = open@{ items, index ->
            val item = items[index]
            val ref = item.ref
            if (ref is ArticleRef.Web) {
                val dict = context.appContainer.library.dictionaries.value.firstOrNull { it.id == ref.dictionaryId }
                if (dict?.entity?.openExternally == true) {
                    openExternally(context, Uri.parse(expandUrlTemplate(dict.location, ref.query)))
                    return@open
                }
            }
            viewModel.select(items, index)
            if (!twoPane) navController.navigate(ArticleRoute) { launchSingleTop = true }
        }

        // Keep an open article visible when the window crosses the two-pane width:
        // growing moves it into the detail pane, shrinking back to full screen.
        var wasTwoPane by rememberSaveable { mutableStateOf(twoPane) }
        LaunchedEffect(twoPane, inArticle) {
            if (twoPane && inArticle) navController.popBackStack()
            if (wasTwoPane && !twoPane && selection != null && !inArticle) {
                navController.navigate(ArticleRoute) { launchSingleTop = true }
            }
            wasTwoPane = twoPane
        }

        val detail: (@Composable (Modifier) -> Unit)? = selection?.let { sel ->
            { modifier ->
                // A new list (e.g. another search) gets a fresh pager.
                key(sel.items) {
                    ArticlePane(
                        selection = sel,
                        settings = settings,
                        onIndexChange = viewModel::moveTo,
                        onClose = viewModel::clearSelection,
                        closeIsBack = false,
                        modifier = modifier,
                    )
                }
            }
        }

        val content: @Composable (Modifier) -> Unit = { modifier ->
            NavHost(navController, startDestination = SearchRoute, modifier = modifier) {
                composable<SearchRoute> {
                    ListDetail(twoPane, list = { m ->
                        SearchScreen(
                            settings = settings,
                            selected = selectedRef,
                            incomingQuery = incomingQuery,
                            onIncomingQueryConsumed = viewModel::consumeIncomingQuery,
                            onOpen = open,
                            onOpenDictionaries = { navController.navigateTopLevel(DictionariesRoute) },
                            modifier = m,
                        )
                    }, detail = detail)
                }
                composable<BookmarksRoute> {
                    ListDetail(twoPane, list = { m -> BookmarksScreen(selectedRef, open, m) }, detail = detail)
                }
                composable<HistoryRoute> {
                    ListDetail(twoPane, list = { m -> HistoryScreen(selectedRef, open, m) }, detail = detail)
                }
                composable<DictionariesRoute> { DictionariesScreen() }
                composable<SettingsRoute> { SettingsScreen() }
                composable<ArticleRoute> {
                    val sel = viewModel.selection
                    if (sel == null) {
                        LaunchedEffect(Unit) { navController.popBackStack() }
                    } else {
                        key(sel.items) {
                            ArticlePane(
                                selection = sel,
                                settings = settings,
                                onIndexChange = viewModel::moveTo,
                                onClose = { navController.popBackStack() },
                                closeIsBack = true,
                            )
                        }
                    }
                }
            }
        }

        val isSelected: (TopLevel) -> Boolean = { item ->
            destination?.hierarchy?.any { it.hasRoute(item.route::class) } == true
        }

        if (useRail) {
            Row(Modifier.fillMaxSize()) {
                if (!inArticle) {
                    NavigationRail {
                        TopLevel.entries.forEach { item ->
                            NavigationRailItem(
                                selected = isSelected(item),
                                onClick = { navController.navigateTopLevel(item.route) },
                                icon = { Icon(if (isSelected(item)) item.selectedIcon else item.icon, null) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                }
                content(Modifier.weight(1f))
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets(0),
                bottomBar = {
                    if (!inArticle) {
                        NavigationBar {
                            TopLevel.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = isSelected(item),
                                    onClick = { navController.navigateTopLevel(item.route) },
                                    icon = { Icon(if (isSelected(item)) item.selectedIcon else item.icon, null) },
                                    label = { Text(stringResource(item.label), maxLines = 1) },
                                )
                            }
                        }
                    }
                },
            ) { padding ->
                content(Modifier.padding(padding).consumeWindowInsets(padding))
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
