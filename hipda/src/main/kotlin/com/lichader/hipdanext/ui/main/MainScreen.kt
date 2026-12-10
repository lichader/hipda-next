package com.lichader.hipdanext.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.max
import com.lichader.hipdanext.R
import kotlinx.coroutines.launch

/**
 * The redesigned main screen: a search app bar, the forum's threads, a floating navigation bar with 发帖 above it at
 * the bottom of the list, and the forums in a modal drawer. On a wide window, [detail] shows beside the list, with a
 * divider between them that drags the list wider or narrower and can collapse it.
 */
@Composable
fun MainScreen(
    state: MainScreenState,
    snackbar: SnackbarHostState,
    /** The list's width when [detail] shows beside it, until the user drags the divider. */
    listWidth: Dp = 328.dp,
    /** What shows beside the list, on a wide window. */
    detail: (@Composable () -> Unit)? = null,
    listPane: ListPaneState = rememberListPaneState(),
    onAction: (MainAction) -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var appearanceSheet by rememberSaveable { mutableStateOf(false) }
    // The list keeps its place, such as how far it was scrolled, while it is collapsed, and each page while another
    // shows.
    val listStates = rememberSaveableStateHolder()
    val pageStates = rememberSaveableStateHolder()
    val scrollToTop = remember { ScrollToTopRequests() }
    // What the page is filtered by; it starts empty each time a page opens.
    var query by rememberSaveable(state.page, state.myPosts, state.allHistory) { mutableStateOf("") }
    // The search being written, and its choices, from the last one sent each time the search opens.
    var searchText by rememberSaveable(state.searching) { mutableStateOf(state.search.query) }
    var fullText by rememberSaveable(state.searching) { mutableStateOf(state.search.fullText) }
    var allForums by rememberSaveable(state.searching) { mutableStateOf(state.search.allForums) }
    val submitSearch = { if (searchText.isNotBlank()) onAction(MainAction.SubmitSearch(searchText.trim(), fullText, allForums)) }
    val openDrawer = { scope.launch { drawerState.open() }; Unit }
    val showAppearance = {
        scope.launch { drawerState.close() }
        appearanceSheet = true
    }
    BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ForumsDrawer(state, onAppearance = showAppearance) { action ->
                scope.launch { drawerState.close() }
                onAction(action)
            }
        },
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            val widths = MinListWidth..max(MinListWidth, maxWidth - ListDividerWidth - MinDetailWidth)
            val width = (if (listPane.width.isSpecified) listPane.width else listWidth).coerceIn(widths)
            Row(Modifier.fillMaxSize()) {
                val listModifier = if (detail != null) Modifier.width(width) else Modifier.weight(1f)
                if (detail == null || !listPane.collapsed) {
                    listStates.SaveableStateProvider("list") {
                        Scaffold(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            topBar = {
                                when {
                                    state.searching -> SearchAppBar(state, openDrawer, onAction, leading = {
                                        IconButton(onClick = { onAction(MainAction.CloseSearch) }) {
                                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "关闭搜索")
                                        }
                                    }) {
                                        SearchField(
                                            searchText,
                                            { searchText = it },
                                            if (allForums) "在全部论坛中搜索" else "在 ${state.forum.name} 中搜索",
                                            onSubmit = submitSearch,
                                            focused = true,
                                        )
                                    }
                                    state.myPosts != null -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在我的帖子中搜索")
                                    }
                                    state.page == Destination.NewPosts -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在新帖中搜索")
                                    }
                                    state.allHistory -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在浏览记录中搜索")
                                    }
                                    state.page == Destination.Favorites -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在收藏中搜索")
                                    }
                                    state.page == Destination.Messages -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在消息中搜索")
                                    }
                                    else -> SearchAppBar(state, openDrawer, onAction, onClick = { onAction(MainAction.Search) }) {
                                        Text(
                                            "在 ${state.forum.name} 中搜索",
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(start = 4.dp, end = 12.dp),
                                        )
                                    }
                                }
                            },
                            bottomBar = {
                                // 我的帖子 and 全部浏览记录 are 我的's: its button stays selected, and brings 我的 back.
                                val subPage = state.myPosts != null || state.allHistory
                                FloatingNavigationBar(state.page, state.unreadMessages, state.drafts.unsent) { destination ->
                                    // The current page's button scrolls its list to the top; another page's opens it
                                    // where it was left.
                                    if (destination == state.page && !subPage) {
                                        scrollToTop.request()
                                    } else {
                                        onAction(MainAction.Open(destination))
                                    }
                                }
                            },
                            floatingActionButton = {
                                // Each page's own action: 发帖 on 论坛, 写短消息 on 消息.
                                val primary = when {
                                    state.searching || state.myPosts != null || state.allHistory -> null
                                    state.page == Destination.Forums -> "发帖" to MainAction.NewThread
                                    state.page == Destination.Messages -> "写短消息" to MainAction.NewMessage
                                    else -> null
                                }
                                if (primary != null && !state.loggedOut) {
                                    val (label, action) = primary
                                    ExtendedFloatingActionButton(
                                        onClick = { onAction(action) },
                                        icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                                        text = { Text(label) },
                                        // The button doesn't pass its label on to screen readers by itself.
                                        modifier = Modifier.semantics { contentDescription = label },
                                    )
                                }
                            },
                            snackbarHost = { SnackbarHost(snackbar) },
                            modifier = listModifier,
                        ) { padding ->
                            val pageKey = when {
                                state.searching -> "Search"
                                state.allHistory -> "AllHistory"
                                else -> state.myPosts?.name ?: state.page.name
                            }
                            pageStates.SaveableStateProvider(pageKey) {
                                CompositionLocalProvider(LocalScrollToTop provides scrollToTop) { when {
                                    state.searching -> PostItems(
                                        state, state.search.list,
                                        heading = null,
                                        emptyText = if (state.search.query.isEmpty() || state.search.wait != null) "" else "没有找到符合的帖子",
                                        filter = "",
                                        contentPadding = padding,
                                        onOpen = { item, last -> onAction(MainAction.OpenPost(item, last)) },
                                        onRefresh = null,
                                        onLoadMore = { onAction(MainAction.LoadMoreSearch) },
                                    ) {
                                        SearchOptions(state.forum.name, fullText, allForums, { fullText = it }, { allForums = it })
                                        state.search.wait?.let { SearchWaitCard(state.search.query, it) { onAction(MainAction.RetrySearch) } }
                                    }
                                    state.myPosts != null -> {
                                        val mine = state.myPosts
                                        PostItems(
                                            state, if (mine == MyPosts.Threads) state.myThreads else state.myReplies,
                                            heading = "我的帖子",
                                            emptyText = if (mine == MyPosts.Threads) "还没有发过帖子" else "还没有回复过",
                                            filter = query,
                                            contentPadding = padding,
                                            onOpen = { item, last -> onAction(MainAction.OpenPost(item, last)) },
                                            onRefresh = { onAction(MainAction.RefreshMyPosts) },
                                            onLoadMore = { onAction(MainAction.LoadMoreMyPosts) },
                                        ) {
                                            val lists = MyPosts.entries
                                            ConnectedButtons(lists.map { it.label }, lists.indexOf(mine)) {
                                                onAction(MainAction.SwitchMyPosts(lists[it]))
                                            }
                                        }
                                    }
                                    state.page == Destination.NewPosts -> PostItems(
                                        state, state.newPosts,
                                        heading = "今日新帖",
                                        emptyText = "今天还没有新帖",
                                        filter = query,
                                        contentPadding = padding,
                                        onOpen = { item, last -> onAction(MainAction.OpenPost(item, last)) },
                                        onRefresh = { onAction(MainAction.RefreshNewPosts) },
                                        onLoadMore = { onAction(MainAction.LoadMoreNewPosts) },
                                    )
                                    state.allHistory -> HistoryList(state, query, padding, onAction)
                                    state.page == Destination.Me -> MePage(state, padding, onAction)
                                    state.page == Destination.Favorites -> SavedList(state, query, padding, onAction)
                                    state.page == Destination.Messages -> MessagesList(state, query, padding, onAction)
                                    else -> ThreadList(state, padding, onAction)
                                } }
                            }
                        }
                    }
                }
                if (detail != null) {
                    ListDivider(listPane, width, widths)
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    ) { detail() }
                }
            }
        }
    }
    state.urlDialog?.let { OpenUrlDialog(it, onAction) }
    state.smsDialog?.let { SendSmsDialog(it, onAction) }
    state.login?.let { LoginSheet(it, state.importError, onAction) }
    if (appearanceSheet) {
        AppearanceSheet(
            state.appearance,
            onChange = { onAction(MainAction.ChangeAppearance(it)) },
            onDismiss = { appearanceSheet = false },
        )
    }
}
