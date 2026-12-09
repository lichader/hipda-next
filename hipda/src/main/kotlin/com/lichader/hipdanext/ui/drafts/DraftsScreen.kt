package com.lichader.hipdanext.ui.drafts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.ui.main.Tag
import com.lichader.hipdanext.ui.main.segment
import com.lichader.hipdanext.utils.HiUtils
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** What the drafts' page asks for. */
sealed interface DraftsAction {
    data object Close : DraftsAction

    /** Goes on with [draft]: in its thread, or for a new thread in the editor. */
    data class Open(val draft: Draft) : DraftsAction
    data class Delete(val draft: Draft) : DraftsAction

    /** 检查, 重发 (once the user confirmed it), 编辑 and 删除 (confirmed too) of post [id] in the outbox. */
    data class Check(val id: Long) : DraftsAction
    data class Resend(val id: Long) : DraftsAction
    data class Edit(val id: Long) : DraftsAction
    data class DeleteUnsent(val id: Long) : DraftsAction
}

private val ContentWidth = 600.dp

/**
 * 草稿: the posts that did not go out or may not have, with 删除, 编辑, 重发 and for those that may have gone 检查, then
 * the drafts, each with what it is, where it goes, its start and when it was last changed. A draft opens where it
 * goes on; the bin beside it deletes it. Nothing here asks the forum anything until 检查 or 重发 is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DraftsScreen(
    state: DraftsViewModel.UiState,
    snackbar: SnackbarHostState,
    /** Now, for the drafts' times. */
    now: Long = System.currentTimeMillis(),
    onAction: (DraftsAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var resending by remember { mutableStateOf<OutboxEntry?>(null) }
    var deleting by remember { mutableStateOf<OutboxEntry?>(null) }
    Scaffold(
        containerColor = colors.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("草稿") },
                navigationIcon = {
                    IconButton(onClick = { onAction(DraftsAction.Close) }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainer),
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), Alignment.TopCenter) {
            LazyColumn(
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                modifier = Modifier.widthIn(max = ContentWidth).fillMaxWidth(),
            ) {
                if (!state.loaded) return@LazyColumn
                if (state.unsent.isEmpty() && state.drafts.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "没有草稿",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(top = 48.dp, bottom = 8.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                if (state.unsent.isNotEmpty()) {
                    segment("没有发出 · ${state.unsent.size}", state.unsent, key = { "unsent-${it.id}" }, row = { entry, shape, modifier ->
                        Surface(shape = shape, color = colors.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
                            UnsentRow(
                                entry,
                                checking = entry.id in state.checking,
                                onCheck = { onAction(DraftsAction.Check(entry.id)) },
                                onResend = { resending = entry },
                                onEdit = { onAction(DraftsAction.Edit(entry.id)) },
                                onDelete = { deleting = entry },
                            )
                        }
                    })
                }
                if (state.drafts.isNotEmpty()) {
                    if (state.unsent.isNotEmpty()) item(key = "gap") { Spacer(Modifier.size(8.dp)) }
                    segment("草稿 · ${state.drafts.size}", state.drafts, key = { "draft-${it.key}" }, row = { draft, shape, modifier ->
                        Surface(shape = shape, color = colors.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
                            DraftRow(draft, now, onOpen = { onAction(DraftsAction.Open(draft)) }, onDelete = { onAction(DraftsAction.Delete(draft)) })
                        }
                    })
                }
                item(key = "note") {
                    Text(
                        "草稿只存在这台手机上，跟着当前账号。30 天没有改动会自动删除。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp),
                    )
                }
            }
        }
    }
    resending?.let { entry ->
        AlertDialog(
            onDismissRequest = { resending = null },
            title = { Text("重发这条帖子？") },
            text = {
                Text(
                    if (entry.state == OutboxState.UNKNOWN) {
                        "上次可能已经发出。如果已经发出，重发会出现两条一样的帖子。建议先点“检查”。"
                    } else {
                        "如果上次其实已经发出，重发会出现两条一样的帖子。"
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    resending = null
                    onAction(DraftsAction.Resend(entry.id))
                }) { Text("重发") }
            },
            dismissButton = { TextButton(onClick = { resending = null }) { Text("取消") } },
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这条帖子？") },
            text = { Text("它将不再出现在没有发出的帖子里，没有改过的草稿也一起删除。") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    onAction(DraftsAction.DeleteUnsent(entry.id))
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun UnsentRow(
    entry: OutboxEntry,
    checking: Boolean,
    onCheck: () -> Unit,
    onResend: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val draft = entry.draft
    Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (entry.state) {
                OutboxState.FAILED -> Tag("没有发出", colors.errorContainer, colors.onErrorContainer)
                OutboxState.UNKNOWN -> Tag("不确定是否发出")
                OutboxState.SENDING -> Tag("正在发送")
            }
            Text(unsentPlace(draft), style = Small, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(title(draft), style = Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(preview(draft.content), style = Body, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (entry.state == OutboxState.UNKNOWN) {
            Text(
                if (checking) "正在检查…" else "可能已经发出。重发前先点“检查”，以免发两遍。",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = colors.onSurfaceVariant,
            )
        }
        if (entry.state != OutboxState.SENDING) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDelete, enabled = !checking) { Text("删除") }
                TextButton(onClick = onEdit, enabled = !checking) { Text("编辑") }
                TextButton(onClick = onResend, enabled = !checking) { Text("重发") }
                if (entry.state == OutboxState.UNKNOWN) TextButton(onClick = onCheck, enabled = !checking) { Text("检查") }
            }
        }
    }
}

@Composable
private fun DraftRow(draft: Draft, now: Long, onOpen: () -> Unit, onDelete: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.clickable(onClick = onOpen).padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag(kind(draft))
                Text(place(draft), style = Small, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(title(draft), style = Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(preview(draft.content), style = Body, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (draft.images.isNotEmpty()) Extra(R.drawable.ic_image, "${draft.images.size} 张图片")
                draft.poll?.takeIf { !it.isBlank }?.let { Extra(R.drawable.ic_poll, "投票 ${it.filled.size} 个选项") }
                Text(time(draft.time, now), style = Small, color = colors.onSurfaceVariant)
            }
        }
        IconButton(onClick = onDelete) {
            Icon(painterResource(R.drawable.ic_delete), contentDescription = "删除草稿", tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** What a draft has besides its words: its pictures or its poll. */
@Composable
private fun Extra(icon: Int, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
        Text(text, style = Small, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val Small @Composable get() = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp)
private val Title @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
private val Body @Composable get() = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp)

/** 新帖, 编辑, or 回复 for a reply of any kind. */
internal fun kind(draft: Draft): String = when (draft.mode) {
    PostHelper.MODE_NEW_THREAD -> "新帖"
    PostHelper.MODE_EDIT_POST -> "编辑"
    else -> "回复"
}

/** The name of the forum [draft] goes to, as it was saved or else from its ID; null if neither tells it. */
private fun forum(draft: Draft): String? = draft.forumName?.takeIf { it.isNotBlank() } ?: HiUtils.getForumByFid(draft.fid)?.name

/** Where a draft goes, after its kind: the floor and its author, 回复楼主, or for a new thread the forum. */
internal fun place(draft: Draft): String {
    val forum = forum(draft)
    val floor = "#${draft.floor}".takeIf { draft.floor > 0 }
    val where = when (draft.mode) {
        PostHelper.MODE_NEW_THREAD -> return forum ?: "论坛 ${draft.fid}"
        PostHelper.MODE_REPLY_POST -> listOfNotNull(floor, draft.floorAuthor).joinToString(" ").ifEmpty { "回复帖子" }
        PostHelper.MODE_QUOTE_POST -> listOfNotNull("引用", floor, draft.floorAuthor).joinToString(" ")
        PostHelper.MODE_EDIT_POST -> floor ?: "编辑帖子"
        else -> "回复楼主"
    }
    return listOfNotNull(where, forum).joinToString(" · ")
}

/** Where a post that did not go out was going: its kind, the floor, and the forum. */
internal fun unsentPlace(draft: Draft): String {
    val forum = forum(draft)
    val floor = "#${draft.floor}".takeIf { draft.floor > 0 }
    val what = when (draft.mode) {
        PostHelper.MODE_NEW_THREAD -> "新帖"
        PostHelper.MODE_EDIT_POST -> listOfNotNull("编辑", floor).joinToString(" ")
        PostHelper.MODE_QUOTE_POST -> listOfNotNull("引用", floor).joinToString(" ")
        PostHelper.MODE_REPLY_POST -> listOfNotNull("回复", floor).joinToString(" ")
        else -> "回复楼主"
    }
    return listOfNotNull(what, forum).joinToString(" · ")
}

/** A new thread's subject, or the title of the thread a reply or an edit is in; drafts saved before titles were kept name the thread. */
internal fun title(draft: Draft): String = when (draft.mode) {
    PostHelper.MODE_NEW_THREAD -> draft.subject.ifBlank { "（没有标题）" }
    else -> draft.threadTitle?.takeIf { it.isNotBlank() } ?: draft.subject.ifBlank { "帖子 ${draft.tid.orEmpty()}" }
}

private val Quotes = Regex("""\[quote].*?\[/quote]""", RegexOption.DOT_MATCHES_ALL)
private val Images = Regex("""\[(attachimg|attach|img)].*?\[/\1]""", RegexOption.DOT_MATCHES_ALL)
private val Tags = Regex("""\[/?[a-zA-Z]+(=[^\]]*)?]""")

// Android's regular expressions want a closing brace escaped.
private val Smileys = Regex("""\{:[^}]*:\}""")

/** The words of [content], without quotes, images, smileys and tags. */
internal fun preview(content: String): String = content
    .replace(Quotes, "")
    .replace(Images, "")
    .replace(Tags, "")
    .replace(Smileys, "")
    .lineSequence()
    .map(String::trim)
    .filter(String::isNotEmpty)
    .joinToString("\n")
    .ifEmpty { "（没有文字）" }

/** When a draft was last changed: 刚刚, 10 分钟前, 今天 or 昨天 with the time, or the day. */
internal fun time(time: Long, now: Long): String {
    val minutes = (now - time) / 60_000
    if (minutes < 1) return "刚刚"
    if (minutes < 60) return "$minutes 分钟前"
    val then = Calendar.getInstance().apply { timeInMillis = time }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    fun format(pattern: String) = SimpleDateFormat(pattern, Locale.CHINA).format(Date(time))
    val sameYear = then.get(Calendar.YEAR) == today.get(Calendar.YEAR)
    val days = today.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && days == 0 -> format("今天 HH:mm")
        sameYear && days == 1 -> format("昨天 HH:mm")
        sameYear -> format("M月d日")
        else -> format("yyyy年M月d日")
    }
}
