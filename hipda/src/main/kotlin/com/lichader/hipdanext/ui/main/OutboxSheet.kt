package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.OutboxEntry
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.utils.HiUtils
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What the outbox sheet does with a post. */
interface OutboxActions {
    fun check(id: Long)
    fun resend(id: Long)
    fun edit(id: Long)
    fun delete(id: Long)
}

/**
 * The outbox: the posts that did not go out, may not have, or are going out now, newest first. 检查 reads one forum page;
 * 重发 and 删除 ask first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OutboxSheet(entries: List<OutboxEntry>, checking: Set<Long>, actions: OutboxActions, onDismiss: () -> Unit) {
    var resending by remember { mutableStateOf<OutboxEntry?>(null) }
    var deleting by remember { mutableStateOf<OutboxEntry?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Text(
            "发件箱",
            style = MaterialTheme.typography.titleLargeEmphasized,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
        )
        if (entries.isEmpty()) {
            Text(
                "没有待处理的帖子",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(entries, key = { it.id }) { entry ->
                OutboxRow(
                    entry,
                    checking = entry.id in checking,
                    onCheck = { actions.check(entry.id) },
                    onResend = { resending = entry },
                    onEdit = {
                        onDismiss()
                        actions.edit(entry.id)
                    },
                    onDelete = { deleting = entry },
                )
                HorizontalDivider()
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
                    actions.resend(entry.id)
                }) { Text("重发") }
            },
            dismissButton = { TextButton(onClick = { resending = null }) { Text("取消") } },
        )
    }
    deleting?.let { entry ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除这条帖子？") },
            text = { Text("它将不再出现在发件箱里，没有改过的草稿也一起删除。") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    actions.delete(entry.id)
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } },
        )
    }
}

@Composable
private fun OutboxRow(
    entry: OutboxEntry,
    checking: Boolean,
    onCheck: () -> Unit,
    onResend: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val sending = entry.state == OutboxState.SENDING
    Column(Modifier.padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            "${target(entry)} · ${TIME.get()!!.format(Date(entry.time))}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(firstLine(entry), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            status(entry, checking),
            style = MaterialTheme.typography.bodyMedium,
            color = if (entry.state == OutboxState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
        )
        if (!sending) {
            FlowRow {
                if (entry.state == OutboxState.UNKNOWN) TextButton(onClick = onCheck, enabled = !checking) { Text("检查") }
                TextButton(onClick = onResend, enabled = !checking) { Text("重发") }
                TextButton(onClick = onEdit, enabled = !checking) { Text("编辑") }
                TextButton(onClick = onDelete, enabled = !checking) { Text("删除") }
            }
        }
    }
}

private val TIME = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue() = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
}

/** Where the post was going: the forum of a new thread, or the thread and floor of a reply or an edit. */
private fun target(entry: OutboxEntry): String {
    val draft = entry.draft
    val floor = if (draft.floor > 0) " ${draft.floor}#" else ""
    return when (draft.mode) {
        PostHelper.MODE_NEW_THREAD -> "在${HiUtils.getForumByFid(draft.fid)?.name ?: "论坛 ${draft.fid}"}发新帖"
        PostHelper.MODE_REPLY_POST -> "回复帖子 ${draft.tid}$floor${draft.floorAuthor?.let { " $it" }.orEmpty()}"
        PostHelper.MODE_QUOTE_POST -> "引用帖子 ${draft.tid}$floor${draft.floorAuthor?.let { " $it" }.orEmpty()}"
        PostHelper.MODE_EDIT_POST -> "编辑帖子 ${draft.tid}$floor"
        else -> "回复帖子 ${draft.tid}"
    }
}

/** A new thread's subject, or the first line of the post's text. */
private fun firstLine(entry: OutboxEntry): String {
    val draft = entry.draft
    if (draft.mode == PostHelper.MODE_NEW_THREAD && draft.subject.isNotBlank()) return draft.subject
    return draft.content.lineSequence().map(String::trim).firstOrNull { it.isNotEmpty() } ?: "（没有文字）"
}

private fun status(entry: OutboxEntry, checking: Boolean): String {
    val state = when {
        checking -> "正在检查…"
        entry.state == OutboxState.SENDING -> "正在发送…"
        entry.state == OutboxState.FAILED -> "没有发出"
        else -> "不确定是否发出"
    }
    val reason = entry.reason?.takeIf { it.isNotBlank() && it != state && !checking }
    return if (reason == null) state else "$state：$reason"
}
