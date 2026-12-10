package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.PageLoad
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.channels.Channel

/** Where the reader is: the page and floor of the post at the top of the screen; no floor before a post shows. */
internal data class Position(val page: Int, val floor: Int?)

/** A row of the thread's list. */
internal sealed interface ThreadItem {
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
internal val ANCHORS = setOf(PAGE_START, POST)

/**
 * The title, then each loaded page's posts after a divider with its number; page 1 has the title instead. Before the
 * pages, why the page before them failed, and after them, the page after them loading or why it failed. The page
 * before them loading shows above the list, so the rows don't move. After the thread's last page, that it is the
 * latest, with 检查. Between the posts, the unread divider goes before
 * the first post after [ThreadScreenViewModel.UiState.seenFloor], once a post at or before that floor is loaded.
 * Blacklisted users' posts are left out when they don't fold.
 */
internal fun threadRows(state: ThreadScreenViewModel.UiState): List<ThreadItem> = buildList {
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
internal fun Posts(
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
internal val PULL_TO_CHECK = 64.dp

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
internal fun quoteFold(state: ThreadScreenViewModel.UiState) = { quote: Part.Quote ->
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
