package com.lichader.hipdanext.ui.main

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.max
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.ReadProgress
import com.lichader.hipdanext.forum.lists.ListItem as Message
import com.lichader.hipdanext.forum.lists.ListItem as SavedThread
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import kotlinx.coroutines.launch

/** A forum the user follows, as the drawer lists it. */
data class ForumEntry(val fid: Int, val name: String)

/** The signed-in account, or a saved one; a saved account's uid is empty until a page told it. */
data class AccountEntry(val username: String, val uid: String)

/** Where users' avatar pictures are, by user ID; null for a user without one. */
fun interface AvatarSource {
    fun url(uid: String): String?
}

/** 打开站内地址: the address typed so far, and whether the app can open it. */
data class UrlDialog(val text: String, val valid: Boolean)

/** The drawer's 草稿 counts: the posts that did not go out or may not have, and the drafts. */
data class DraftCounts(val unsent: Int = 0, val drafts: Int = 0)

/** The navigation bar's destinations: pages of this screen, which show in the list's place. */
enum class Destination(val label: String, @param:DrawableRes val icon: Int) {
    Forums("论坛", R.drawable.ic_forum),
    NewPosts("新帖", R.drawable.ic_bolt),
    Messages("消息", R.drawable.ic_mail),
    Favorites("收藏", R.drawable.ic_bookmark),
    History("历史", R.drawable.ic_history),
}

/** What the main screen shows. */
data class MainScreenState(
    val forums: List<ForumEntry>,
    val forum: ForumEntry,
    val threads: List<ThreadSummary>,
    val loading: Boolean,
    /** The forum's thread types, 全部 first; empty if it has none. */
    val types: List<ThreadType> = emptyList(),
    /** The type shown, or empty for 全部. */
    val typeId: String = "",
    /** The list is loading again from its first page, for another type: the rows give way to a loading indicator. */
    val reloading: Boolean = false,
    /** The rows are the ones saved when the list was last shown, while its first page loads again. */
    val refreshingSaved: Boolean = false,
    /** Why the forum can't be opened, which shows in place of the threads; null when it can. */
    val down: String? = null,
    /** The forum said the session is gone. */
    val loggedOut: Boolean,
    val account: AccountEntry?,
    /** The accounts saved on the device to switch between, the signed-in one among them. */
    val savedAccounts: List<AccountEntry> = emptyList(),
    /** Unread private messages and thread notifications, for the 消息 badge. */
    val unreadMessages: Int,
    /** Avatar pictures, or null to show the letter avatars only, as the avatar setting may ask on mobile data. */
    val avatars: AvatarSource? = null,
    val appearance: Appearance = Appearance(),
    /** The forum's threads are in the order they were started rather than of their latest reply. */
    val sortByPostTime: Boolean = false,
    /** Pinned threads are listed; the user can hide them. */
    val showSticky: Boolean = true,
    /** The threads the user has opened, by ID: their rows are a shade darker. */
    val visited: Set<String> = emptySet(),
    /** How many replies each opened thread had when the user last read to its end, where that is known. */
    val seenReplies: Map<String, Int> = emptyMap(),
    /** 打开站内地址, while it is open. */
    val urlDialog: UrlDialog? = null,
    /** The thread open beside the list, on a wide window. */
    val selected: String? = null,
    /** The page in the list's place: 论坛, the forum's threads, or another of the bar's destinations. */
    val page: Destination = Destination.Forums,
    /** 浏览记录, the last opened first; null until it is read. */
    val history: List<HistoryEntry>? = null,
    /** 收藏与关注. */
    val saved: SavedPage = SavedPage(),
    /** How far the user has read each thread in 浏览记录, by ID, for the rows in 收藏与关注. */
    val readProgress: Map<String, ReadProgress> = emptyMap(),
    /** Which threads are in 收藏 and 关注, for the long-press menu there. */
    val savedCheck: SavedCheck? = null,
    /** 消息. */
    val messages: MessagesPage = MessagesPage(),
    /** 写短消息, while it is open. */
    val smsDialog: SmsDialog? = null,
    /** 登录, while its sheet is open. */
    val login: LoginForm? = null,
    /** 论坛's search is open, in the forum's threads' place. */
    val searching: Boolean = false,
    /** The last search sent, and its results. */
    val search: SearchResults = SearchResults(),
    /** 今日新帖. */
    val newPosts: PostsList = PostsList(),
    /** 我的帖子 or 我的回复, in the page's place while it is open; no bar destination is then selected. */
    val myPosts: MyPosts? = null,
    /** The user's threads, and their replies. */
    val myThreads: PostsList = PostsList(),
    val myReplies: PostsList = PostsList(),
    /** The drawer's 草稿 counts. */
    val drafts: DraftCounts = DraftCounts(),
)

/**
 * Taps on the current page's button in the navigation bar, as a count the visible list watches: it scrolls to the top
 * each time the count grows (see [ScrollToTopEffect]).
 */
@Stable
class ScrollToTopRequests {
    var count by mutableIntStateOf(0)
        private set

    fun request() {
        count++
    }
}

internal val LocalScrollToTop = staticCompositionLocalOf { ScrollToTopRequests() }

/**
 * Scrolls [listState] back to the top when the navigation bar's current button is tapped. A long list jumps near the
 * top first, so it never animates through many rows. It only scrolls: nothing is requested from the forum.
 */
@Composable
internal fun ScrollToTopEffect(listState: LazyListState) {
    val requests = LocalScrollToTop.current
    // Only requests made while this list shows count; a list that comes back starts from the current count.
    val seen = remember { requests.count }
    LaunchedEffect(requests.count) {
        if (requests.count != seen) {
            if (listState.firstVisibleItemIndex > NearTopIndex) listState.scrollToItem(NearTopIndex)
            listState.animateScrollToItem(0)
        }
    }
}

private const val NearTopIndex = 3

/** What the user asked the main screen to do. */
sealed interface MainAction {
    data class SelectForum(val forum: ForumEntry) : MainAction
    data class SelectType(val typeId: String) : MainAction
    data object Refresh : MainAction
    /** 清除网络缓存后重试, after the forum couldn't be opened. */
    data object ClearCacheAndRetry : MainAction
    data object LoadMore : MainAction
    /** Opens [thread], at its last reply if [atLastPage]. */
    data class OpenThread(val thread: ThreadSummary, val atLastPage: Boolean = false) : MainAction
    /** Opens [entry]'s thread from 浏览记录, at its last reply if [atLastPage]. */
    data class OpenHistory(val entry: HistoryEntry, val atLastPage: Boolean = false) : MainAction
    /** Takes thread [tid] out of 浏览记录. */
    data class DeleteHistory(val tid: String) : MainAction
    /** Empties 浏览记录, after the user confirmed. */
    data object ClearHistory : MainAction
    /** Shows [list] on the 收藏与关注 page. */
    data class SwitchSaved(val list: SavedThreads) : MainAction
    data object RefreshSaved : MainAction
    data object LoadMoreSaved : MainAction
    /** Opens [item]'s thread from 收藏与关注, at its last reply if [atLastPage]. */
    data class OpenSaved(val item: SavedThread, val atLastPage: Boolean = false) : MainAction
    /** Picks thread [tid] for 取消收藏/取消关注, or unpicks it; the first starts selection mode. */
    data class ToggleSaved(val tid: String) : MainAction
    /** Picks all of [tids]. */
    data class SelectSaved(val tids: List<String>) : MainAction
    data object EndSavedSelection : MainAction
    /** Takes the picked threads off the list in one request, after the user confirmed. */
    data object RemoveSelectedSaved : MainAction
    /** Opens or, with null, closes the 更多操作 sheet of thread [tid]. */
    data class ShowSavedMenu(val tid: String?) : MainAction
    /** Takes thread [tid] off [list], the one shown, as 取消收藏 and 取消关注 there do. */
    data class RemoveSaved(val list: SavedThreads, val tid: String) : MainAction
    /** Adds thread [tid] to [list], or with [add] false takes it off, as the thread's own menu does. */
    data class ChangeSaved(val list: SavedThreads, val tid: String, val add: Boolean) : MainAction
    /** Shows [list] on the 消息 page. */
    data class SwitchMessages(val list: MessageList) : MainAction
    data object RefreshMessages : MainAction
    data object LoadMoreMessages : MainAction
    /** Opens a conversation, or what a notice is about; for a notice, [atLastPage] opens the thread's last page. */
    data class OpenMessage(val item: Message, val atLastPage: Boolean = false) : MainAction
    /** 写短消息: open its dialog, edit it, send it, close it. */
    data object NewMessage : MainAction
    data class EditSms(val recipient: String, val content: String) : MainAction
    data object SendSms : MainAction
    data object CloseSmsDialog : MainAction
    data class SortByPostTime(val byPostTime: Boolean) : MainAction
    data class ShowSticky(val show: Boolean) : MainAction
    data object NewThread : MainAction
    /** Opens 论坛's search, in the forum's threads' place. */
    data object Search : MainAction
    /** Sends a search for [query], in the full text or the titles, in all forums or the one shown. */
    data class SubmitSearch(val query: String, val fullText: Boolean, val allForums: Boolean) : MainAction
    data object CloseSearch : MainAction
    data object LoadMoreSearch : MainAction
    /** Opens a search result, a new post or one of the user's own: the thread or the post, or with [atLastPage] the
     * thread's last page. */
    data class OpenPost(val item: Message, val atLastPage: Boolean = false) : MainAction
    data object RefreshNewPosts : MainAction
    data object LoadMoreNewPosts : MainAction
    /** Shows [list] on the 我的帖子 page. */
    data class SwitchMyPosts(val list: MyPosts) : MainAction
    data object RefreshMyPosts : MainAction
    data object LoadMoreMyPosts : MainAction
    data class Open(val destination: Destination) : MainAction
    data object MyThreads : MainAction
    data object MyReplies : MainAction
    /** 草稿: the drafts' page, with the posts that did not go out. */
    data object Drafts : MainAction
    data object Blacklist : MainAction
    data object Settings : MainAction
    /** Open the login sheet. */
    data object Login : MainAction
    data class EditLogin(val username: String, val password: String, val question: String, val answer: String) : MainAction
    data object SubmitLogin : MainAction
    data object CloseLogin : MainAction
    data class ChangeAppearance(val appearance: Appearance) : MainAction
    /** 打开站内地址: ask for an address, as typed, to open. */
    data object AskForUrl : MainAction
    data class EditUrl(val text: String) : MainAction
    data class OpenUrl(val text: String) : MainAction
    data object CloseUrlDialog : MainAction
    /** Log out; [forget] also forgets the account, as 退出并清除登录信息 does. */
    data class Logout(val forget: Boolean) : MainAction
    /** Switches to saved account [username]. */
    data class SwitchAccount(val username: String) : MainAction
    /** 添加账号: the login sheet, empty. */
    data object AddAccount : MainAction
    /** Takes saved account [username] off the list, after the user confirmed. */
    data class RemoveAccount(val username: String) : MainAction
}

/**
 * Beside the detail, the list's width as the user dragged it, and whether they collapsed it. It lasts through
 * rotation and recreation, not past the app.
 */
@Stable
class ListPaneState(width: Dp = Dp.Unspecified, collapsed: Boolean = false) {
    /** The width the user dragged the list to, or [Dp.Unspecified] for the layout's own. */
    var width by mutableStateOf(width)
    var collapsed by mutableStateOf(collapsed)

    companion object {
        val Saver = listSaver<ListPaneState, Any>(
            save = { listOf(it.width.value, it.collapsed) },
            restore = { ListPaneState(Dp(it[0] as Float), it[1] as Boolean) },
        )
    }
}

@Composable
fun rememberListPaneState(): ListPaneState = rememberSaveable(saver = ListPaneState.Saver) { ListPaneState() }

/** The narrowest the list goes beside the detail. */
private val MinListWidth = 280.dp

/** The narrowest the detail goes beside the list. */
private val MinDetailWidth = 360.dp

private val ListDividerWidth = 24.dp

/** How much wider or narrower the divider's accessibility actions make the list. */
private val ListWidthStep = 40.dp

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
    var query by rememberSaveable(state.page, state.myPosts) { mutableStateOf("") }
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
                                    state.page == Destination.History -> SearchAppBar(state, openDrawer, onAction) {
                                        SearchField(query, { query = it }, "在浏览记录中搜索")
                                    }
                                    state.page == Destination.Favorites && state.saved.selection != null -> {
                                        val picked = state.saved.selection
                                        SavedSelectionBar(state.saved.list, picked.size, picked.singleOrNull(), onAction) {
                                            onAction(MainAction.SelectSaved(filterSaved(state.saved.items, query).mapNotNull { it.tid }))
                                        }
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
                                FloatingNavigationBar(state.page.takeIf { state.myPosts == null }, state.unreadMessages) { destination ->
                                    // The current page's button scrolls its list to the top; another page's opens it
                                    // where it was left.
                                    if (destination == state.page && state.myPosts == null) {
                                        scrollToTop.request()
                                    } else {
                                        onAction(MainAction.Open(destination))
                                    }
                                }
                            },
                            floatingActionButton = {
                                // Each page's own action: 发帖 on 论坛, 写短消息 on 消息.
                                val primary = when {
                                    state.searching || state.myPosts != null -> null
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
                            pageStates.SaveableStateProvider(if (state.searching) "Search" else state.myPosts?.name ?: state.page.name) {
                                CompositionLocalProvider(LocalScrollToTop provides scrollToTop) { when {
                                    state.searching -> PostItems(
                                        state, state.search.list,
                                        heading = null,
                                        emptyText = if (state.search.query.isEmpty()) "" else "没有找到符合的帖子",
                                        filter = "",
                                        contentPadding = padding,
                                        onOpen = { item, last -> onAction(MainAction.OpenPost(item, last)) },
                                        onRefresh = null,
                                        onLoadMore = { onAction(MainAction.LoadMoreSearch) },
                                    ) {
                                        SearchOptions(state.forum.name, fullText, allForums, { fullText = it }, { allForums = it })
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
                                    state.page == Destination.History -> HistoryList(state, query, padding, onAction)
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
    state.login?.let { LoginSheet(it, onAction) }
    if (appearanceSheet) {
        AppearanceSheet(
            state.appearance,
            onChange = { onAction(MainAction.ChangeAppearance(it)) },
            onDismiss = { appearanceSheet = false },
        )
    }
}

/**
 * A search field shaped bar, with the forums button, or [leading] instead, and [field], and the account beside it.
 * With [onClick], as on 论坛, the whole bar is a tap target that opens search in the forum.
 */
@Composable
private fun SearchAppBar(
    state: MainScreenState,
    onMenu: () -> Unit,
    onAction: (MainAction) -> Unit,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    field: @Composable RowScope.() -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
    ) {
        val shape = MaterialTheme.shapes.extraLarge
        val color = MaterialTheme.colorScheme.surfaceContainerLowest
        val pill = Modifier
            .weight(1f)
            .fillMaxHeight()
        val content = @Composable {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                if (leading != null) {
                    leading()
                } else {
                    IconButton(onClick = onMenu) {
                        Icon(painterResource(R.drawable.ic_menu), contentDescription = "论坛列表")
                    }
                }
                field()
            }
        }
        if (onClick != null) {
            Surface(onClick = onClick, shape = shape, color = color, modifier = pill, content = content)
        } else {
            Surface(shape = shape, color = color, modifier = pill, content = content)
        }
        AccountButton(state.account, state.savedAccounts, state.avatars, onAction)
    }
}

/**
 * A text field that filters the page as the user types, or with [onSubmit] sends a search with the keyboard's search
 * key, showing [placeholder] until they type, and a button that clears it. Tapping anywhere on it brings up the
 * keyboard; a [focused] one has it up from the start.
 */
@Composable
private fun RowScope.SearchField(
    query: String,
    onQuery: (String) -> Unit,
    placeholder: String,
    onSubmit: (() -> Unit)? = null,
    focused: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val requester = remember { FocusRequester() }
    if (focused) LaunchedEffect(Unit) { requester.requestFocus() }
    BasicTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // A filter works as the user types, so there the keyboard's search key only puts the keyboard away.
        keyboardActions = KeyboardActions(onSearch = {
            onSubmit?.invoke()
            focus.clearFocus()
        }),
        decorationBox = { field ->
            Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, maxLines = 1)
                }
                field()
            }
        },
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .focusRequester(requester)
            .padding(start = 4.dp, end = if (query.isEmpty()) 12.dp else 0.dp),
    )
    if (query.isNotEmpty()) {
        IconButton(onClick = { onQuery("") }) {
            Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "清除搜索")
        }
    }
}

/**
 * The account's avatar, which opens the account menu. Logged out, it is a button that logs in, or with saved accounts
 * opens the menu to choose one.
 */
@Composable
private fun AccountButton(account: AccountEntry?, saved: List<AccountEntry>, avatars: AvatarSource?, onAction: (MainAction) -> Unit) {
    if (account == null && saved.isEmpty()) {
        IconButton(onClick = { onAction(MainAction.Login) }) {
            Icon(painterResource(R.drawable.ic_person), contentDescription = "登录")
        }
        return
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            if (account == null) {
                Icon(painterResource(R.drawable.ic_person), contentDescription = "登录")
            } else {
                // The avatar fills the button's 40 dp circle.
                Avatar(account.uid, account.username, 40.dp, avatars, contentDescription = "我的账号")
            }
        }
        AccountMenu(menu, onDismiss = { menu = false }, account, saved, avatars, onAction)
    }
}

/**
 * The account menu, from the account button: the saved accounts, the signed-in one marked, to switch to another;
 * 添加账号; and with an account, 退出登录. Taking a saved account off the list and logging out each ask first.
 */
@Composable
private fun AccountMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    account: AccountEntry?,
    saved: List<AccountEntry>,
    avatars: AvatarSource?,
    onAction: (MainAction) -> Unit,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        saved.forEach { entry ->
            val current = entry.username.equals(account?.username, ignoreCase = true)
            DropdownMenuItem(
                text = { Text(entry.username, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                // Only the signed-in account's picture, which shows already: the others' would each be a request.
                leadingIcon = { Avatar(entry.uid, entry.username, 24.dp, avatars.takeIf { current }) },
                trailingIcon = {
                    if (current) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = "当前账号")
                    } else {
                        IconButton(onClick = { onDismiss(); confirmRemove = entry.username }) {
                            Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "移除 ${entry.username}")
                        }
                    }
                },
                onClick = {
                    onDismiss()
                    if (!current) onAction(MainAction.SwitchAccount(entry.username))
                },
            )
        }
        DropdownMenuItem(
            text = { Text("添加账号") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            onClick = { onDismiss(); onAction(MainAction.AddAccount) },
        )
        if (account != null) {
            HorizontalDivider()
            DropdownMenuItem(text = { Text("退出登录") }, onClick = { onDismiss(); confirmLogout = true })
        }
    }
    if (confirmLogout && account != null) {
        LogoutDialog(account.username, onDismiss = { confirmLogout = false }) { forget ->
            confirmLogout = false
            onAction(MainAction.Logout(forget))
        }
    }
    confirmRemove?.let { username ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("移除账号？") },
            text = { Text("从保存的账号中移除 <$username>？再用它需要重新登录。") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = null; onAction(MainAction.RemoveAccount(username)) }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("取消") } },
        )
    }
}

/** 打开站内地址: an address on the forum, such as a thread's, opened in the app. */
@Composable
private fun OpenUrlDialog(dialog: UrlDialog, onAction: (MainAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(MainAction.CloseUrlDialog) },
        title = { Text("打开站内地址") },
        text = {
            OutlinedTextField(
                value = dialog.text,
                onValueChange = { onAction(MainAction.EditUrl(it)) },
                label = { Text("地址") },
                singleLine = true,
                isError = dialog.text.isNotBlank() && !dialog.valid,
            )
        },
        confirmButton = {
            TextButton(onClick = { onAction(MainAction.OpenUrl(dialog.text)) }, enabled = dialog.valid) { Text("打开") }
        },
        dismissButton = { TextButton(onClick = { onAction(MainAction.CloseUrlDialog) }) { Text("取消") } },
    )
}

/** 退出登录, and whether to forget the account too. */
@Composable
private fun LogoutDialog(username: String, onDismiss: () -> Unit, onLogout: (forget: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("退出登录？") },
        text = { Text("退出当前登录用户 <$username>？") },
        confirmButton = {
            Row {
                TextButton(onClick = { onLogout(true) }) { Text("退出并清除登录信息") }
                TextButton(onClick = { onLogout(false) }) { Text("退出") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * The destinations in a pill that floats over the bottom of the list, clear of the system navigation bar: each with
 * its icon above its label, the selected one's icon on a filled indicator.
 */
@Composable
private fun FloatingNavigationBar(page: Destination?, unreadMessages: Int, onSelect: (Destination) -> Unit) {
    ShortNavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        // The margins around the pill keep it off the system bars.
        windowInsets = WindowInsets(0),
        modifier = Modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            // Raised as the FAB above it is: both float over the list.
            .shadow(6.dp, CircleShape),
    ) {
        Destination.entries.forEach { destination ->
            val unread = destination == Destination.Messages && unreadMessages > 0
            ShortNavigationBarItem(
                selected = destination == page,
                onClick = { onSelect(destination) },
                icon = {
                    BadgedBox(badge = { if (unread) Badge { Text("$unreadMessages") } }) {
                        Icon(painterResource(destination.icon), contentDescription = null)
                    }
                },
                label = { Text(destination.label) },
                // The badge's number alone doesn't say what it counts.
                modifier = Modifier.semantics { if (unread) stateDescription = "$unreadMessages 条新消息" },
            )
        }
    }
}

/**
 * Between the list and the detail: a grip that drags the list to a width in [widths], and a button that collapses the
 * list and then, at the window's edge, brings it back as wide as it was. Screen readers get both as actions.
 */
@Composable
private fun ListDivider(pane: ListPaneState, width: Dp, widths: ClosedRange<Dp>) {
    val density = LocalDensity.current
    val collapsed = pane.collapsed
    val toggle = { pane.collapsed = !collapsed }
    // A drag's steps come faster than the screen recomposes, so each one adds to the width the last one left.
    val current = { if (pane.width.isSpecified) pane.width.coerceIn(widths) else width }
    val resize = { to: Dp -> pane.width = to.coerceIn(widths) }
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(ListDividerWidth)
            .fillMaxHeight()
            .draggable(
                state = rememberDraggableState { delta -> resize(current() + with(density) { delta.toDp() }) },
                orientation = Orientation.Horizontal,
                enabled = !collapsed,
            )
            .semantics {
                contentDescription = "列表分隔条"
                customActions = buildList {
                    add(CustomAccessibilityAction(if (collapsed) "展开列表" else "收起列表") { toggle(); true })
                    if (!collapsed && width < widths.endInclusive) {
                        add(CustomAccessibilityAction("加宽列表") { resize(current() + ListWidthStep); true })
                    }
                    if (!collapsed && width > widths.start) {
                        add(CustomAccessibilityAction("缩窄列表") { resize(current() - ListWidthStep); true })
                    }
                }
            },
    ) {
        Surface(
            onClick = toggle,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                painterResource(if (collapsed) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left),
                contentDescription = if (collapsed) "展开列表" else "收起列表",
                modifier = Modifier.padding(2.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        // The grip, as Material's drag handle draws it; its place stays when the list is collapsed, so the button
        // doesn't move.
        Box(
            Modifier
                .size(width = 4.dp, height = 48.dp)
                .background(if (collapsed) Color.Transparent else MaterialTheme.colorScheme.outline, CircleShape),
        )
    }
}

@Composable
private fun ForumsDrawer(state: MainScreenState, onAppearance: () -> Unit, onAction: (MainAction) -> Unit) {
    ModalDrawerSheet {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                "HiPDA Next",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp),
            )
            Text(
                "论坛",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
            )
            state.forums.forEach { forum ->
                NavigationDrawerItem(
                    label = { Text(forum.name) },
                    selected = forum.fid == state.forum.fid,
                    icon = { Icon(painterResource(R.drawable.ic_forum), contentDescription = null) },
                    onClick = { onAction(MainAction.SelectForum(forum)) },
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            if (state.account != null) {
                DrawerLink("我的帖子", R.drawable.ic_description) { onAction(MainAction.MyThreads) }
                DrawerLink("我的回复", R.drawable.ic_comment) { onAction(MainAction.MyReplies) }
                DraftsLink(state.drafts) { onAction(MainAction.Drafts) }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            DrawerLink("黑名单", R.drawable.ic_block) { onAction(MainAction.Blacklist) }
            DrawerLink("外观与字号", R.drawable.ic_text_format, onAppearance)
            DrawerLink("打开站内地址", R.drawable.ic_link) { onAction(MainAction.AskForUrl) }
            DrawerLink("设置", R.drawable.ic_settings) { onAction(MainAction.Settings) }
        }
    }
}

/** 草稿, with the posts that did not go out in a red badge and the drafts in grey after it; a count of 0 is left out. */
@Composable
private fun DraftsLink(counts: DraftCounts, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text("草稿") },
        selected = false,
        icon = { Icon(painterResource(R.drawable.ic_edit_note), contentDescription = null) },
        badge = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (counts.unsent > 0) {
                    Badge(Modifier.semantics { contentDescription = "${counts.unsent} 条没有发出" }) { Text("${counts.unsent}") }
                }
                if (counts.drafts > 0) {
                    Text(
                        "${counts.drafts}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .semantics { contentDescription = "${counts.drafts} 条草稿" },
                    )
                }
            }
        },
        onClick = onClick,
    )
}

@Composable
private fun DrawerLink(label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = false,
        icon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}
