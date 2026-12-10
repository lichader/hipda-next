package com.lichader.hipdanext.ui.main

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.lists.SimpleListRepository
import com.lichader.hipdanext.forum.lists.Avatar as ItemAvatar
import com.lichader.hipdanext.forum.lists.ListItem as Post
import com.lichader.hipdanext.utils.Utils

/** Threads or posts as the forum's lists give them, as far as they are loaded, and whether more are loading. */
data class PostsList(
    val items: List<Post> = emptyList(),
    val loading: Boolean = false,
    /** Every page is loaded. */
    val complete: Boolean = false,
)

/** The last search the user sent, and its results: [query] is empty until they send one. */
data class SearchResults(
    val query: String = "",
    val fullText: Boolean = false,
    /** All forums, rather than the one shown. */
    val allForums: Boolean = false,
    val list: PostsList = PostsList(),
    /**
     * It came back empty soon after the search before, so the forum may have refused it: the seconds left before it
     * may be sent again, 0 once it may. Null otherwise.
     */
    val wait: Int? = null,
)

/** The two lists of 我的帖子, as the buttons on the page switch them. */
enum class MyPosts(val label: String) { Threads("我的帖子"), Replies("我的回复") }

/** The user a post is from, if the list names one. */
internal val Post.from: String? get() = uid ?: (avatar as? ItemAvatar.OfUser)?.uid

/** The items whose title, author, forum or text has [query] in it, all of them for a blank query. */
internal fun filterPosts(items: List<Post>, query: String): List<Post> {
    val words = query.trim()
    if (words.isEmpty()) return items
    return items.filter { item ->
        listOfNotNull(item.title, item.author, item.forum, item.info).any { it.contains(words, ignoreCase = true) }
    }
}

/**
 * Threads or posts in the list's place, as search results, 今日新帖 or the user's own: [heading], if any, and [header],
 * such as buttons, then the items whose title, author, forum or text has [filter] in it, in the thread list's rows.
 * A tap opens the thread or the post; a long press the thread's last page, as in the forum's list. [onRefresh], if
 * given, reloads when pulled; more pages load near the end, but not while [filter] is on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PostItems(
    state: MainScreenState,
    list: PostsList,
    heading: String?,
    emptyText: String,
    filter: String,
    contentPadding: PaddingValues,
    onOpen: (Post, Boolean) -> Unit,
    onRefresh: (() -> Unit)?,
    onLoadMore: () -> Unit,
    header: @Composable () -> Unit = {},
) {
    val direction = LocalLayoutDirection.current
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(list.loading) { if (!list.loading) pulled = false }
    val shown = remember(list.items, filter) { filterPosts(list.items, filter) }
    val modifier = Modifier
        .fillMaxSize()
        .padding(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
        )
    // Without a refresh, as for search results, pulling does nothing, so it shows nothing either.
    val content: @Composable BoxScope.() -> Unit = {
        LazyColumn(
            state = listState,
            // Room at the end for the navigation bar, so it never covers the last item.
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (heading != null) {
                item(key = "heading") {
                    Text(
                        heading,
                        style = MaterialTheme.typography.displaySmallEmphasized,
                        modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
                    )
                }
            }
            item(key = "header") { header() }
            if (list.items.isEmpty() && list.loading) {
                item(key = "loading") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 64.dp),
                        Alignment.Center,
                    ) { LoadingIndicator() }
                }
                return@LazyColumn
            }
            if (shown.isEmpty() && !list.loading && emptyText.isNotEmpty()) {
                item(key = "empty") {
                    Text(
                        if (list.items.isEmpty()) emptyText else "没有找到符合的帖子",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 16.dp),
                    )
                }
            }
            if (shown.isNotEmpty()) {
                // A full-text search's posts have no thread ID, and a thread may come up more than once.
                segment(null, shown, null, { item, shape, modifier ->
                    val text = remember(item.info) { item.info?.let { Utils.fromHtmlAndStrip(it).toString().trim() }.orEmpty() }
                    CardRow(
                        uid = item.from ?: item.author.orEmpty(),
                        author = item.author,
                        time = Utils.shortyTime(item.time),
                        title = item.title.orEmpty(),
                        shape = shape,
                        avatars = state.avatars,
                        onClick = { onOpen(item, false) },
                        onLongClick = { onOpen(item, true) },
                        longClickLabel = "打开最后一页",
                        modifier = modifier,
                        selected = item.tid != null && item.tid == state.selected,
                        details = if (item.forum.isNullOrBlank() && text.isEmpty()) null else {
                            {
                                item.forum?.takeIf { it.isNotBlank() }?.let { Tag(it) }
                                if (text.isNotEmpty()) {
                                    Text(
                                        text,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                    )
                })
            }
            if (list.loading && list.items.isNotEmpty()) {
                item(key = "loading-more") {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        Alignment.Center,
                    ) { LoadingIndicator() }
                }
            }
        }
    }
    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = pulled,
            onRefresh = {
                pulled = true
                onRefresh()
            },
            modifier = modifier,
            content = content,
        )
    } else {
        Box(modifier, content = content)
    }
    // A filter only narrows what is loaded: no more pages are asked for while it is on.
    LoadMoreNearTheEnd(listState, list.loading, list.items.size, enabled = !list.complete && filter.isBlank(), onLoadMore = onLoadMore)
}

/**
 * How the search looks: in titles or the full text, and in [forum] or in all forums. The choices take effect when the
 * user next sends the search.
 */
@Composable
internal fun SearchOptions(forum: String, fullText: Boolean, allForums: Boolean, onFullText: (Boolean) -> Unit, onAllForums: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(Modifier.weight(1f, fill = false)) {
            ConnectedButtons(listOf("标题", "全文"), if (fullText) 1 else 0) { onFullText(it == 1) }
        }
        FilterChip(
            selected = !allForums,
            onClick = { onAllForums(!allForums) },
            label = { Text("只搜 $forum", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = if (allForums) null else {
                { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp)) }
            },
        )
    }
}

/**
 * In place of 没有找到, when a search came back empty soon after the one before: the forum may have refused it. A ring
 * counts down the [wait] seconds left; then the button sends [query] again, only when tapped.
 */
@Composable
internal fun SearchWaitCard(query: String, wait: Int, onRetry: () -> Unit) {
    val left by animateFloatAsState(
        wait / SimpleListRepository.SEARCH_INTERVAL_SECONDS.toFloat(),
        animationSpec = tween(1000, easing = LinearEasing),
        label = "searchWait",
    )
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
        ) {
            CircularProgressIndicator(
                progress = { left },
                strokeWidth = 4.dp,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                gapSize = 0.dp,
                modifier = Modifier
                    .size(40.dp)
                    .semantics { contentDescription = if (wait > 0) "还要等 $wait 秒" else "可以再搜了" },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "可能搜得太快了",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Text(
                    "论坛没有返回结果，可能是两次搜索隔得太近。" +
                        (if (wait > 0) "$wait 秒后可以再搜“$query”。" else "现在可以再搜“$query”。"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(
                onClick = onRetry,
                enabled = wait == 0,
                modifier = Modifier.semantics {
                    contentDescription = "再搜一次"
                    if (wait > 0) stateDescription = "$wait 秒后可以再搜"
                },
            ) {
                Text(if (wait > 0) "$wait 秒" else "再搜一次")
            }
        }
    }
}
