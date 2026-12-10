package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.ui.widget.ForumDownMessage
import com.lichader.hipdanext.ui.widget.OfflineBanner
import com.lichader.hipdanext.ui.widget.PageAction
import com.lichader.hipdanext.ui.widget.PageMessage
import com.lichader.hipdanext.utils.Utils

/**
 * The forum's name and types, then its threads in segmented lists: sticky threads first, then the latest. The list
 * runs on under the floating navigation bar, which [contentPadding]'s bottom measures.
 */
@Composable
internal fun ThreadList(state: MainScreenState, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    // Pulling shows the indicator until that load ends, or until the list finds no network and loads nothing, as
    // does refreshing the rows saved from last time; loads of later pages show their own at the bottom.
    RefreshFrame(
        state.loading,
        contentPadding,
        onRefresh = { onAction(MainAction.Refresh) },
        refreshing = state.refreshingSaved,
        resetKey = state.offlineTries,
    ) {
        val bar = contentPadding.calculateBottomPadding()
        val down = state.down
        when {
            state.loggedOut -> LoggedOut(bar, onAction)
            down != null -> ForumDown(state, down, bar, onAction)
            else -> Threads(state, bar, onAction)
        }
    }
}

@Composable
private fun Threads(state: MainScreenState, bar: Dp, onAction: (MainAction) -> Unit) {
    val listState = rememberLazyListState()
    val (sticky, latest) = remember(state.threads) { state.threads.partition { it.sticky } }
    // Room at the end for the FAB above the navigation bar too, so neither covers the last thread.
    PageList(listState, bar, endRoom = 96.dp) {
        item(key = "forum") { PageHeading(state.forum.name) }
        if (state.types.isNotEmpty()) {
            item(key = "types") { TypeButtons(state.types, state.typeId) { onAction(MainAction.SelectType(it)) } }
        }
        state.offline?.let { loadedAt ->
            item(key = "offline") {
                OfflineBanner(loadedAt, onRetry = { onAction(MainAction.Refresh) }, Modifier.padding(top = 4.dp))
            }
        }
        if (state.reloading || (state.threads.isEmpty() && state.loading)) {
            loadingItem("reloading")
            return@PageList
        }
        val row = @Composable { thread: ThreadSummary, shape: Shape, modifier: Modifier ->
            ThreadRow(
                thread,
                shape,
                state.avatars,
                visited = thread.tid in state.visited,
                seenReplies = state.seenReplies[thread.tid],
                selected = thread.tid == state.selected,
                onClick = { onAction(MainAction.OpenThread(thread)) },
                onLongClick = { onAction(MainAction.OpenThread(thread, atLastPage = true)) },
                modifier = modifier,
            )
        }
        if (state.showSticky && sticky.isNotEmpty()) {
            segment("置顶", sticky, { it.tid }, row) {
                TextButton(onClick = { onAction(MainAction.ShowSticky(false)) }) { Text("隐藏") }
            }
        }
        if (!state.showSticky) {
            item(key = "show-sticky") {
                TextButton(onClick = { onAction(MainAction.ShowSticky(true)) }) { Text("显示置顶帖") }
            }
        }
        segment("最新", latest, { it.tid }, row) {
            TextButton(onClick = { onAction(MainAction.SortByPostTime(!state.sortByPostTime)) }) {
                Icon(painterResource(R.drawable.ic_sort), contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(if (state.sortByPostTime) "按发表时间" else "按回复时间")
            }
        }
        if (state.loading && !state.refreshingSaved) loadingItem("loading", more = true)
    }

    LoadMoreNearTheEnd(listState, state.loading, state.threads.size) { onAction(MainAction.LoadMore) }
}


/** The forum's thread types as a connected button group. */
@Composable
private fun TypeButtons(types: List<ThreadType>, selected: String, onSelect: (String) -> Unit) {
    ConnectedButtons(types.map { it.name }, types.indexOfFirst { it.id == selected }) { onSelect(types[it].id) }
}


/**
 * A thread: who started it and when, its title, its type and counts. A thread with posts the user hasn't read has a
 * bold title and a dot: one the forum marks as having new posts that the user hasn't opened (the forum's mark means
 * new posts since the user's last visit to the forum, and stays after they read it), or one with more replies than
 * it had when the user last read to its end ([seenReplies]).
 */
@Composable
internal fun ThreadRow(
    thread: ThreadSummary,
    shape: Shape,
    avatars: AvatarSource?,
    visited: Boolean,
    seenReplies: Int?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val replies = thread.replyCount.toIntOrNull()
    val unread = (thread.isNew && !visited) || (seenReplies != null && replies != null && replies > seenReplies)
    CardRow(
        uid = thread.authorId,
        author = thread.author,
        time = Utils.shortyTime(thread.timeCreate),
        title = thread.title,
        shape = shape,
        avatars = avatars,
        onClick = onClick,
        onLongClick = onLongClick,
        longClickLabel = "打开最后一页",
        modifier = modifier,
        titleColor = thread.titleColor?.let(::parseColor),
        unread = "有新回复".takeIf { unread },
        visited = visited,
        selected = selected,
    ) {
        thread.type?.takeIf { it.isNotBlank() }?.let { Tag(it) }
        when {
            thread.poll -> SmallIcon(R.drawable.outline_poll_24, "投票")
            thread.withPictures -> SmallIcon(R.drawable.outline_image_24, "含图片")
        }
        // Replies since the user last read the thread, from 浏览记录, so they can tell which are worth a look.
        val newReplies = if (seenReplies != null && replies != null) replies - seenReplies else 0
        Text(
            buildAnnotatedString {
                append("${Utils.toCountText(thread.replyCount)} 回复")
                if (newReplies > 0) {
                    append(" ")
                    withStyle(SpanStyle(color = colors.primary, fontWeight = FontWeight.Bold)) { append("+$newReplies") }
                }
                append(" · ${Utils.toCountText(thread.viewCount)} 浏览")
            },
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}


@Composable
private fun SmallIcon(icon: Int, description: String) {
    Icon(painterResource(icon), contentDescription = description, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
}


private fun parseColor(css: String): Color? = runCatching { Color(css.trim().toColorInt()) }.getOrNull()


/**
 * The forum can't be opened, for [reason]: under the forum's name and its thread types, which stay to choose another,
 * in the middle of the room above the navigation bar, with 重试 and 清除网络缓存后重试. Pulling asks again too.
 */
@Composable
private fun ForumDown(state: MainScreenState, reason: String, bar: Dp, onAction: (MainAction) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        var title by remember { mutableIntStateOf(0) }
        val room = maxHeight - bar - with(LocalDensity.current) { title.toDp() }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, bottom = bar),
        ) {
            Column(Modifier.onSizeChanged { title = it.height }) {
                PageHeading(state.forum.name)
                if (state.types.isNotEmpty()) TypeButtons(state.types, state.typeId) { onAction(MainAction.SelectType(it)) }
            }
            ForumDownMessage(
                reason,
                onRetry = { onAction(MainAction.Refresh) },
                onClearAndRetry = { onAction(MainAction.ClearCacheAndRetry) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = room),
            )
        }
    }
}

@Composable
private fun LoggedOut(bar: Dp, onAction: (MainAction) -> Unit) {
    PageMessage(
        "未登录",
        "登录后查看论坛",
        PageAction("登录") { onAction(MainAction.Login) },
        Modifier
            .fillMaxSize()
            .padding(bottom = bar),
    )
}
