package com.lichader.hipdanext.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.lists.ListItem as SavedThread
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.utils.Utils

/** 收藏与关注: the list shown, its threads as far as they are loaded, and whether it is loading or whole. */
data class SavedPage(
    val list: SavedThreads = SavedThreads.FAVORITES,
    val items: List<SavedThread> = emptyList(),
    val loading: Boolean = false,
    /** All the list's pages are loaded, so its count is known. */
    val complete: Boolean = false,
    /** The threads picked for 取消收藏 or 取消关注, by ID; null when the list isn't in selection mode. */
    val selection: Set<String>? = null,
    /** The thread whose 更多操作 sheet is open, by ID. */
    val menu: String? = null,
)

/** Whether a thread is in 收藏 or 关注, as the device last knew. */
fun interface SavedCheck {
    fun isSaved(list: SavedThreads, tid: String): Boolean
}

internal val SavedThreads.label get() = if (this == SavedThreads.FAVORITES) "收藏" else "关注"

/** The other of 收藏 and 关注. */
internal val SavedThreads.other get() = if (this == SavedThreads.FAVORITES) SavedThreads.ATTENTION else SavedThreads.FAVORITES

/**
 * The thread's latest post, as the saved lists give it: who wrote it, if the text names them, and when. The lists
 * run the two together, with or without a space between.
 */
internal fun lastPost(text: String?): Pair<String?, String> {
    val trimmed = text.orEmpty().trim()
    val match = Regex("""^(.*?)\s*(\d{4}-\d{1,2}-\d{1,2} \d{1,2}:\d{2})$""").find(trimmed) ?: return null to trimmed
    return match.groupValues[1].takeIf { it.isNotBlank() } to match.groupValues[2]
}

/** The threads whose title, forum or latest poster has [query] in it, all of them for a blank query. */
internal fun filterSaved(items: List<SavedThread>, query: String): List<SavedThread> {
    val words = query.trim()
    if (words.isEmpty()) return items
    return items.filter { item ->
        listOfNotNull(item.title, item.forum, lastPost(item.time).first).any { it.contains(words, ignoreCase = true) }
    }
}

/**
 * 收藏与关注 in the list's place: its heading, buttons that switch between the two lists, with their counts when the
 * whole list is loaded, then the threads whose title, forum or latest poster has [query] in it. A long press starts
 * selection mode, for taking several off the list at once; with one picked, 更多操作 offers the thread's last page and
 * changes to the lists.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SavedList(state: MainScreenState, query: String, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val saved = state.saved
    val direction = LocalLayoutDirection.current
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
    val selection = saved.selection
    // Back leaves selection mode first.
    BackHandler(enabled = selection != null) { onAction(MainAction.EndSavedSelection) }
    // Pulling shows the indicator until that load ends.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(saved.loading) { if (!saved.loading) pulled = false }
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
                    "收藏与关注",
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
                )
            }
            item(key = "lists") {
                val lists = SavedThreads.entries
                ConnectedButtons(
                    lists.map { list -> list.label + if (list == saved.list && saved.complete) " ${saved.items.size}" else "" },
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
            val shown = filterSaved(saved.items, query)
            if (shown.isEmpty() && !saved.loading) {
                item(key = "empty") {
                    Text(
                        if (saved.items.isEmpty()) "还没有${saved.list.label}的帖子" else "没有找到符合的帖子",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, top = 16.dp),
                    )
                }
            }
            if (shown.isNotEmpty()) {
                // The buttons above say which list it is.
                segment(null, shown, { it.tid ?: it.title.orEmpty() }, { item, shape, modifier ->
                    val (poster, time) = lastPost(item.time)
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
                        onClick = {
                            val tid = item.tid
                            if (selection == null) onAction(MainAction.OpenSaved(item)) else if (tid != null) onAction(MainAction.ToggleSaved(tid))
                        },
                        onLongClick = { item.tid?.let { onAction(MainAction.ToggleSaved(it)) } },
                        longClickLabel = if (selection == null) "选择" else null,
                        modifier = modifier,
                        unread = "有新回复".takeIf { newReplies > 0 },
                        // Read with nothing new since: a shade darker, as in the thread list.
                        visited = progress != null && newReplies == 0,
                        selected = if (selection != null) item.tid in selection else item.tid != null && item.tid == state.selected,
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
        SavedSheet(item, saved.list, state.savedCheck, onDismiss = { onAction(MainAction.ShowSavedMenu(null)) }, onAction = onAction)
    }
}

/**
 * What a long press offers on a thread in [list]: its last page, adding it to or removing it from the other list,
 * and removing it from this one, as the old lists' menus did.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedSheet(item: SavedThread, list: SavedThreads, check: SavedCheck?, onDismiss: () -> Unit, onAction: (MainAction) -> Unit) {
    val tid = item.tid ?: return
    val inOther = remember(tid, list) { check?.isSaved(list.other, tid) == true }
    val choose = { action: MainAction ->
        onDismiss()
        onAction(action)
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
            if (inOther) {
                SheetItem("取消${list.other.label}", if (list.other == SavedThreads.FAVORITES) R.drawable.ic_bookmark else R.drawable.ic_notifications) {
                    choose(MainAction.ChangeSaved(list.other, tid, add = false))
                }
            } else {
                SheetItem("加入${list.other.label}", if (list.other == SavedThreads.FAVORITES) R.drawable.ic_bookmark else R.drawable.ic_notifications) {
                    choose(MainAction.ChangeSaved(list.other, tid, add = true))
                }
            }
            SheetItem("取消${list.label}", R.drawable.ic_remove) { choose(MainAction.RemoveSaved(list, tid)) }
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

/**
 * The bar in the search bar's place while 收藏 or 关注 is in selection mode: a button that leaves it, how many threads
 * are picked, 全选, 更多操作 when exactly one is ([single]), and the button that takes the picked threads off the list,
 * after it asks to confirm.
 */
@Composable
internal fun SavedSelectionBar(list: SavedThreads, count: Int, single: String?, onAction: (MainAction) -> Unit, onSelectAll: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
    ) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
                IconButton(onClick = { onAction(MainAction.EndSavedSelection) }) {
                    Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "退出选择")
                }
                Text("已选 $count", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onSelectAll) { Text("全选") }
                if (single != null) {
                    IconButton(onClick = { onAction(MainAction.ShowSavedMenu(single)) }) {
                        Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多操作")
                    }
                }
                TextButton(onClick = { confirming = true }, enabled = count > 0) { Text("取消${list.label}") }
            }
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("取消${list.label}") },
            text = { Text("要取消已选的 $count 个帖子的${list.label}吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    onAction(MainAction.RemoveSelectedSaved)
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("返回") } },
        )
    }
}
