package com.lichader.hipdanext.ui.thread

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AppearanceSheet
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.widget.ForumDownMessage
import com.lichader.hipdanext.ui.widget.OfflineBanner
import com.lichader.hipdanext.ui.widget.PageAction
import com.lichader.hipdanext.ui.widget.PageMessage
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.PageLoad
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.ScrollTarget
import com.lichader.hipdanext.utils.Utils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** What the thread screen shows besides the view model's state. */
data class ThreadScreenExtras(
    /** The forum's name, for the chip above the title; empty if unknown. */
    val forumName: String = "",
    /** The thread's starter, who gets the 楼主 tag on every page. */
    val starterUid: String = "",
    /** The user's own uid and name: their posts can be edited and deleted. */
    val ownUid: String = "",
    val ownName: String = "",
    val avatars: AvatarSource? = null,
    /** Post text, with the reader's size and line spacing settings applied. */
    val postStyle: TextStyle = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
    /** The 外观与字号 settings, which can be changed while reading. */
    val appearance: Appearance = Appearance(),
    /** False beside the thread list, where the thread has no back button. */
    val showBack: Boolean = true,
)

sealed interface ThreadAction {
    data object Back : ThreadAction
    data object AuthorOnly : ThreadAction
    data object Share : ThreadAction
    data object Reply : ThreadAction
    /** Goes on with the reply the user left unsent in the thread ([ThreadScreenViewModel.UiState.draft]). */
    data object ContinueDraft : ThreadAction
    /** Closes the quick-reply bar; its draft stays. */
    data object CloseReply : ThreadAction
    data class GoTo(val page: Int) : ThreadAction
    data class GoToFloor(val floor: Int) : ThreadAction
    /** The thread's last post. */
    data object Latest : ThreadAction
    data object Retry : ThreadAction
    /** 清除网络缓存后重试, after the forum couldn't be opened. */
    data object ClearCacheAndRetry : ThreadAction
    data object Login : ThreadAction
    data class Tap(val tap: PostTap) : ThreadAction
    /**
     * Shows the quoted post [pid] of thread [tid] over the thread; [from] is the post whose quote was tapped, or null
     * for a quote in the quoted post shown.
     */
    data class PeekQuote(val pid: String, val tid: String, val from: String?) : ThreadAction
    /** Closes the quoted post; the reader stays where they were. */
    data object ClosePeek : ThreadAction
    data object RetryPeek : ThreadAction
    /** Closes the quoted post and shows it in the thread. */
    data object JumpToPeek : ThreadAction
    /** Votes in the thread's poll for the options with these IDs. */
    data class Vote(val answers: List<String>) : ThreadAction
    data class ReplyTo(val post: Post) : ThreadAction
    data class Quote(val post: Post) : ThreadAction
    data class SharePost(val post: Post) : ThreadAction
    data class Copy(val post: Post) : ThreadAction
    /** Shows only the posts of [post]'s author, as 只看楼主 does for the thread's. */
    data class ShowOnly(val post: Post) : ThreadAction
    /** Puts [post]'s author on the blacklist; the user can take it back. */
    data class Block(val post: Post) : ThreadAction
    /** Takes [post]'s author off the blacklist, from their opened post. */
    data class Unblock(val post: Post) : ThreadAction
    data class Edit(val post: Post) : ThreadAction
    /** Deletes [post], or empties it where the forum doesn't allow deleting; the user confirmed it. */
    data class Delete(val post: Post) : ThreadAction
    /** Reports [post] to the moderators; the user's own posts can't be. */
    data class Report(val post: Post) : ThreadAction
    data class UserInfo(val uid: String, val name: String) : ThreadAction
    data class Warnings(val uid: String) : ThreadAction
    data object CloseWarnings : ThreadAction
    /** The reader scrolled up to the top of the loaded pages. */
    data object LoadPrevious : ThreadAction
    data object RetryPrevious : ThreadAction
    data object RetryNext : ThreadAction
    data object Refresh : ThreadAction
    /** At the end of the thread, the reader asked whether it has new replies. */
    data object CheckNew : ThreadAction
    data object ToggleFavorite : ThreadAction
    data object ToggleAttention : ThreadAction
    data object OpenInBrowser : ThreadAction
    data object CopyAddress : ThreadAction
    data class ChangeAppearance(val appearance: Appearance) : ThreadAction
}

/** Whether the thread is in the user's 收藏 and 关注 lists, for the 更多 menu's wording. */
data class SavedState(val favorite: Boolean = false, val attention: Boolean = false)

/**
 * The redesigned thread screen on a phone: the title, then the loaded pages' posts, each page a segmented list after
 * a 第 N 页 divider, and a floating toolbar for paging with reply as its button. The toolbar folds away to the button
 * while the reader scrolls down. While the quick-reply bar, [replyBar], is open, it is under the posts in the
 * toolbar's place, and a tap on the posts closes it. A [card], such as that of a reply that may not have gone out,
 * takes the toolbar's place while there is one.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThreadScreen(
    state: ThreadScreenViewModel.UiState,
    extras: ThreadScreenExtras,
    snackbar: SnackbarHostState,
    onScrolled: () -> Unit,
    saved: SavedState = SavedState(),
    /** Half-folded, as on a table: the posts above the fold, the reading controls below it. */
    tabletop: Boolean = false,
    /** Told the floors of the posts at the top and at the bottom of the screen whenever they change. */
    onReading: (Int, Int) -> Unit = { _, _ -> },
    replyBar: (@Composable () -> Unit)? = null,
    card: (@Composable BoxScope.() -> Unit)? = null,
    onAction: (ThreadAction) -> Unit,
) {
    val listState = rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(true) }
    var jumpSheet by rememberSaveable { mutableStateOf(false) }
    var appearanceSheet by rememberSaveable { mutableStateOf(false) }
    val rows = remember(state.pages, state.previous, state.next, state.seenFloor, state.lastPage, state.blocked, state.foldBlocked) {
        threadRows(state)
    }
    // The page and floor of the post at the top of the screen.
    val position by remember(rows) {
        derivedStateOf {
            val top = rows.subList(listState.firstVisibleItemIndex.coerceAtMost(rows.size), rows.size).firstOrNull { it is ThreadItem.PostItem }
                ?: rows.lastOrNull { it is ThreadItem.PostItem }
            (top as? ThreadItem.PostItem)?.let { Position(it.page, it.post.floor) }
        }
    }

    // Folds the toolbar while scrolling down, opens it again on the way up: what the list scrolled one way, added up,
    // so a slow scroll counts as much as a quick one, and a post of any height.
    val fold = remember {
        object : NestedScrollConnection {
            var moved = 0f

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val y = consumed.y
                if (y == 0f) return Offset.Zero
                moved = if (moved != 0f && sign(y) != sign(moved)) y else moved + y
                if (moved < -FOLD_DISTANCE) expanded = false else if (moved > FOLD_DISTANCE) expanded = true
                return Offset.Zero
            }
        }
    }
    // Brings what the pages were opened for into view: their top, a page, the last post or one a link pointed at.
    LaunchedEffect(state.scrollTo, rows) {
        val target = state.scrollTo ?: return@LaunchedEffect
        if (state.posts.isEmpty()) return@LaunchedEffect
        val index = when (target) {
            ScrollTarget.Top -> 0
            is ScrollTarget.Page -> if (target.page == state.pages.first().page) 0 else rows.indexOfFirst { it == ThreadItem.PageStart(target.page) }
            ScrollTarget.LastPost -> rows.indexOfLast { it is ThreadItem.PostItem }
            is ScrollTarget.Post -> rows.indexOfFirst { it is ThreadItem.PostItem && it.post.pid == target.pid }
            is ScrollTarget.Floor -> rows.indexOfLast { it is ThreadItem.PostItem && it.post.floor <= target.floor }
        }
        if (index >= 0) listState.scrollToItem(index)
        onScrolled()
    }
    // A page added above the reader leaves the post they are looking at where it is. The list keeps its first row
    // where it is, which moves the posts down when that row is the title or a message above the pages.
    val shown = remember { object { var rows: List<ThreadItem>? = null } }
    SideEffect {
        if (shown.rows === rows) return@SideEffect
        shown.rows = rows
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.firstOrNull()?.contentType in ANCHORS) return@SideEffect
        val anchor = visible.firstOrNull { it.contentType in ANCHORS } ?: return@SideEffect
        val index = rows.indexOfFirst { it.key == anchor.key }
        if (index >= 0 && index != anchor.index) listState.requestScrollToItem(index, -anchor.offset)
    }
    // Tells which posts are at the top and the bottom of the screen: the thread opens there next time, and the page
    // after the loaded ones loads as the reader comes near it.
    val reading by rememberUpdatedState(onReading)
    LaunchedEffect(listState, rows) {
        val floors = rows.filterIsInstance<ThreadItem.PostItem>().associate { it.key to it.post.floor }
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val top = visible.firstNotNullOfOrNull { floors[it.key] }
            val bottom = visible.lastOrNull { it.key in floors }?.let { floors[it.key] }
            if (top != null && bottom != null) top to bottom else null
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { (top, bottom) -> reading(top, bottom) }
    }
    // At the end of the thread, with its last post in view, 最新 has nowhere to go.
    val atLatest by remember(listState) {
        derivedStateOf { listState.layoutInfo.visibleItemsInfo.any { it.key == ThreadItem.End.key } }
    }
    // Scrolling up as far as the title loads the page before the loaded ones; jumping there doesn't.
    val action by rememberUpdatedState(onAction)
    val atTop = remember(listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed.y + available.y > 0 && listState.firstVisibleItemIndex == 0) action(ThreadAction.LoadPrevious)
                return Offset.Zero
            }
        }
    }

    // Pulling on past the end of the thread checks for new replies, once a pull.
    val pullDistance = with(LocalDensity.current) { PULL_TO_CHECK.toPx() }
    val atEnd by rememberUpdatedState(state.atEnd)
    val pastEnd = remember(listState, pullDistance) {
        object : NestedScrollConnection {
            var pulled = 0f
            var asked = false

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0 && atEnd && !listState.canScrollForward) {
                    pulled -= available.y
                    if (!asked && pulled >= pullDistance) {
                        asked = true
                        action(ThreadAction.CheckNew)
                    }
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                pulled = 0f
                asked = false
                return Velocity.Zero
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(state, saved, extras.showBack, onAppearance = { appearanceSheet = true }, onAction) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(if (replyBar != null) Modifier.onTap { action(ThreadAction.CloseReply) } else Modifier),
            ) {
                when {
                    state.loggedOut -> PageMessage("未登录", "登录后查看帖子", PageAction("登录") { onAction(ThreadAction.Login) }, Modifier.fillMaxSize())
                    state.posts.isEmpty() && state.down != null -> ForumDownMessage(
                        state.down,
                        onRetry = { onAction(ThreadAction.Retry) },
                        onClearAndRetry = { onAction(ThreadAction.ClearCacheAndRetry) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    state.posts.isEmpty() && state.error != null ->
                        PageMessage("加载失败", state.error, PageAction("重试") { onAction(ThreadAction.Retry) }, Modifier.fillMaxSize())
                    state.posts.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
                    else -> Column(Modifier.fillMaxSize()) {
                        // Without a network, over the posts wherever the reader is in them.
                        state.offline?.let { loadedAt ->
                            OfflineBanner(
                                loadedAt,
                                onRetry = { onAction(ThreadAction.Refresh) },
                                Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
                            )
                        }
                        Box(
                            Modifier
                                .weight(1f)
                                .nestedScroll(fold),
                        ) { Posts(state, rows, extras, listState, atTop, pastEnd, onAction) }
                    }
                }
                if ((state.loading || state.previous == PageLoad.Loading) && state.posts.isNotEmpty()) {
                    LoadingIndicator(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    )
                }
                if (replyBar == null) card?.invoke(this)
                if (state.lastPage > 0 && !tabletop && replyBar == null && card == null) {
                    // The page button and the 最早 | 最新 group fold away while the reader scrolls down; the reply button stays.
                    FloatingRow(
                        expanded = expanded,
                        page = {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shadowElevation = FLOATING_ELEVATION,
                            ) {
                                PositionCapsule(
                                    position ?: Position(state.page, null),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    contentPadding = PaddingValues(start = 14.dp, end = 16.dp),
                                    modifier = Modifier.height(48.dp),
                                ) { jumpSheet = true }
                            }
                        },
                        group = { iconOnly ->
                            EndsGroup(
                                iconOnly = iconOnly,
                                onEarliest = { onAction(ThreadAction.GoTo(1)) },
                                onLatest = if (atLatest) null else ({ onAction(ThreadAction.Latest) }),
                            )
                        },
                        reply = {
                            val draft = state.draft
                            if (draft != null) {
                                // An unsent reply: the button goes on with it, to the floor it was for.
                                val description = "继续写草稿：" + draftTarget(draft)
                                ExtendedFloatingActionButton(
                                    onClick = { onAction(ThreadAction.ContinueDraft) },
                                    icon = { Icon(painterResource(R.drawable.ic_edit_note), contentDescription = null) },
                                    text = { Text("继续写草稿") },
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.semantics { contentDescription = description },
                                )
                            } else {
                                FloatingActionButton(onClick = { onAction(ThreadAction.Reply) }) {
                                    Icon(painterResource(R.drawable.ic_reply), contentDescription = "回复")
                                }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    )
                }
            }
            replyBar?.invoke()
            if (tabletop) {
                ReadingControls(
                    state, position ?: Position(state.page, null), extras.appearance, atLatest, onJump = { jumpSheet = true }, onAction,
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
    state.warnings?.let { warnings ->
        AlertDialog(
            onDismissRequest = { onAction(ThreadAction.CloseWarnings) },
            title = { Text(warnings.title) },
            text = { Text(warnings.text) },
            confirmButton = { TextButton(onClick = { onAction(ThreadAction.CloseWarnings) }) { Text("关闭") } },
        )
    }
    if (appearanceSheet) {
        AppearanceSheet(
            extras.appearance,
            onChange = { onAction(ThreadAction.ChangeAppearance(it)) },
            onDismiss = { appearanceSheet = false },
        )
    }
    state.peek?.let { peek -> QuotePeekSheet(peek, canReply = peek.tid == state.tid, state.blocked, state.foldBlocked, quoteFold(state), extras, onAction) }
    if (jumpSheet) {
        JumpSheet((position ?: Position(state.page, null)).page, state.lastPage, onDismiss = { jumpSheet = false }, onAction)
    }
}

/** What an unsent reply was for: 回复楼主, or the floor it replies to or quotes, as 回复 #52. */
private fun draftTarget(draft: Draft): String = when (draft.mode) {
    PostHelper.MODE_REPLY_POST -> "回复 #${draft.floor}"
    PostHelper.MODE_QUOTE_POST -> "引用 #${draft.floor}"
    else -> "回复楼主"
}

/**
 * A tap, but not a drag, anywhere on this goes to [onTap] instead of what was tapped; drags and scrolls go on as
 * before.
 */
private fun Modifier.onTap(onTap: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var moved = false
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
            if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
            if (!change.pressed) {
                if (!moved) {
                    change.consume()
                    onTap()
                }
                break
            }
        }
    }
}

/** Where the reader is: the page and floor of the post at the top of the screen; no floor before a post shows. */
private data class Position(val page: Int, val floor: Int?)

/** A row of the thread's list. */
private sealed interface ThreadItem {
    val key: Any
    val type: String

    /** The forum chip and the title, above the posts. */
    data object Title : ThreadItem {
        override val key get() = "title"
        override val type get() = "title"
    }

    /** Where page [page] starts. */
    data class PageStart(val page: Int) : ThreadItem {
        override val key get() = "page $page"
        override val type get() = PAGE_START
    }

    /** Where what the reader hasn't seen starts, between two posts. */
    data object Unread : ThreadItem {
        override val key get() = "unread"
        override val type get() = "unread"
    }

    /** A post of page [page], the [first] or the [last] of it in the list. */
    data class PostItem(val post: Post, val page: Int, val first: Boolean, val last: Boolean) : ThreadItem {
        override val key get() = post.pid
        override val type get() = POST
    }

    /** After the thread's last post: it is the latest, and the reader can check for new replies. */
    data object End : ThreadItem {
        override val key get() = "end"
        override val type get() = "end"
    }

    /** Loading the page [before] the loaded ones, or the one after them. */
    data class Edge(val before: Boolean, val load: PageLoad) : ThreadItem {
        override val key get() = if (before) "previous" else "next"
        override val type get() = "edge"
    }
}

private const val PAGE_START = "page start"
private const val POST = "post"

/** The rows that stay where they are on the screen when a page is added above them. */
private val ANCHORS = setOf(PAGE_START, POST)

/**
 * The title, then each loaded page's posts after a divider with its number; page 1 has the title instead. Before the
 * pages, why the page before them failed, and after them, the page after them loading or why it failed. The page
 * before them loading shows above the list, so the rows don't move. After the thread's last page, that it is the
 * latest, with 检查. Between the posts, the unread divider goes before
 * the first post after [ThreadScreenViewModel.UiState.seenFloor], once a post at or before that floor is loaded.
 * Blacklisted users' posts are left out when they don't fold.
 */
private fun threadRows(state: ThreadScreenViewModel.UiState): List<ThreadItem> = buildList {
    add(ThreadItem.Title)
    if (state.previous is PageLoad.Failed) add(ThreadItem.Edge(before = true, state.previous))
    var before: Int? = null // The floor of the post before.
    for (page in state.pages) {
        if (page.page > 1) add(ThreadItem.PageStart(page.page))
        val posts = if (state.foldBlocked) page.posts else page.posts.filterNot { it.author in state.blocked }
        posts.forEachIndexed { i, post ->
            val seen = state.seenFloor
            if (seen != null && before != null && before <= seen && post.floor > seen) add(ThreadItem.Unread)
            before = post.floor
            add(ThreadItem.PostItem(post, page.page, i == 0, i == posts.lastIndex))
        }
    }
    if (state.next != PageLoad.Idle) add(ThreadItem.Edge(before = false, state.next))
    if (state.atEnd) add(ThreadItem.End)
}

@Composable
private fun TopBar(
    state: ThreadScreenViewModel.UiState,
    saved: SavedState,
    showBack: Boolean,
    onAppearance: () -> Unit,
    onAction: (ThreadAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .height(64.dp)
            .padding(start = 12.dp, end = 8.dp),
    ) {
        if (showBack) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
                IconButton(onClick = { onAction(ThreadAction.Back) }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
            Row {
                IconToggleButton(checked = state.authorOnly != null, onCheckedChange = { onAction(ThreadAction.AuthorOnly) }) {
                    Icon(painterResource(R.drawable.ic_person), contentDescription = "只看楼主")
                }
                IconButton(onClick = { onAction(ThreadAction.Share) }) {
                    Icon(painterResource(R.drawable.ic_share), contentDescription = "分享")
                }
                ThreadMenu(saved, onAppearance, onAction)
            }
        }
    }
}

@Composable
private fun Posts(
    state: ThreadScreenViewModel.UiState,
    rows: List<ThreadItem>,
    extras: ThreadScreenExtras,
    listState: androidx.compose.foundation.lazy.LazyListState,
    atTop: NestedScrollConnection,
    pastEnd: NestedScrollConnection,
    onAction: (ThreadAction) -> Unit,
) {
    // The list keeps the post at the top of the screen where it is by its key, whatever the posts above it do. A
    // picture in that post, above the screen, would still move what the reader sees: the list moves back by as much.
    val listTop = remember { object { var y = 0f } }
    // While a drag or a fling scrolls, a picture can change height as the list measures for that scroll, where the
    // list can't scroll again: then the move back waits for the next frame, with the others of that frame.
    val laterMoves = remember(listState) { Channel<Int>(Channel.UNLIMITED) }
    val pictures = remember(listState) {
        PictureAnchor { top, delta ->
            when {
                top >= listTop.y -> Unit
                listState.isScrollInProgress -> laterMoves.trySend(delta)
                else -> listState.dispatchRawDelta(delta.toFloat())
            }
        }
    }
    LaunchedEffect(listState) {
        for (delta in laterMoves) {
            withFrameNanos {}
            var total = delta
            while (true) total += laterMoves.tryReceive().getOrNull() ?: break
            listState.dispatchRawDelta(total.toFloat())
        }
    }
    val postColumn = remember { PostColumn() }
    // Blacklisted users' posts the reader opened.
    var opened by rememberSaveable { mutableStateOf(listOf<String>()) }
    val foldQuote = quoteFold(state)
    LazyColumn(
        state = listState,
        // Room at the end for the toolbar, so it never covers the last post.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 120.dp),
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { listTop.y = it.positionInRoot().y }
            .nestedScroll(atTop)
            .nestedScroll(pastEnd),
    ) {
        items(rows, key = { it.key }, contentType = { it.type }) { row ->
            when (row) {
                ThreadItem.Title -> Header(state, extras)
                is ThreadItem.PageStart -> PageDivider(row.page)
                ThreadItem.Unread -> UnreadDivider()
                is ThreadItem.Edge -> EdgeRow(row.load) { onAction(if (row.before) ThreadAction.RetryPrevious else ThreadAction.RetryNext) }
                ThreadItem.End -> EndRow(state.checked, state.checking) { onAction(ThreadAction.CheckNew) }
                is ThreadItem.PostItem -> {
                    val post = row.post
                    val top = if (row.first) 24.dp else 6.dp
                    val bottom = if (row.last) 24.dp else 6.dp
                    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
                    val modifier = Modifier.padding(bottom = if (row.last) 0.dp else 2.dp)
                    val blocked = post.author in state.blocked
                    if (blocked && post.pid !in opened) {
                        FoldedPost(post.floor, shape, modifier) { opened = opened + post.pid }
                    } else {
                        CompositionLocalProvider(LocalPictureAnchor provides pictures, LocalPostColumn provides postColumn) {
                            PostCard(
                                post,
                                // Among one other author's posts, the first is theirs, not the starter's.
                                starter = post.uid == extras.starterUid ||
                                    (state.authorOnlyName == null && row.page == 1 && row.first && post.floor == 1),
                                draft = post.pid == state.draftPid,
                                markedQuote = state.peek?.takeIf { it.from == post.pid }?.fromQuote,
                                extras,
                                shape,
                                onAction,
                                modifier,
                                foldQuote = foldQuote,
                                onFold = if (blocked) ({ opened = opened - post.pid }) else null,
                                pollVote = state.pollVote,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A thin divider where page [page] starts. */
@Composable
private fun PageDivider(page: Int) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 16.dp),
    ) {
        HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
        Text(
            "第 $page 页",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.weight(1f), color = colors.outlineVariant)
    }
}

/** A thin divider in the theme's colour where what the reader hasn't seen starts. */
@Composable
private fun UnreadDivider() {
    val color = MaterialTheme.colorScheme.primary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {},
    ) {
        HorizontalDivider(Modifier.weight(1f), color = color)
        Text(
            "以下未读",
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        HorizontalDivider(Modifier.weight(1f), color = color)
    }
}

/** The page beside the loaded ones: loading, or why it failed, with 重试. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EdgeRow(load: PageLoad, onRetry: () -> Unit) {
    when (load) {
        PageLoad.Idle -> Unit
        PageLoad.Loading -> Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp),
            Alignment.Center,
        ) { LoadingIndicator() }
        is PageLoad.Failed -> Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 16.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("加载失败", style = MaterialTheme.typography.titleSmall)
                Text(load.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onRetry) { Text("重试") }
        }
    }
}

/**
 * The end of the thread, in one row: what the forum said when it was last asked, and 检查, or 重试 after a check that
 * failed; while it is asked, a small progress indicator instead.
 */
@Composable
private fun EndRow(checked: ThreadScreenViewModel.Check?, checking: Boolean, onCheck: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 8.dp, top = 16.dp),
    ) {
        val said = when {
            checking -> "正在检查…"
            checked == null -> "没有新回复"
            checked.offline -> "没查到，没有网络 · " + checkedTime(checked.time)
            checked.failed -> "没查到，网络出错 · " + checkedTime(checked.time)
            checked.added > 0 -> "新增 ${checked.added} 条 · " + checkedTime(checked.time) + " 检查过"
            else -> "没有新回复 · " + checkedTime(checked.time) + " 检查过"
        }
        Text(said, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
        if (checking) {
            Box(Modifier.size(48.dp), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        } else {
            TextButton(onClick = onCheck, contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) {
                Icon(
                    painterResource(R.drawable.ic_refresh),
                    contentDescription = null,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(18.dp),
                )
                Text(if (checked?.failed == true) "重试" else "检查")
            }
        }
    }
}

/** When the forum was last asked: its time today, as 11:32, or its date too on another day. */
internal fun checkedTime(time: Long, now: Long = System.currentTimeMillis()): String {
    val day = SimpleDateFormat("yyyyMMdd", Locale.US)
    val today = day.format(Date(time)) == day.format(Date(now))
    return SimpleDateFormat(if (today) "HH:mm" else "M-d HH:mm", Locale.US).format(Date(time))
}

/** How far the reader pulls on past the end of the thread to check for new replies. */
private val PULL_TO_CHECK = 64.dp

@Composable
private fun Header(state: ThreadScreenViewModel.UiState, extras: ThreadScreenExtras) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (extras.forumName.isNotEmpty()) {
            Text(
                extras.forumName,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSecondaryContainer,
                modifier = Modifier
                    .background(colors.secondaryContainer, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Text(state.title, style = MaterialTheme.typography.headlineMediumEmphasized)
        if (state.authorOnly != null) {
            val name = state.authorOnlyName?.takeIf { state.authorOnly != extras.starterUid }
            Text(if (name == null) "只看楼主" else "只看 $name", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
        }
    }
}

/**
 * What a quote of a blacklisted user's post says while it is folded, with the floor it quotes if that is loaded; null
 * for any other quote, or when their posts don't fold.
 */
private fun quoteFold(state: ThreadScreenViewModel.UiState) = { quote: Part.Quote ->
    val author = quote.authorAndTime.substringBefore(" 发表于").trim()
    if (!state.foldBlocked || author !in state.blocked) null
    else state.posts.firstOrNull { it.pid == quote.pid }?.let { "#${it.floor} · 已屏蔽的用户" } ?: "已屏蔽的用户"
}

/** A blacklisted user's post, folded to one row: its floor, and 展开, which opens it ([onOpen]). */
@Composable
private fun FoldedPost(floor: Int, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier = Modifier, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = colors.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "展开", onClick = onOpen),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_block), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(
                "#$floor · 已屏蔽的用户",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("展开", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A post: who wrote it, when and on which floor, then its content. */
@Composable
private fun PostCard(
    post: Post,
    starter: Boolean,
    /** The user's unsent reply is to this post: it is tagged 草稿. */
    draft: Boolean,
    /** The post whose quote in this post shows over the thread, so the quote is marked; null if none. */
    markedQuote: String?,
    extras: ThreadScreenExtras,
    shape: androidx.compose.ui.graphics.Shape,
    onAction: (ThreadAction) -> Unit,
    modifier: Modifier = Modifier,
    /** What a folded quote of a blacklisted user's post says, or null for a quote that shows. */
    foldQuote: (Part.Quote) -> String? = { null },
    /** For a blacklisted user's opened post: folds it again. It shows a shade darker, with 收起 and 移出黑名单. */
    onFold: (() -> Unit)? = null,
    /** The places, from 0, of the options of the post's poll the account voted for in this app. */
    pollVote: List<Int> = emptyList(),
) {
    val colors = MaterialTheme.colorScheme
    var showActions by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    // A long press on a post offers what can be done with it.
    Surface(
        shape = shape,
        color = if (onFold != null) colors.surfaceContainerLow else colors.surfaceContainerLowest,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showActions = true
                })
            }
            .semantics {
                onLongClick(label = "帖子操作") {
                    showActions = true
                    true
                }
            },
    ) {
        // An opened post's buttons end it, with their own room below.
        val bottom = if (onFold != null) 6.dp else 18.dp
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(
                    post.uid, post.author, 40.dp, extras.avatars,
                    modifier = Modifier.clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                )
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(post.author, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
                        if (starter) {
                            Text(
                                "楼主",
                                fontSize = 11.sp,
                                fontWeight = FontWeight(650),
                                color = colors.onTertiaryContainer,
                                modifier = Modifier
                                    .background(colors.tertiaryContainer, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(postTime(post.time), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (onFold != null) {
                    Text(
                        "已屏蔽",
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = 6.dp)
                            .background(colors.surfaceContainerHigh, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (draft) {
                    Text(
                        "草稿",
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        color = colors.onTertiaryContainer,
                        modifier = Modifier
                            // Closer to the floor than the row's spacing, as one group with it.
                            .offset(x = 6.dp)
                            .background(colors.tertiaryContainer, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                // A warned post's floor shows in the error colours, and opens the warnings.
                Text(
                    "#${post.floor}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (post.warned) colors.onErrorContainer else colors.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (post.warned) colors.errorContainer else colors.surfaceContainerLow)
                        .then(
                            if (post.warned) {
                                Modifier
                                    .semantics { stateDescription = "已被警告" }
                                    .clickable(onClickLabel = "查看警告") { onAction(ThreadAction.Warnings(post.uid)) }
                            } else Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            PostBody(post.parts, extras.postStyle, markedQuote, foldQuote = foldQuote) { tap ->
                onAction(if (tap is PostTap.Quote) ThreadAction.PeekQuote(tap.pid, tap.tid, from = post.pid) else ThreadAction.Tap(tap))
            }
            post.poll?.let { poll -> PollView(poll, pollVote) { onAction(ThreadAction.Vote(it)) } }
            post.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            if (onFold != null) {
                // Text buttons in line with the post's words.
                Row(Modifier.offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onFold) { Text("收起") }
                    TextButton(onClick = { onAction(ThreadAction.Unblock(post)) }) { Text("移出黑名单") }
                }
            }
        }
    }
    if (showActions) {
        val own = (extras.ownUid.isNotEmpty() && post.uid == extras.ownUid) ||
            (extras.ownName.isNotEmpty() && post.author.equals(extras.ownName, ignoreCase = true))
        PostActions(
            post, own,
            onDismiss = { showActions = false },
            onDelete = { confirmDelete = true },
            onSelect = { selecting = true },
            onAction = onAction,
        )
    }
    // 文字选择: any part of the post's words can be selected and copied.
    if (selecting) {
        AlertDialog(
            onDismissRequest = { selecting = false },
            title = { Text("选择文字") },
            text = {
                SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                    Text(postText(post.parts), style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { TextButton(onClick = { selecting = false }) { Text("关闭") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除本帖？") },
            text = { Text("确认删除发表的内容吗？\n\n注意：此操作不可恢复。\n\n如帖子可以删除，则进行删除，否则清空帖子内容以及图片和附件。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onAction(ThreadAction.Delete(post)) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

/** The forum's "发表于 2026-12-4 08:29", as short as the thread list's times: "今天 08:29". */
internal fun postTime(time: String): String = Utils.shortyTime(time.removePrefix("发表于").trim())

/** 更多 on the thread: the thread's other actions. */

@Composable
private fun ThreadMenu(saved: SavedState, onAppearance: () -> Unit, onAction: (ThreadAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val choose = { action: ThreadAction ->
        open = false
        onAction(action)
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("刷新") }, onClick = { choose(ThreadAction.Refresh) })
            DropdownMenuItem(
                text = { Text(if (saved.favorite) "取消收藏" else "添加收藏") },
                onClick = { choose(ThreadAction.ToggleFavorite) },
            )
            DropdownMenuItem(
                text = { Text(if (saved.attention) "取消关注" else "添加关注") },
                onClick = { choose(ThreadAction.ToggleAttention) },
            )
            DropdownMenuItem(text = { Text("浏览器打开") }, onClick = { choose(ThreadAction.OpenInBrowser) })
            DropdownMenuItem(text = { Text("复制帖子地址") }, onClick = { choose(ThreadAction.CopyAddress) })
            DropdownMenuItem(
                text = { Text("外观与字号") },
                onClick = {
                    open = false
                    onAppearance()
                },
            )
        }
    }
}

/**
 * A post's actions: reply to it, quote, show only its author's posts, share or copy it; other users can be blocked and
 * their posts reported, below a line, and the user's own posts can be edited and deleted ([onDelete] asks first).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PostActions(
    post: Post,
    own: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
    onAction: (ThreadAction) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(false) }
    // The sheet slides away before what was chosen happens, once: a second tap while it slides away does nothing.
    val choose = { then: () -> Unit ->
        if (!chosen) {
            chosen = true
            scope.launch { sheet.hide() }.invokeOnCompletion {
                onDismiss()
                then()
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(
                "#${post.floor} · ${post.author}",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            @Composable
            fun item(icon: Int, label: String, note: String? = null, color: Color = Color.Unspecified, then: () -> Unit) {
                ListItem(
                    headlineContent = { Text(label) },
                    supportingContent = note?.let { { Text(it) } },
                    leadingContent = { Icon(painterResource(icon), contentDescription = null) },
                    colors = ListItemDefaults.colors(
                        containerColor = Color.Transparent,
                        headlineColor = color.takeOrElse { MaterialTheme.colorScheme.onSurface },
                        leadingIconColor = color.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                    ),
                    modifier = Modifier
                        .clickable { choose(then) }
                        .padding(horizontal = 8.dp),
                )
            }
            item(R.drawable.ic_reply, "回复") { onAction(ThreadAction.ReplyTo(post)) }
            item(R.drawable.ic_format_quote, "引用") { onAction(ThreadAction.Quote(post)) }
            item(R.drawable.ic_person, "只看 ${post.author}", "只显示这位作者在这个帖子里的回复") { onAction(ThreadAction.ShowOnly(post)) }
            item(R.drawable.ic_share, "分享") { onAction(ThreadAction.SharePost(post)) }
            item(R.drawable.ic_content_copy, "复制文字") { onAction(ThreadAction.Copy(post)) }
            item(R.drawable.ic_select_all, "选择文字", then = onSelect)
            if (!own) {
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                val error = MaterialTheme.colorScheme.error
                item(R.drawable.ic_block, "屏蔽 ${post.author}", "加入黑名单，之后可以在黑名单里移出", error) { onAction(ThreadAction.Block(post)) }
                item(R.drawable.ic_flag, "举报") { onAction(ThreadAction.Report(post)) }
            }
            if (own) {
                item(R.drawable.ic_edit, "编辑") { onAction(ThreadAction.Edit(post)) }
                item(R.drawable.ic_delete, "快速删除", then = onDelete)
            }
        }
    }
}

/**
 * Below the fold of a half-folded phone, as the design's tabletop layout: where the reader is, which opens 跳转, and
 * 最新; 只看楼主, 字体大小, and replying. The design's 倒序浏览 waits until the app can show a thread newest
 * first.
 */
@Composable
private fun ReadingControls(
    state: ThreadScreenViewModel.UiState,
    position: Position,
    appearance: Appearance,
    /** The thread's last post is in view, so there is no 最新. */
    atLatest: Boolean,
    onJump: () -> Unit,
    onAction: (ThreadAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    // A shade above the page, so the controls read as a panel of their own.
    Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = modifier.padding(top = 12.dp),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (state.lastPage > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHighest) { PositionCapsule(position, onClick = onJump) }
                    Spacer(Modifier.weight(1f))
                    EndsGroup(
                        iconOnly = false,
                        onEarliest = { onAction(ThreadAction.GoTo(1)) },
                        onLatest = if (atLatest) null else ({ onAction(ThreadAction.Latest) }),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = state.authorOnly != null,
                    onClick = { onAction(ThreadAction.AuthorOnly) },
                    label = { Text("只看楼主") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
                Spacer(Modifier.weight(1f))
                // 字体大小 a step at a time from the size the text has now; 默认 follows the system.
                val follow = appearance.fontScale == TextScale.FOLLOW_SYSTEM
                val size = if (follow) TextScale.systemPercent() else appearance.fontScale
                val change = { percent: Int -> onAction(ThreadAction.ChangeAppearance(appearance.copy(fontScale = percent))) }
                SingleChoiceSegmentedButtonRow(Modifier.semantics { contentDescription = "字体大小" }) {
                    SegmentedButton(
                        selected = false,
                        enabled = size > TextScale.MIN_PERCENT,
                        onClick = { change((size - FONT_STEP).coerceAtLeast(TextScale.MIN_PERCENT)) },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "减小字体" },
                    ) { Text("A−") }
                    SegmentedButton(
                        selected = follow,
                        onClick = { change(TextScale.FOLLOW_SYSTEM) },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        icon = {},
                    ) { Text("默认") }
                    SegmentedButton(
                        selected = false,
                        enabled = size < TextScale.MAX_PERCENT,
                        onClick = { change((size + FONT_STEP).coerceAtMost(TextScale.MAX_PERCENT)) },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "增大字体" },
                    ) { Text("A+") }
                }
            }
            // Half-folded, replying opens the editor below the hinge.
            Surface(
                onClick = { onAction(ThreadAction.Reply) },
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text("写回复…", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_reply), contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** How much A− and A+ change 字体大小, in percent. */
private const val FONT_STEP = 10

/** Where the reader is, as 第 3 页 · #52; it opens 跳转. */
@Composable
private fun PositionCapsule(
    position: Position,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    onClick: () -> Unit,
) {
    val floor = position.floor
    TextButton(
        onClick = onClick,
        colors = if (color.isSpecified) ButtonDefaults.textButtonColors(contentColor = color) else ButtonDefaults.textButtonColors(),
        contentPadding = contentPadding,
        modifier = modifier.semantics {
            contentDescription = "第 ${position.page} 页" + (if (floor != null) "，第 $floor 楼" else "") + "，跳转"
        },
    ) { Text("第 ${position.page} 页" + (if (floor != null) " · #$floor" else ""), fontWeight = FontWeight(650), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
}

/**
 * The floating row: the page button at the left, the reply button at the right, and 最早 | 最新 beside the reply
 * button. The reply button always keeps its size. When the labels don't fit, 最早 and 最新 are icons only; when the
 * page button still doesn't fit, its text is cut short. What fits is measured, not guessed from the window width. The
 * page button and the group show only while [expanded].
 */
@Composable
internal fun FloatingRow(
    expanded: Boolean,
    page: @Composable () -> Unit,
    group: @Composable (iconOnly: Boolean) -> Unit,
    reply: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Whether the group showed icons only when the row was last measured open.
    val shown = remember { object { var iconOnly: Boolean? = null } }
    SubcomposeLayout(modifier) { constraints ->
        val gap = 8.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val fab = subcompose("reply", reply).map { it.measure(loose) }
        val replyWidth = fab.maxOfOrNull { it.width } ?: 0
        val room = (constraints.maxWidth - replyWidth).coerceAtLeast(0)
        // Each placeable is zero wide once folded away; a gap goes with each shown one.
        fun used(vararg widths: Int) = widths.filter { it > 0 }.sumOf { it + gap }
        // Folding away, the group stays as it was shown, so the copies that measure it aren't composed while folded.
        val iconOnly = shown.iconOnly.takeUnless { expanded } ?: run {
            // The group with labels and the page button are composed once more to measure them as they come, and never
            // placed: no semantics of their own.
            val withLabels = subcompose("labels") { Box(Modifier.clearAndSetSemantics {}) { group(false) } }.map { it.measure(loose) }
            val natural = subcompose("natural") { Box(Modifier.clearAndSetSemantics {}) { page() } }.map { it.measure(loose) }
            val labelsWidth = withLabels.maxOfOrNull { it.width } ?: 0
            val pageWidth = natural.maxOfOrNull { it.width } ?: 0
            (used(labelsWidth, pageWidth) > room).also { shown.iconOnly = it }
        }
        val groups = subcompose("group") { Visible(expanded) { group(iconOnly) } }.map { it.measure(loose) }
        val groupWidth = groups.maxOfOrNull { it.width } ?: 0
        val pageWidthMax = (room - used(groupWidth) - gap).coerceAtLeast(0)
        val pages = subcompose("page") { Visible(expanded) { page() } }.map { it.measure(Constraints(maxWidth = pageWidthMax)) }
        val height = (fab + groups + pages).maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            pages.forEach { it.placeRelative(0, (height - it.height) / 2) }
            fab.forEach { it.placeRelative(constraints.maxWidth - it.width, (height - it.height) / 2) }
            groups.forEach { it.placeRelative(constraints.maxWidth - replyWidth - gap - it.width, (height - it.height) / 2) }
        }
    }
}

/** [content] while [visible], faded and slid in and out. */
@Composable
private fun Visible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
        content()
    }
}

/** How far the list scrolls one way before the toolbar folds or opens, in pixels. */
private const val FOLD_DISTANCE = 24f

/** The shadow of the floating buttons. */
private val FLOATING_ELEVATION = 6.dp

/** 最早 | 最新: to floor #1 and to the thread's last post, as one white capsule; only 最早 without [onLatest]. */
@Composable
private fun EndsGroup(iconOnly: Boolean, onEarliest: () -> Unit, onLatest: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.surfaceContainerLowest, shadowElevation = FLOATING_ELEVATION) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            EndsButton("最早", R.drawable.ic_first_page, "跳到第一楼", iconOnly, onEarliest)
            if (onLatest != null) {
                VerticalDivider(Modifier.height(20.dp), color = colors.outlineVariant)
                EndsButton("最新", R.drawable.ic_last_page, "跳到最新回复", iconOnly, onLatest)
            }
        }
    }
}

@Composable
private fun EndsButton(label: String, icon: Int, description: String, iconOnly: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = if (iconOnly) PaddingValues(horizontal = 11.dp) else PaddingValues(start = 6.dp, end = 10.dp),
        modifier = Modifier
            .defaultMinSize(minWidth = if (iconOnly) 40.dp else Dp.Unspecified)
            .height(40.dp)
            .semantics { contentDescription = description },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier
                .padding(end = if (iconOnly) 0.dp else 4.dp)
                .size(18.dp),
        )
        if (!iconOnly) Text(label, fontWeight = FontWeight(650), maxLines = 1, softWrap = false)
    }
}

/** At most this many pages are offered as their numbers; more are a slider. */
private const val PAGE_NUMBERS = 20

/** The most pages the 跳转 slider marks each of with a tick; beyond, it slides smoothly and rounds to a page. */
private const val SLIDER_TICKS = 50

/**
 * 跳转: a page, from its number or, for many pages, a slider; a floor typed in; the first page or the latest reply.
 * [page] is the reader's.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun JumpSheet(page: Int, lastPage: Int, onDismiss: () -> Unit, onAction: (ThreadAction) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(false) }
    // The sheet slides away before the jump, once: a second tap while it slides away does nothing.
    val choose = { action: ThreadAction ->
        if (!chosen) {
            chosen = true
            scope.launch { sheet.hide() }.invokeOnCompletion {
                onDismiss()
                onAction(action)
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        // Scrolls when the keyboard, which the sheet stays above, leaves too little room, as in landscape.
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("跳转", style = MaterialTheme.typography.titleLargeEmphasized)
            if (lastPage <= PAGE_NUMBERS) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (number in 1..lastPage) {
                        val button = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = "第 $number 页"
                                selected = number == page
                            }
                        if (number == page) {
                            Button(onClick = { choose(ThreadAction.GoTo(number)) }, contentPadding = PaddingValues(0.dp), modifier = button) {
                                Text("$number")
                            }
                        } else {
                            OutlinedButton(onClick = { choose(ThreadAction.GoTo(number)) }, contentPadding = PaddingValues(0.dp), modifier = button) {
                                Text("$number")
                            }
                        }
                    }
                }
            } else {
                var value by remember { mutableFloatStateOf(page.toFloat()) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("第 ${value.roundToInt()} 页，共 $lastPage 页", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = value,
                        onValueChange = { value = it },
                        valueRange = 1f..lastPage.toFloat(),
                        // Each page a step while the steps' ticks are far enough apart to see.
                        steps = if (lastPage <= SLIDER_TICKS) lastPage - 2 else 0,
                        onValueChangeFinished = { choose(ThreadAction.GoTo(value.roundToInt())) },
                    )
                }
            }
            FloorField { choose(ThreadAction.GoToFloor(it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { choose(ThreadAction.GoTo(1)) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "跳到第一楼" },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_first_page),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp),
                    )
                    Text("最早")
                }
                Button(
                    onClick = { choose(ThreadAction.Latest) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "跳到最新回复" },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_last_page),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp),
                    )
                    Text("最新")
                }
            }
        }
    }
}

/** A floor number to go to. */
@Composable
private fun FloorField(onGo: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val floor = text.toIntOrNull()?.takeIf { it >= 1 }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { new -> text = new.filter(Char::isDigit).take(7) },
            label = { Text("楼层") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { floor?.let(onGo) }),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { floor?.let(onGo) }, enabled = floor != null) { Text("跳到楼层") }
    }
}
