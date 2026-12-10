package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.lists.ListItem as SavedThread
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.utils.Utils

/**
 * 收藏: the list shown, 全部 (the forum's favorites) or 有提醒 (its attention list), its threads as far as they are
 * loaded, and whether it is loading or whole.
 */
data class SavedPage(
    val list: SavedThreads = SavedThreads.FAVORITES,
    val items: List<SavedThread> = emptyList(),
    val loading: Boolean = false,
    /** All the list's pages are loaded, so its count is known. */
    val complete: Boolean = false,
    /** The thread whose sheet is open, by ID. */
    val menu: String? = null,
    /** The threads shown with 有新回复时提醒 on, by ID, as far as the device knows. */
    val reminders: Set<String> = emptySet(),
    /** Each list's count, where the whole list has been loaded since it last changed. */
    val counts: Map<SavedThreads, Int> = emptyMap(),
)

/** The button of each list: 全部 for the favorites, 有提醒 for the attention list. */
internal val SavedThreads.label get() = if (this == SavedThreads.FAVORITES) "全部" else "有提醒"

/**
 * The thread's latest post, as the saved lists give it: who wrote it, if the text names them, and when. The lists
 * run the two together, with or without a space between.
 */
internal fun lastPost(text: String?): Pair<String?, String> {
    val trimmed = text.orEmpty().trim()
    val match = LAST_POST.find(trimmed) ?: return null to trimmed
    return match.groupValues[1].takeIf { it.isNotBlank() } to match.groupValues[2]
}

private val LAST_POST = Regex("""^(.*?)\s*(\d{4}-\d{1,2}-\d{1,2} \d{1,2}:\d{2})$""")

/** The threads whose title, forum or latest poster has [query] in it, all of them for a blank query. */
internal fun filterSaved(items: List<SavedThread>, query: String): List<SavedThread> {
    val words = query.trim()
    if (words.isEmpty()) return items
    return items.filter { item ->
        listOfNotNull(item.title, item.forum, lastPost(item.time).first).any { it.contains(words, ignoreCase = true) }
    }
}

/**
 * 收藏 in the list's place: its heading, buttons that switch between 全部 and 有提醒, with their counts where they are
 * known, then the threads whose title, forum or latest poster has [query] in it, a bell on those with reminders on. A
 * long press opens the thread's sheet.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SavedList(state: MainScreenState, query: String, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val saved = state.saved
    val direction = LocalLayoutDirection.current
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
    // Pulling shows the indicator until that load ends.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(saved.loading) { if (!saved.loading) pulled = false }
    val shown = remember(saved.items, query) { filterSaved(saved.items, query) }
    PullToRefreshBox(
        isRefreshing = pulled,
        onRefresh = {
            pulled = true
            onAction(MainAction.RefreshSaved)
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(direction),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(direction),
            ),
    ) {
        LazyColumn(
            state = listState,
            // Room at the end for the navigation bar, so it never covers the last thread.
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "heading") {
                Text(
                    "收藏",
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            item(key = "lists") {
                val lists = SavedThreads.entries
                ConnectedButtons(
                    lists.map { list -> list.label + (saved.counts[list]?.let { " · $it" } ?: "") },
                    lists.indexOf(saved.list),
                ) { onAction(MainAction.SwitchSaved(lists[it])) }
            }
            if (saved.items.isEmpty() && saved.loading) {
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
            if (shown.isEmpty() && !saved.loading) {
                item(key = "empty") {
                    Text(
                        when {
                            saved.items.isNotEmpty() -> "没有找到符合的帖子"
                            saved.list == SavedThreads.FAVORITES -> "还没有收藏的帖子"
                            else -> "还没有开了提醒的帖子"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 16.dp),
                    )
                }
            }
            if (shown.isNotEmpty()) {
                // The buttons above say which list it is.
                segment(null, shown, { it.tid ?: it.title.orEmpty() }, { item, shape, modifier ->
                    val (poster, time) = remember(item.time) { lastPost(item.time) }
                    // The list's own count is the latest.
                    val progress = item.tid?.let { state.readProgress[it] }?.withReplies(item.replies)
                    val newReplies = progress?.newReplies ?: 0
                    CardRow(
                        // The lists name the latest poster, not who started the thread, and give no user IDs: their
                        // initial stands for them.
                        uid = poster.orEmpty(),
                        author = poster.orEmpty(),
                        time = "最后回复 " + Utils.shortyTime(time),
                        title = item.title.orEmpty(),
                        shape = shape,
                        avatars = null,
                        onClick = { onAction(MainAction.OpenSaved(item)) },
                        onLongClick = { item.tid?.let { onAction(MainAction.ShowSavedMenu(it)) } },
                        longClickLabel = "更多操作",
                        modifier = modifier,
                        unread = "有新回复".takeIf { newReplies > 0 },
                        // Read with nothing new since: a shade darker, as in the thread list.
                        visited = progress != null && newReplies == 0,
                        selected = item.tid != null && item.tid == state.selected,
                        marker = if (item.tid in saved.reminders) {
                            {
                                Icon(
                                    painterResource(R.drawable.ic_notifications),
                                    contentDescription = "有新回复时提醒",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        } else {
                            null
                        },
                    ) {
                        item.forum?.takeIf { it.isNotBlank() }?.let { Tag(it) }
                        progress?.let { ReadProgressText(it) }
                    }
                })
            }
            if (saved.loading && saved.items.isNotEmpty()) {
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
    // A search only filters what is loaded: no more pages are asked for while it is on.
    LoadMoreNearTheEnd(listState, saved.loading, saved.items.size, enabled = !saved.complete && query.isBlank()) {
        onAction(MainAction.LoadMoreSaved)
    }
    saved.items.firstOrNull { it.tid != null && it.tid == saved.menu }?.let { item ->
        SavedSheet(item, reminder = item.tid in saved.reminders, onDismiss = { onAction(MainAction.ShowSavedMenu(null)) }, onAction = onAction)
    }
}

/**
 * What a long press offers on a saved thread: its last page, 有新回复时提醒, which turns the forum's attention for it on
 * or off, and 取消收藏. The switch flips at once; the forum's answer follows as a message.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedSheet(item: SavedThread, reminder: Boolean, onDismiss: () -> Unit, onAction: (MainAction) -> Unit) {
    val tid = item.tid ?: return
    var on by remember(tid) { mutableStateOf(reminder) }
    val choose = { action: MainAction ->
        onDismiss()
        onAction(action)
    }
    val toggle = {
        on = !on
        onAction(MainAction.SetReminder(tid, on))
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                item.title.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            SheetItem("打开最后一页", R.drawable.ic_last_page) { choose(MainAction.OpenSaved(item, atLastPage = true)) }
            ListItem(
                headlineContent = { Text("有新回复时提醒") },
                supportingContent = { Text("在“消息 · 信息提醒”里通知") },
                leadingContent = { Icon(painterResource(R.drawable.ic_visibility), contentDescription = null) },
                trailingContent = { Switch(checked = on, onCheckedChange = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.toggleable(value = on, role = Role.Switch, onValueChange = { toggle() }),
            )
            ListItem(
                headlineContent = { Text("取消收藏") },
                leadingContent = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
                colors = ListItemDefaults.colors(
                    containerColor = Color.Transparent,
                    headlineColor = MaterialTheme.colorScheme.error,
                    leadingIconColor = MaterialTheme.colorScheme.error,
                ),
                modifier = Modifier.clickable { choose(MainAction.RemoveSaved(tid, reminder = on)) },
            )
        }
    }
}

@Composable
internal fun SheetItem(label: String, icon: Int, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}
