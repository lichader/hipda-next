package com.lichader.hipdanext.ui.main

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.toColorInt
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.glide.AvatarModel
import com.lichader.hipdanext.ui.theme.avatarColors
import com.lichader.hipdanext.utils.Utils

/**
 * The forum's name and types, then its threads in segmented lists: sticky threads first, then the latest. The list
 * runs on under the floating navigation bar, which [contentPadding]'s bottom measures.
 */
@Composable
internal fun ThreadList(state: MainScreenState, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    // Pulling shows the indicator until that load ends, as does refreshing the rows saved from last time; loads of
    // later pages show their own at the bottom.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.loading) { if (!state.loading) pulled = false }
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
        if (state.loggedOut) LoggedOut(bar, onAction) else Threads(state, bar, onAction)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Threads(state: MainScreenState, bar: Dp, onAction: (MainAction) -> Unit) {
    val listState = rememberLazyListState()
    val sticky = state.threads.filter { it.sticky }
    val latest = state.threads.filterNot { it.sticky }
    LazyColumn(
        state = listState,
        // Room at the end for the navigation bar and the FAB above it, so neither covers the last thread.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bar + 96.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "forum") {
            Text(
                state.forum.name,
                style = MaterialTheme.typography.displaySmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
            )
        }
        if (state.types.isNotEmpty()) {
            item(key = "types") { TypeButtons(state.types, state.typeId) { onAction(MainAction.SelectType(it)) } }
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
        val rows = RowLook(state.avatars, state.appearance.titleSizeAdjust, state.visited, state.seenReplies, state.selected)
        if (state.showSticky && sticky.isNotEmpty()) {
            segment("置顶", sticky, rows, onAction) {
                TextButton(onClick = { onAction(MainAction.ShowSticky(false)) }) { Text("隐藏") }
            }
        }
        if (!state.showSticky) {
            item(key = "show-sticky") {
                TextButton(onClick = { onAction(MainAction.ShowSticky(true)) }) { Text("显示置顶帖") }
            }
        }
        segment("最新", latest, rows, onAction) {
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

    // Load the next page near the end. Once per list size, so a last page that adds nothing isn't asked for again
    // and again.
    val nearEnd by remember {
        derivedStateOf {
            // Before the first layout there are no items to be near the end of.
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index
            last != null && last >= info.totalItemsCount - LOAD_MORE_AHEAD
        }
    }
    var askedAtSize by remember { mutableIntStateOf(-1) }
    LaunchedEffect(nearEnd, state.loading, state.threads.size) {
        if (nearEnd && !state.loading && state.threads.isNotEmpty() && askedAtSize != state.threads.size) {
            askedAtSize = state.threads.size
            onAction(MainAction.LoadMore)
        }
    }
}

private const val LOAD_MORE_AHEAD = 5

/**
 * The forum's thread types as a connected button group: one shown at a time, the chosen one round and filled. It
 * scrolls sideways when the types don't fit.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TypeButtons(types: List<ThreadType>, selected: String, onSelect: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .selectableGroup()
            .padding(top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        types.forEachIndexed { index, type ->
            val checked = type.id == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { if (!checked) onSelect(type.id) },
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    types.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(
                    containerColor = colors.surfaceContainerLowest,
                    contentColor = colors.onSurfaceVariant,
                    checkedContainerColor = colors.primary,
                    checkedContentColor = colors.onPrimary,
                ),
                modifier = Modifier.semantics { role = Role.RadioButton },
            ) {
                if (checked) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                }
                Text(type.name, style = MaterialTheme.typography.labelLargeEmphasized, maxLines = 1)
            }
        }
    }
}

/** What the rows share: avatar pictures, the title size setting, which threads the user has opened and which shows. */
private class RowLook(
    val avatars: AvatarSource?,
    val titleSizeAdjust: Int,
    val visited: Set<String>,
    val seenReplies: Map<String, Int>,
    val selected: String?,
)

/** A labelled segmented list: rows 2 dp apart, 24 dp corners at its ends and 6 dp between rows. */
private fun LazyListScope.segment(
    label: String,
    threads: List<ThreadSummary>,
    look: RowLook,
    onAction: (MainAction) -> Unit,
    labelAction: @Composable () -> Unit = {},
) {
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
    itemsIndexed(threads, key = { _, thread -> thread.tid }) { index, thread ->
        val top = if (index == 0) 24.dp else 6.dp
        val bottom = if (index == threads.lastIndex) 24.dp else 6.dp
        ThreadRow(
            thread,
            RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
            look.avatars,
            look.titleSizeAdjust,
            visited = thread.tid in look.visited,
            seenReplies = look.seenReplies[thread.tid],
            selected = thread.tid == look.selected,
            onClick = { onAction(MainAction.OpenThread(thread)) },
            onLongClick = { onAction(MainAction.OpenThread(thread, atLastPage = true)) },
            modifier = Modifier.padding(bottom = if (index == threads.lastIndex) 0.dp else 2.dp),
        )
    }
}

/**
 * A thread: who started it and when, its title, its type and counts. A thread with posts the user hasn't read has a
 * bold title and a dot: one the forum marks as having new posts that the user hasn't opened (the forum's mark means
 * new posts since the user's last visit to the forum, and stays after they read it), or one with more replies than
 * it had when the user last read to its end ([seenReplies]). A thread the user has opened is a shade darker, between
 * the unopened rows and the page; the one open beside the list is in the secondary container colour.
 */
@Composable
internal fun ThreadRow(
    thread: ThreadSummary,
    shape: Shape,
    avatars: AvatarSource?,
    titleSizeAdjust: Int,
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
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = "打开最后一页")
            // The shade alone doesn't reach screen readers.
            .semantics {
                if (visited) stateDescription = "已浏览"
                if (selected) this.selected = true
            },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(thread.authorId, thread.author, 40.dp, avatars)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        thread.author,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(Utils.shortyTime(thread.timeCreate), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    if (unread) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(colors.primary, CircleShape)
                                .semantics { contentDescription = "有新回复" },
                        )
                    }
                }
                Text(
                    thread.title,
                    style = titleStyle(unread, titleSizeAdjust),
                    color = thread.titleColor?.let(::parseColor) ?: colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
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
        }
    }
}

/** Thread titles: body large, emphasized when new, and as much larger or smaller as the title size setting asks. */
@Composable
private fun titleStyle(new: Boolean, sizeAdjust: Int): TextStyle {
    val base = if (new) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge
    if (sizeAdjust == 0) return base
    val size = base.fontSize.value + sizeAdjust
    return base.copy(fontSize = size.sp, lineHeight = (size * base.lineHeight.value / base.fontSize.value).sp)
}

@Composable
private fun Tag(text: String) {
    Box(
        Modifier
            .height(20.dp)
            .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp),
        Alignment.Center,
    ) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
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
            AndroidView(
                factory = { context -> ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                update = { view ->
                    if (view.tag != url) {
                        view.tag = url
                        // The app's avatar loader keeps its own file cache, as the current screens do. A user
                        // without an avatar fails the load instead of getting the default picture, and no error
                        // picture is set: the initial underneath shows instead.
                        Glide.with(view).load(AvatarModel(url, false)).diskCacheStrategy(DiskCacheStrategy.NONE).into(view)
                    }
                },
                onReset = { view ->
                    view.tag = null
                    Glide.with(view).clear(view)
                },
                modifier = Modifier.matchParentSize(),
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

@Composable
private fun LoggedOut(bar: Dp, onAction: (MainAction) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = bar)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("未登录", style = MaterialTheme.typography.headlineSmall)
        Text(
            "登录后查看论坛",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = { onAction(MainAction.Login) }) { Text("登录") }
    }
}
