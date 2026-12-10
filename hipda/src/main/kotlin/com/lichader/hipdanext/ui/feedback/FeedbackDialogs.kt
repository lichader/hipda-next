package com.lichader.hipdanext.ui.feedback

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.feedback.CrashReport
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import java.io.File
import java.util.Date

// Reporting crashes and 意见反馈 as GitHub issues (docs/feedback.md), and 应用错误日志, over FeedbackViewModel.

/** Opens the crash form filled in with [report]. */
private fun report(context: Context, report: CrashReport) = UIUtils.openUrlInApp(context, report.issueUrl())

private fun copy(context: Context, label: String, text: String, done: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    UIUtils.toast(done)
}

/** 应用上次意外退出: offers to report the crash at the launch after it, or to copy it to post elsewhere. */
@Composable
fun CrashQuestionDialog(report: CrashReport, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("应用上次意外退出") },
        text = { Text("HiPDA Next 上次意外退出，报告这个问题可以帮助修复它。\n\n报告会在 GitHub 打开一个填好的问题表单，提交前可以看到并修改全部内容。") },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                report(context, report)
            }) { Text("报告") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onDismiss()
                    copy(context, "HiPDA Next 崩溃报告", report.text(), "报告已复制")
                }) { Text("复制报告") }
                TextButton(onClick = onDismiss) { Text("不用了") }
            }
        },
    )
}

/** 意见反馈's question: whether to attach the recent [crash]'s log. */
@Composable
fun FeedbackQuestionDialog(crash: RecentCrash, onAnswer: (attach: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("意见反馈") },
        text = { Text("应用在 ${Utils.formatDate(Date(crash.crashed), "MM-dd HH:mm")} 崩溃过一次。要把这次的错误日志附在反馈里吗？") },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text("附上") } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text("不附上") } },
    )
}

/** 应用错误日志: the crash logs, newest first; tapping one opens it, swiping one away deletes it. Without any, it says so. */
@Composable
fun CrashLogsDialog(logs: List<File>, onOpen: (File) -> Unit, onDelete: (File) -> Unit, onDismiss: () -> Unit) {
    if (logs.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            text = { Text("没有应用错误日志") },
            confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pref_crash_logs)) },
        text = {
            LazyColumn {
                // Each row is its file's, so a tap opens its own log whatever was deleted before it.
                items(logs, key = { it.path }) { log ->
                    SwipeToDismissBox(rememberSwipeToDismissBoxState(), backgroundContent = {}, onDismiss = { onDelete(log) }) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onOpen(log) },
                        ) {
                            Text(log.name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("确定") } },
    )
}

/** A crash log, with 报告 for a crash the question at launch didn't offer (docs/feedback.md). */
@Composable
fun CrashLogDialog(log: OpenedLog, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        // A file's name, smaller than a title, so it fits on one line.
        title = { Text(log.name, style = MaterialTheme.typography.titleMedium) },
        text = { SelectionContainer(Modifier.verticalScroll(rememberScrollState())) { Text(log.content) } },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                report(context, CrashReport.parse(log.content))
            }) { Text("报告") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    onDismiss()
                    copy(context, "HiPDA Next 错误日志", log.content, "内容已复制")
                }) { Text("复制") }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}
