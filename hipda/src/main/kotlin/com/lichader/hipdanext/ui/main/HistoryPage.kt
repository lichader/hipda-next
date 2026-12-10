package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.ReadProgress
import com.lichader.hipdanext.utils.Utils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 浏览记录's groups, by when the user last opened the thread. */
internal enum class HistoryGroup(val label: String) { Today("今天"), Yesterday("昨天"), Earlier("更早") }

/** The entries whose title or author has [query] in it, all of them for a blank query. */
internal fun filterHistory(entries: List<HistoryEntry>, query: String): List<HistoryEntry> {
    val words = query.trim()
    if (words.isEmpty()) return entries
    return entries.filter { it.title.contains(words, ignoreCase = true) || it.author.contains(words, ignoreCase = true) }
}

/** [entries], in their order, under 今天, 昨天 and 更早 as of [now]; groups without entries are left out. */
internal fun groupHistory(entries: List<HistoryEntry>, now: Long = System.currentTimeMillis()): Map<HistoryGroup, List<HistoryEntry>> {
    val today = startOfDay(now)
    val yesterday = Calendar.getInstance().apply { timeInMillis = today; add(Calendar.DAY_OF_MONTH, -1) }.timeInMillis
    return entries.groupBy {
        when {
            it.visitTime >= today -> HistoryGroup.Today
            it.visitTime >= yesterday -> HistoryGroup.Yesterday
            else -> HistoryGroup.Earlier
        }
    }.toSortedMap()
}

/** When the user last opened an entry in [group]: the time today and yesterday, the day before that. */
internal fun visitLabel(visitTime: Long, group: HistoryGroup): String {
    val date = Date(visitTime)
    return "看过 " + when (group) {
        HistoryGroup.Earlier -> Utils.shortyTime(SimpleDateFormat("yyyy-M-d", Locale.US).format(date))
        else -> SimpleDateFormat("HH:mm", Locale.US).format(date)
    }
}

/**
 * How far the user has read: the furthest floor on screen, out of the thread's floors when its replies are known (more
 * if the count is older than what was read).
 */
internal fun progressLabel(progress: ReadProgress): String =
    "读到 #${progress.floor}" + (progress.replies?.let { " / ${maxOf(it + 1, progress.floor)}" } ?: "")

/** How far the user has read a thread, then the replies made since they last read it, if any. */
@Composable
internal fun ReadProgressText(progress: ReadProgress) {
    Text(
        progressLabel(progress),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
    val newReplies = progress.newReplies
    if (newReplies > 0) {
        Text(
            "新增 $newReplies 条",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

private fun startOfDay(time: Long): Long = Calendar.getInstance().apply {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * 浏览记录 in the list's place: its heading with 清空, then the threads whose title or author has [query] in it, grouped
 * by when the user last opened them, in the thread list's rows, each with how far the user has read it. A long press
 * offers the thread's last page and taking it out of the history.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryList(state: MainScreenState, query: String, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val direction = LocalLayoutDirection.current
    val entries = state.history
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
    var menu by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    // Grouped again when the day changes, as well as the entries or the search.
    val now = System.currentTimeMillis()
    val groups = remember(entries, query, startOfDay(now)) { entries?.let { groupHistory(filterHistory(it, query), now) } }
    LazyColumn(
        state = listState,
        // Room at the end for the navigation bar, so it never covers the last thread.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = contentPadding.calculateBottomPadding() + 24.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(
                start = contentPadding.calculateStartPadding(direction),
                top = contentPadding.calculateTopPadding(),
                end = contentPadding.calculateEndPadding(direction),
            ),
    ) {
        item(key = "heading") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp)) {
                Text(
                    "浏览记录",
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    modifier = Modifier.weight(1f),
                )
                if (!entries.isNullOrEmpty()) TextButton(onClick = { confirmingClear = true }) { Text("清空") }
            }
        }
        // Until the history is read, which takes no time to speak of, nothing shows.
        if (entries == null || groups == null) return@LazyColumn
        if (groups.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (entries.isEmpty()) "还没有浏览记录" else "没有找到符合的浏览记录",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 16.dp),
                )
            }
        }
        groups.forEach { (group, inGroup) ->
            segment(group.label, inGroup, { it.tid }, { entry, shape, modifier ->
                HistoryRow(state, entry, group, shape, modifier, onAction, onMenu = { menu = entry.tid })
            })
        }
    }
    entries?.firstOrNull { it.tid == menu }?.let { entry ->
        HistorySheet(entry, onDismiss = { menu = null }, onAction = onAction)
    }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text("清空浏览记录") },
            text = { Text("要清空全部浏览记录吗？帖子读到哪了也会一起清除。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    onAction(MainAction.ClearHistory)
                }) { Text("清空") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("返回") } },
        )
    }
}

/** What a long press offers on a thread in 浏览记录: its last page, and taking it out of the history. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(entry: HistoryEntry, onDismiss: () -> Unit, onAction: (MainAction) -> Unit) {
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
                entry.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            SheetItem("打开最后一页", R.drawable.ic_last_page) { choose(MainAction.OpenHistory(entry, atLastPage = true)) }
            SheetItem("删除这条记录", R.drawable.ic_delete) { choose(MainAction.DeleteHistory(entry.tid)) }
        }
    }
}

/**
 * A thread in 浏览记录, in the thread list's row: who started it and when, its title, its forum and how far the user
 * has read it, or, if that isn't known, when they last opened it, [group] being when that was. A tap opens it; a long
 * press opens [onMenu], or without one the thread's last page.
 */
@Composable
internal fun HistoryRow(
    state: MainScreenState,
    entry: HistoryEntry,
    group: HistoryGroup,
    shape: Shape,
    modifier: Modifier,
    onAction: (MainAction) -> Unit,
    onMenu: (() -> Unit)? = null,
) {
    val progress = entry.progress
    CardRow(
        uid = entry.uid,
        author = entry.author,
        time = Utils.shortyTime(entry.postTime),
        title = entry.title,
        shape = shape,
        avatars = state.avatars,
        onClick = { onAction(MainAction.OpenHistory(entry)) },
        onLongClick = onMenu ?: { onAction(MainAction.OpenHistory(entry, atLastPage = true)) },
        longClickLabel = if (onMenu != null) "更多操作" else "打开最后一页",
        modifier = modifier,
        unread = "有新回复".takeIf { progress != null && progress.newReplies > 0 },
        selected = entry.tid == state.selected,
    ) {
        if (entry.forum.isNotEmpty()) Tag(entry.forum)
        if (progress != null) {
            ReadProgressText(progress)
        } else {
            Text(
                visitLabel(entry.visitTime, group),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
