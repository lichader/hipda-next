package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.glide.AvatarModel
import com.lichader.hipdanext.ui.SizedImage
import com.lichader.hipdanext.ui.theme.avatarColors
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
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading, state.offlineTries) { if (!state.loading) pulled = false }
    val direction = LocalLayoutDirection.current
    PullToRefreshBox(
        isRefreshing = pulled || state.refreshingSaved,
        onRefresh = {
            pulled = true
            onAction(MainAction.Refresh)
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(direction),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(direction),
            ),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Threads(state: MainScreenState, bar: Dp, onAction: (MainAction) -> Unit) {
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
    val sticky = state.threads.filter { it.sticky }
    val latest = state.threads.filterNot { it.sticky }
    LazyColumn(
        state = listState,
        // Room at the end for the navigation bar and the FAB above it, so neither covers the last thread.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bar + 96.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "forum") { ForumTitle(state.forum.name) }
        if (state.types.isNotEmpty()) {
            item(key = "types") { TypeButtons(state.types, state.typeId) { onAction(MainAction.SelectType(it)) } }
        }
        state.offline?.let { loadedAt ->
            item(key = "offline") {
                OfflineBanner(loadedAt, onRetry = { onAction(MainAction.Refresh) }, Modifier.padding(top = 4.dp))
            }
        }
        if (state.reloading || (state.threads.isEmpty() && state.loading)) {
            item(key = "reloading") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp),
                    Alignment.Center,
                ) { LoadingIndicator() }
            }
            return@LazyColumn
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
        if (state.loading && !state.refreshingSaved) {
            item(key = "loading") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    Alignment.Center,
                ) { LoadingIndicator() }
            }
        }
    }

    LoadMoreNearTheEnd(listState, state.loading, state.threads.size) { onAction(MainAction.LoadMore) }
}

/**
 * Asks for the next page of a list of [size] items near its end, while [enabled]. Once per list size, so a page that
 * failed or added nothing isn't asked for again and again; scrolling well away from the end and back asks again, as
 * does another list in its place.
 */
@Composable
internal fun LoadMoreNearTheEnd(listState: LazyListState, loading: Boolean, size: Int, enabled: Boolean = true, onLoadMore: () -> Unit) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    // Before the first layout there are no items to be near the end of, or away from it.
    val nearEnd by remember(listState) { derivedStateOf { listState.rowsAfterLastVisible()?.let { it < LOAD_MORE_AHEAD } == true } }
    // Further than near, so the loading row coming and going at the end never counts as the user scrolling away.
    val awayFromEnd by remember(listState) { derivedStateOf { listState.rowsAfterLastVisible()?.let { it >= 2 * LOAD_MORE_AHEAD } == true } }
    var askedAtSize by remember(listState) { mutableIntStateOf(-1) }
    LaunchedEffect(awayFromEnd, size) {
        if (awayFromEnd || size == 0) askedAtSize = -1
    }
    LaunchedEffect(nearEnd, loading, size, enabled) {
        if (enabled && nearEnd && !loading && size > 0 && askedAtSize != size) {
            askedAtSize = size
            currentOnLoadMore()
        }
    }
}

/** How many rows follow the last one shown; null before the first layout. */
private fun LazyListState.rowsAfterLastVisible(): Int? {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull()?.index ?: return null
    return info.totalItemsCount - 1 - last
}

private const val LOAD_MORE_AHEAD = 5

/** The forum's thread types as a connected button group. */
@Composable
private fun TypeButtons(types: List<ThreadType>, selected: String, onSelect: (String) -> Unit) {
    ConnectedButtons(types.map { it.name }, types.indexOfFirst { it.id == selected }) { onSelect(types[it].id) }
}

/**
 * Choices as a connected button group: one at a time, the chosen one, [selected], round and filled. It scrolls
 * sideways when they don't fit, or with [fill] shares the width equally.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConnectedButtons(
    labels: List<String>,
    selected: Int,
    fill: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier
            .then(if (fill) Modifier else Modifier.horizontalScroll(rememberScrollState()))
            .selectableGroup()
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        labels.forEachIndexed { index, label ->
            val checked = index == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onSelect(index) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = colors.onSurfaceVariant,
                    checkedContainerColor = colors.primary,
                    checkedContentColor = colors.onPrimary,
                ),
                modifier = Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .semantics { role = Role.RadioButton },
            ) {
                if (checked) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text(label, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1)
            }
        }
    }
}

/**
 * A segmented list of [items] under [label], if it has one, each drawn by [row] in the shape it is given: rows 2 dp
 * apart, 24 dp corners at its ends and 6 dp between rows. Items without a unique [key] go by their place.
 */
internal fun <T> LazyListScope.segment(
    label: String?,
    items: List<T>,
    key: ((T) -> Any)?,
    row: @Composable (item: T, shape: Shape, modifier: Modifier) -> Unit,
    labelAction: @Composable () -> Unit = {},
) {
    if (label != null) {
        item(key = "label-$label") {
            // The label's action follows it on the left, clear of the FAB at the bottom right.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                )
                labelAction()
            }
        }
    }
    itemsIndexed(items, key = key?.let { k -> { _: Int, item: T -> k(item) } }) { index, item ->
        val top = if (index == 0) 24.dp else 6.dp
        val bottom = if (index == items.lastIndex) 24.dp else 6.dp
        row(
            item,
            RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            Modifier.padding(bottom = if (index == items.lastIndex) 0.dp else 2.dp),
        )
    }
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

/**
 * A row in the thread list's style: an avatar, who and when, a title, then [details]. A row without an [author], such
 * as a system notice, has no avatar; one without a title, such as a conversation whose last message the forum leaves
 * out, has no line for it. A [marker], such as an icon, follows who and when. An [unread] row has a bold title and a
 * dot, which a screen reader reads as [unread]. A [visited] row is a shade darker, between the unvisited rows and the
 * page; a [selected] one, such as the thread open beside the list, is in the secondary container colour.
 */
@Composable
internal fun CardRow(
    uid: String,
    author: String?,
    time: String,
    title: String,
    shape: Shape,
    avatars: AvatarSource?,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    longClickLabel: String?,
    modifier: Modifier = Modifier,
    titleColor: Color? = null,
    unread: String? = null,
    visited: Boolean = false,
    selected: Boolean = false,
    marker: (@Composable () -> Unit)? = null,
    details: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = shape,
        color = when {
            selected -> colors.secondaryContainer
            visited -> colors.surfaceContainerLow
            else -> colors.surfaceContainerLowest
        },
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longClickLabel)
            // The shade alone doesn't reach screen readers.
            .semantics {
                if (visited) stateDescription = "已浏览"
                if (selected) this.selected = true
            },
    ) {
        // A row of who and when alone, as a conversation whose last message the forum leaves out, sits level with the
        // avatar.
        val oneLine = title.isBlank() && details == null
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = if (oneLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            if (author != null) Avatar(uid, author, 40.dp, avatars)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (author != null) {
                        Text(
                            author,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = colors.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (time.isNotEmpty()) Text(time, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    marker?.invoke()
                    if (unread != null) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(colors.primary, CircleShape)
                                .semantics { contentDescription = unread },
                        )
                    }
                }
                if (title.isNotBlank()) {
                    Text(
                        title,
                        style = if (unread != null) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge,
                        color = titleColor ?: colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (details != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp),
                        content = details,
                    )
                }
            }
        }
    }
}

@Composable
internal fun Tag(
    text: String,
    container: Color = MaterialTheme.colorScheme.secondaryContainer,
    content: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        Modifier
            .height(20.dp)
            .background(container, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp),
        Alignment.Center,
    ) {
        Text(
            text,
            color = content,
            fontSize = 11.sp,
            fontWeight = FontWeight(650),
            maxLines = 1,
        )
    }
}

@Composable
private fun SmallIcon(icon: Int, description: String) {
    Icon(painterResource(icon), contentDescription = description, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
}

/**
 * A user's avatar picture, in a circle. Their initial shows while it loads, when they have none, and when [avatars]
 * is null.
 */
@Composable
internal fun Avatar(
    uid: String,
    name: String,
    size: Dp,
    avatars: AvatarSource?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val url = avatars?.url(uid)
    Box(
        modifier
            .size(size)
            .clip(CircleShape),
    ) {
        LetterAvatar(uid, name, size, contentDescription)
        if (url != null && !LocalInspectionMode.current) {
            // Asked for at the circle's own size. Cropped to the circle, its shorter side fills it, so it is decoded
            // no smaller than that and never larger than it is. The app's avatar loader keeps its own file cache. A
            // user without an avatar fails the load instead of getting the default picture, and no error picture is
            // set: the initial underneath shows instead.
            val pixels = with(LocalDensity.current) { size.roundToPx() }
            SizedImage(
                AvatarModel(url, false),
                IntSize(pixels, pixels),
                contentDescription = null,
                modifier = Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
                request = { diskCacheStrategy(DiskCacheStrategy.NONE).downsample(DownsampleStrategy.AT_LEAST) },
            )
        }
    }
}

/** A user's initial in a circle, in colours that come from their user ID. */
@Composable
internal fun LetterAvatar(uid: String, name: String, size: Dp, contentDescription: String? = null) {
    val colors = avatarColors(uid)
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(colors.container)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
        Alignment.Center,
    ) {
        Text(
            initial(name),
            color = colors.content,
            fontSize = (size.value * 0.4f).sp,
            fontWeight = FontWeight(600),
        )
    }
}

/** The first character of [name], whole even when it is outside the Basic Multilingual Plane. */
internal fun initial(name: String): String =
    if (name.isEmpty()) "" else name.substring(0, name.offsetByCodePoints(0, 1)).uppercase()

private fun parseColor(css: String): Color? = runCatching { Color(css.trim().toColorInt()) }.getOrNull()

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ForumTitle(name: String, modifier: Modifier = Modifier) {
    Text(
        name,
        style = MaterialTheme.typography.displaySmallEmphasized,
        modifier = modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
    )
}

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
                ForumTitle(state.forum.name)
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
