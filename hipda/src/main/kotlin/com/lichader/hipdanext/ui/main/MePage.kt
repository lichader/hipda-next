package com.lichader.hipdanext.ui.main

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.setting.SettingRow

/** How many of 浏览记录's threads 我的 shows. */
internal const val RecentHistorySize = 3

/** 草稿's summary on 我的: "2 条没有发出 · 5 条草稿", a count of 0 left out; null with neither. */
internal fun draftsSummary(counts: DraftCounts): String? = listOfNotNull(
    "${counts.unsent} 条没有发出".takeIf { counts.unsent > 0 },
    "${counts.drafts} 条草稿".takeIf { counts.drafts > 0 },
).joinToString(" · ").ifEmpty { null }

/**
 * 我的 in the list's place: its heading; with an account, 我的回复, 我的帖子 and 草稿, the posts that did not go out in
 * a red badge; then the threads last opened, from 浏览记录, and 全部浏览记录. Everything here is on the device.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MePage(state: MainScreenState, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val direction = LocalLayoutDirection.current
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
                "我的",
                style = MaterialTheme.typography.displaySmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
            )
        }
        // The account's own posts and drafts, as the drawer had them: not without an account.
        if (state.account != null) {
            item(key = "mine") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(24.dp)),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    MeRow("我的回复", R.drawable.ic_comment) { onAction(MainAction.MyReplies) }
                    MeRow("我的帖子", R.drawable.ic_description) { onAction(MainAction.MyThreads) }
                    MeRow("草稿", R.drawable.ic_edit_note, draftsSummary(state.drafts), state.drafts.unsent) { onAction(MainAction.Drafts) }
                }
            }
        }
        item(key = "recent-label") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                Text(
                    "最近看过",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                )
                TextButton(onClick = { onAction(MainAction.AllHistory) }) { Text("全部浏览记录") }
            }
        }
        // Until the history is read, which takes no time to speak of, nothing shows.
        val entries = state.history ?: return@LazyColumn
        if (entries.isEmpty()) {
            item(key = "empty") {
                Text(
                    "还没有浏览记录",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp, top = 8.dp),
                )
            }
        }
        // As 浏览记录 draws them, each with when the user last opened it.
        val recent = groupHistory(entries.take(RecentHistorySize)).flatMap { (group, inGroup) -> inGroup.map { it to group } }
        segment(null, recent, { it.first.tid }, { (entry, group), shape, modifier ->
            HistoryRow(state, entry, group, shape, modifier, onAction)
        })
    }
}

/** A row of 我的 that opens a page: its icon, title and [summary], [unsent] in a red badge if any, and a chevron. */
@Composable
private fun MeRow(title: String, @DrawableRes icon: Int, summary: String? = null, unsent: Int = 0, onClick: () -> Unit) {
    SettingRow(title, Modifier.clickable(onClick = onClick), summary = summary, icon = icon, singleLineSummary = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (unsent > 0) {
                Badge(
                    Modifier
                        .padding(end = 8.dp)
                        .semantics { contentDescription = "$unsent 条没有发出" },
                ) { Text("$unsent") }
            }
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
