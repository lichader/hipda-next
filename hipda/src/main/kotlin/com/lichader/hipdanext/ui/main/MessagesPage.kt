package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.forum.lists.ListItem as Message
import com.lichader.hipdanext.utils.Utils

/** 消息's two lists. */
enum class MessageList(val label: String) { Sms("短消息"), Notices("信息提醒") }

/** 消息: the list shown, its items as far as they are loaded, and whether it is loading or whole. */
data class MessagesPage(
    val list: MessageList = MessageList.Sms,
    val items: List<Message> = emptyList(),
    val loading: Boolean = false,
    val complete: Boolean = false,
    /** New notices the forum counts that the list hasn't shown yet. */
    val newNotices: Int = 0,
)

/** 写短消息, while it is open: the recipient's username and the message as typed, and whether it is being sent. */
data class SmsDialog(val recipient: String = "", val content: String = "", val sending: Boolean = false)

/** What a notice says beyond its title, as plain text. */
internal fun Message.text(): String = info?.let { Utils.fromHtmlAndStrip(it).toString().trim() }.orEmpty()

/** The items whose sender, title or text has [query] in it, all of them for a blank query. */
internal fun filterMessages(items: List<Message>, query: String): List<Message> {
    val words = query.trim()
    if (words.isEmpty()) return items
    return items.filter { item -> listOfNotNull(item.author, item.title, item.text()).any { it.contains(words, ignoreCase = true) } }
}

/**
 * 消息 in the list's place: its heading, buttons that switch between 短消息 and 信息提醒, then the conversations or the
 * notices whose sender, title or text has [query] in it. Unread ones have a dot and a bold title.
 */
@Composable
internal fun MessagesList(state: MainScreenState, query: String, contentPadding: PaddingValues, onAction: (MainAction) -> Unit) {
    val page = state.messages
    val listState = rememberLazyListState()
    val shown = remember(page.items, query) { filterMessages(page.items, query) }
    RefreshFrame(page.loading, contentPadding, onRefresh = { onAction(MainAction.RefreshMessages) }) {
        // Room at the end for 写短消息 above the navigation bar too, so neither covers the last item.
        PageList(listState, contentPadding.calculateBottomPadding(), endRoom = 96.dp) {
            headingItem("消息")
            item(key = "lists") {
                val lists = MessageList.entries
                ConnectedButtons(lists.map { it.label }, lists.indexOf(page.list)) { onAction(MainAction.SwitchMessages(lists[it])) }
            }
            if (page.list == MessageList.Notices && page.items.isNotEmpty()) {
                item(key = "all-read") {
                    Box(Modifier.fillMaxWidth(), Alignment.CenterEnd) {
                        TextButton(
                            onClick = { onAction(MainAction.MarkNoticesRead) },
                            enabled = page.newNotices > 0 || page.items.any { it.isNew },
                        ) { Text("全部标为已读") }
                    }
                }
            }
            if (page.items.isEmpty() && page.loading) {
                loadingItem("loading")
                return@PageList
            }
            if (shown.isEmpty() && !page.loading) {
                emptyItem(if (page.items.isEmpty()) "没有${page.list.label}" else "没有找到符合的消息")
            }
            if (shown.isNotEmpty()) {
                // The buttons above say which list it is.
                segment(null, shown, null, { item, shape, modifier ->
                    val text = remember(item.info) { item.text() }
                    CardRow(
                        uid = item.from ?: item.author.orEmpty(),
                        author = item.author,
                        time = Utils.shortyTime(item.time),
                        title = item.title.orEmpty(),
                        shape = shape,
                        avatars = state.avatars,
                        onClick = { onAction(MainAction.OpenMessage(item)) },
                        // As the old list's long press: a notice's last page, or the post it is about.
                        onLongClick = { onAction(MainAction.OpenMessage(item, atLastPage = true)) }.takeIf { page.list == MessageList.Notices },
                        longClickLabel = "打开最后一页".takeIf { page.list == MessageList.Notices },
                        modifier = modifier,
                        unread = "未读".takeIf { item.isNew },
                        details = if (text.isEmpty()) null else {
                            {
                                Text(
                                    text,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        },
                    )
                })
            }
            if (page.loading && page.items.isNotEmpty()) loadingItem("loading-more", more = true)
        }
    }
    // A search only filters what is loaded: no more pages are asked for while it is on.
    LoadMoreNearTheEnd(listState, page.loading, page.items.size, enabled = !page.complete && query.isBlank()) {
        onAction(MainAction.LoadMoreMessages)
    }
}

/** 写短消息, as the old message list's: to a username, and sent when both are filled in. */
@Composable
internal fun SendSmsDialog(dialog: SmsDialog, onAction: (MainAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!dialog.sending) onAction(MainAction.CloseSmsDialog) },
        title = { Text("发送短消息") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dialog.recipient,
                    onValueChange = { onAction(MainAction.EditSms(it, dialog.content)) },
                    label = { Text("收件人") },
                    singleLine = true,
                    enabled = !dialog.sending,
                )
                OutlinedTextField(
                    value = dialog.content,
                    onValueChange = { onAction(MainAction.EditSms(dialog.recipient, it)) },
                    label = { Text("内容") },
                    minLines = 3,
                    enabled = !dialog.sending,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAction(MainAction.SendSms) },
                enabled = !dialog.sending && dialog.recipient.isNotBlank() && dialog.content.isNotBlank(),
            ) { Text(if (dialog.sending) "正在发送..." else "发送") }
        },
        dismissButton = {
            TextButton(onClick = { onAction(MainAction.CloseSmsDialog) }, enabled = !dialog.sending) { Text("取消") }
        },
    )
}
