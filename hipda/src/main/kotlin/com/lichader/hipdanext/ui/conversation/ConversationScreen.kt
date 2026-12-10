package com.lichader.hipdanext.ui.conversation

import android.content.ClipData
import android.content.ClipboardManager
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.ui.ConversationViewModel
import com.lichader.hipdanext.ui.OutgoingMessage
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.post.EmojiPanel
import com.lichader.hipdanext.ui.post.PostTextBox
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.ui.theme.font
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils

/** The test tag of the smiley panel. */
internal const val SMILEY_PANEL_TAG = "conversation_smileys"

/** What the conversation shows when it has no messages to show. */
private enum class Status { Loading, Shown, Empty, Failed, LoggedOut }

/** What the conversation screen asks its activity to do. */
internal class ConversationActions(
    val onBack: () -> Unit,
    val onUser: (uid: String, name: String) -> Unit,
    val onLink: (String) -> Unit,
    /** 清空短消息 is done: the activity closes. */
    val onCleared: () -> Unit,
)

/**
 * A private message conversation as chat bubbles: the other user's on the left with their avatar, the account's on
 * the right. At the bottom, the message being written with smileys and send, which counts down while the forum makes
 * the user wait; the smileys take the keyboard's place. On a half-folded phone, the conversation is above the hinge
 * and the writing below it. 清空短消息 is in the menu.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ConversationScreen(
    viewModel: ConversationViewModel,
    uid: String,
    author: String,
    settings: HiSettingsHelper,
    avatars: AvatarSource?,
    actions: ConversationActions,
) {
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val outgoing by viewModel.outgoing.collectAsStateWithLifecycle()
    val waitSeconds by viewModel.waitSeconds.collectAsStateWithLifecycle()
    val clearing by viewModel.clearing.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val ownUid = settings.uid.orEmpty()

    var status by rememberSaveable { mutableStateOf(if (messages.isEmpty()) Status.Loading else Status.Shown) }
    var panel by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var clearError by rememberSaveable { mutableStateOf<String?>(null) }
    var hasInput by remember { mutableStateOf(viewModel.input.isNotBlank()) }

    LaunchedEffect(viewModel) {
        // As before: the conversation loads when the screen opens without it.
        if (viewModel.messages.value.isEmpty()) viewModel.refresh()
        viewModel.events.collect { event ->
            when (event) {
                is ConversationViewModel.Event.Loaded -> status = if (event.empty && viewModel.messages.value.isEmpty()) Status.Empty else Status.Shown
                is ConversationViewModel.Event.LoadFailed -> {
                    if (viewModel.messages.value.isEmpty()) status = Status.Failed
                    UIUtils.toast(event.message)
                }
                ConversationViewModel.Event.NotLoggedIn -> status = Status.LoggedOut
                // Done, the screen closes; failed, the dialog says why and stays, to try again or cancel.
                is ConversationViewModel.Event.Cleared -> if (event.failed) clearError = event.message else actions.onCleared()
                is ConversationViewModel.Event.Message -> UIUtils.toast(event.text)
            }
        }
    }
    // The newest message is at the bottom, and shows.
    val count = messages.size + outgoing.size
    LaunchedEffect(count) { if (count > 0) listState.animateScrollToItem(count - 1) }

    val textColor = colors.onSurface.toArgb()
    val hintColor = colors.onSurfaceVariant.toArgb()
    val hint = stringResource(R.string.txt_quick_hint) + " · " + author
    val box = remember {
        PostTextBox(context).apply {
            background = null
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 5
            this.hint = hint
            setTextColor(textColor)
            setHintTextColor(hintColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.postTextSize.toFloat())
            setText(viewModel.input)
            doAfterTextChanged {
                viewModel.setInput(it.toString())
                hasInput = !it.isNullOrBlank()
            }
            // Tapping the text brings the keyboard back in the smileys' place.
            setOnClickListener { panel = false }
        }
    }
    val send = {
        val text = box.text.toString()
        if (viewModel.send(text)) box.setText("")
    }

    val imeBottom = WindowInsets.ime.getBottom(density)
    var keyboardHeight by rememberSaveable { mutableIntStateOf(0) }
    SideEffect { if (imeBottom > keyboardHeight) keyboardHeight = imeBottom }
    val panelHeight = if (keyboardHeight > 0) with(density) { keyboardHeight.toDp() } else 280.dp
    val tabletop = currentWindowLayout() == WindowLayout.Tabletop

    BackHandler(enabled = panel) { panel = false }

    Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            TopBar(uid, author, avatars, actions, onClear = { confirmClear = true })
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    count > 0 -> LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(messages) { message ->
                            Received(message, mine = message.uid == ownUid, settings, avatars, actions)
                        }
                        items(outgoing) { message ->
                            Sent(message, settings, onResend = { viewModel.resend(message) })
                        }
                    }
                    status == Status.Loading -> LoadingIndicator(Modifier.align(Alignment.Center))
                    status == Status.LoggedOut -> Notice("未登录")
                    status == Status.Failed -> Notice("加载失败", "重试") {
                        status = Status.Loading
                        viewModel.refresh()
                    }
                    else -> Notice("还没有短消息")
                }
            }
            // Half-folded, the writing has the half below the hinge.
            Column(if (tabletop) Modifier.weight(1f) else Modifier) {
                InputBar(
                    panel = panel,
                    canSend = hasInput && waitSeconds == 0 && outgoing.none { it.status == OutgoingMessage.Status.Sending },
                    waitSeconds = waitSeconds,
                    onSmileys = {
                        if (panel) {
                            panel = false
                            box.showKeyboard()
                        } else {
                            box.requestFocus()
                            box.hideKeyboard()
                            panel = true
                        }
                    },
                    onSend = send,
                ) {
                    AndroidView(factory = { box }, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
                }
                if (panel) {
                    EmojiPanel(
                        onSmiley = box::input,
                        onBackspace = box::backspace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (tabletop) Modifier.weight(1f) else Modifier.height(panelHeight))
                            .testTag(SMILEY_PANEL_TAG),
                    )
                } else {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.union(WindowInsets.navigationBars)))
                }
            }
        }
    }

    if (confirmClear || clearing) {
        val close = {
            confirmClear = false
            clearError = null
        }
        AlertDialog(
            // It stays while clearing.
            onDismissRequest = { if (!clearing) close() },
            title = { Text("清空短消息？") },
            text = {
                Column {
                    Text("确认清空所有与用户 $author 的短消息？\n\n注意：此操作不可恢复。")
                    clearError?.let { Text(it, color = colors.error, modifier = Modifier.padding(top = 12.dp)) }
                }
            },
            confirmButton = {
                TextButton(enabled = !clearing, onClick = {
                    clearError = null
                    viewModel.clear()
                }) { Text(if (clearing) "正在清空…" else "清空", color = if (clearing) Color.Unspecified else colors.error) }
            },
            dismissButton = { TextButton(enabled = !clearing, onClick = close) { Text("取消") } },
        )
    }
}

@Composable
private fun TopBar(uid: String, author: String, avatars: AvatarSource?, actions: ConversationActions, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var menu by remember { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 12.dp),
    ) {
        Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
            IconButton(onClick = actions.onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp)
                .clickable(onClickLabel = "查看用户信息") { actions.onUser(uid, author) }
                .padding(4.dp),
        ) {
            Avatar(uid, author, 36.dp, avatars)
            Text(
                author,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("清空短消息") }, onClick = {
                    menu = false
                    onClear()
                })
            }
        }
    }
}

@Composable
private fun Notice(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** The post text size, as the old screen drew messages, with lines one and a half times its size apart. */
@Composable
private fun messageStyle(settings: HiSettingsHelper) =
    TextStyle(fontFamily = MaterialTheme.typography.font, fontSize = settings.postTextSize.sp, lineHeight = 1.5.em)

private val TheirShape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp)
private val MyShape = RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomEnd = 20.dp, bottomStart = 20.dp)

/** A message of the conversation: the other user's on the left, with their avatar; the account's on the right. */
@Composable
private fun Received(message: ListItem, mine: Boolean, settings: HiSettingsHelper, avatars: AvatarSource?, actions: ConversationActions) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val links = TextLinkStyles(SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline))
    val words = remember(message.info, links) { messageText(message.info.orEmpty(), links, actions.onLink) }
    val copy = {
        val text = Utils.fromHtmlAndStrip(message.info.orEmpty())
        if (text.isNotEmpty()) {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("SMS CONTENT FROM HiPDA", text))
            UIUtils.toast("内容已复制")
        } else {
            UIUtils.toast("内容为空")
        }
    }
    Row(
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (!mine) {
            Avatar(
                message.uid.orEmpty(), message.author.orEmpty(), 36.dp, avatars,
                modifier = Modifier.clickable(onClickLabel = "查看用户信息") { actions.onUser(message.uid.orEmpty(), message.author.orEmpty()) },
            )
            Spacer(Modifier.size(8.dp))
        }
        Bubble(
            mine = mine,
            time = Utils.shortyTime(message.time),
            unread = message.isNew,
            menu = listOf("复制内容" to copy),
        ) {
            Text(words.text, style = messageStyle(settings), color = if (mine) colors.onPrimaryContainer else colors.onSurface, inlineContent = words.smileys)
        }
    }
}

/** A message sent from this screen: on its way, sent, or failed, when it can be sent again. */
@Composable
private fun Sent(message: OutgoingMessage, settings: HiSettingsHelper, onResend: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val copy = {
        context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("SMS CONTENT FROM HiPDA", message.text))
        UIUtils.toast("内容已复制")
    }
    val failed = message.status == OutgoingMessage.Status.Failed
    Row(horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        if (message.status == OutgoingMessage.Status.Sending) {
            CircularProgressIndicator(
                strokeWidth = 2.dp,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(16.dp)
                    .semantics { contentDescription = "正在发送" },
            )
        }
        Bubble(
            mine = true,
            time = if (failed) "发送失败" else Utils.shortyTime(message.time),
            failed = failed,
            menu = listOfNotNull("复制内容" to copy, if (failed) "重新发送" to onResend else null),
        ) {
            Text(message.text, style = messageStyle(settings), color = colors.onPrimaryContainer)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    mine: Boolean,
    time: String,
    menu: List<Pair<String, () -> Unit>>,
    unread: Boolean = false,
    failed: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(0.8f),
    ) {
        Box {
            Surface(
                shape = if (mine) MyShape else TheirShape,
                color = if (mine) colors.primaryContainer else colors.surfaceContainerLowest,
                modifier = Modifier
                    .combinedClickable(onClickLabel = null, onLongClickLabel = "消息操作", onLongClick = { showMenu = true }, onClick = {})
                    .semantics { if (unread) stateDescription = "未读" },
            ) {
                Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) { content() }
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                menu.forEach { (label, action) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = {
                        showMenu = false
                        action()
                    })
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, start = 6.dp, end = 6.dp)) {
            if (unread) {
                Box(
                    Modifier
                        .padding(end = 6.dp)
                        .size(8.dp)
                        .background(colors.primary, CircleShape),
                )
            }
            Text(time, style = MaterialTheme.typography.bodySmall, color = if (failed) colors.error else colors.onSurfaceVariant)
        }
    }
}

/** The message being written, with smileys on the left and send on the right, which counts down while it must wait. */
@Composable
private fun InputBar(
    panel: Boolean,
    canSend: Boolean,
    waitSeconds: Int,
    onSmileys: () -> Unit,
    onSend: () -> Unit,
    text: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        IconButton(onClick = onSmileys) {
            Icon(painterResource(if (panel) R.drawable.ic_keyboard else R.drawable.ic_mood), contentDescription = if (panel) "键盘" else "表情")
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainerLowest,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp),
        ) {
            Box(contentAlignment = Alignment.CenterStart) { text() }
        }
        FilledIconButton(
            onClick = onSend,
            enabled = canSend,
            modifier = Modifier
                .padding(start = 8.dp)
                .semantics {
                    contentDescription = "发送"
                    if (waitSeconds > 0) stateDescription = "$waitSeconds 秒后可以发送"
                },
        ) {
            if (waitSeconds > 0) Text("$waitSeconds") else Icon(painterResource(R.drawable.ic_send), contentDescription = null)
        }
    }
}
