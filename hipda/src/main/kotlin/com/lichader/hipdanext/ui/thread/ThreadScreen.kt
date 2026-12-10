package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.main.AppearanceSheet
import com.lichader.hipdanext.ui.widget.ForumDownMessage
import com.lichader.hipdanext.ui.widget.OfflineBanner
import com.lichader.hipdanext.ui.widget.PageAction
import com.lichader.hipdanext.ui.widget.PageMessage
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.PageLoad
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.ScrollTarget
import kotlin.math.sign
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull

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
