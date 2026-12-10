package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.data.history.HistoryEntry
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

private fun startOfDay(time: Long): Long = Calendar.getInstance().apply {
    timeInMillis = time
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
}.timeInMillis

/**
 * 浏览记录 in the list's place: its heading, then the threads whose title or author has [query] in it, grouped by
 * when the user last opened them, in the thread list's rows.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HistoryList(state: MainScreenState, query: String, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val direction = LocalLayoutDirection.current
    val entries = state.history
    val listState = rememberLazyListState()
    ScrollToTopEffect(listState)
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
            Text(
                "浏览记录",
                style = MaterialTheme.typography.displaySmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
            )
        }
        // Until the history is read, which takes no time to speak of, nothing shows.
        if (entries == null) return@LazyColumn
        val shown = filterHistory(entries, query)
        if (shown.isEmpty()) {
            item(key = "empty") {
                Text(
                    if (entries.isEmpty()) "还没有浏览记录" else "没有找到符合的浏览记录",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 16.dp),
                )
            }
        }
        groupHistory(shown).forEach { (group, inGroup) ->
            segment(group.label, inGroup, { it.tid }, { entry, shape, modifier ->
                HistoryRow(state, entry, group, shape, modifier, onAction)
            })
        }
    }
}

/**
 * A thread in 浏览记录, in the thread list's row: who started it and when, its title, its forum and when the user last
 * opened it, [group] being when that was. A tap opens it; a long press its last page.
 */
@Composable
internal fun HistoryRow(
    state: MainScreenState,
    entry: HistoryEntry,
    group: HistoryGroup,
    shape: Shape,
    modifier: Modifier,
    onAction: (MainAction) -> Unit,
) {
    CardRow(
        uid = entry.uid,
        author = entry.author,
        time = Utils.shortyTime(entry.postTime),
        title = entry.title,
        shape = shape,
        avatars = state.avatars,
        onClick = { onAction(MainAction.OpenHistory(entry)) },
        onLongClick = { onAction(MainAction.OpenHistory(entry, atLastPage = true)) },
        longClickLabel = "打开最后一页",
        modifier = modifier,
        selected = entry.tid == state.selected,
    ) {
        if (entry.forum.isNotEmpty()) Tag(entry.forum)
        Text(
            visitLabel(entry.visitTime, group),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
