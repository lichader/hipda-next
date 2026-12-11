package com.lichader.hipdanext.ui.post

import android.content.ClipData
import android.content.ClipboardManager
import android.view.Gravity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.UIUtils
import kotlinx.coroutines.launch

/** The test tag of the 发起投票 chip. */
internal const val POLL_SWITCH_TAG = "poll_switch"

/** The test tag of the smiley panel. */
internal const val EMOJI_PANEL_TAG = "emoji_panel"


/**
 * The post editor, full screen: 发表 at the top right, which counts down while the forum makes the user wait; the
 * subject, thread type and quoted post where the post has them; the text; and under it the uploaded images and a
 * toolbar with smileys and images, just above the keyboard. The smileys take the keyboard's place, as in chat apps.
 */
@Composable
internal fun EditorScreen(
    viewModel: PostViewModel,
    settings: HiSettingsHelper,
    onPickImages: () -> Unit,
    onUploadFailed: (message: String, detail: String?) -> Unit,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val keyboard = LocalSoftwareKeyboardController.current
    val subjectFocus = remember { FocusRequester() }
    val close by rememberUpdatedState(onClose)
    val uploadFailed by rememberUpdatedState(onUploadFailed)

    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var choosingType by rememberSaveable { mutableStateOf(false) }
    var showingQuote by rememberSaveable { mutableStateOf(false) }

    // The post's images show in the text as 图片 N blocks; the box follows the text where the editor changes it, and the
    // post when the pane beside a thread goes on to another.
    val input = rememberPostInput(viewModel, state, settings.postTextSize, onFocusLost = viewModel::saveDraft) {
        gravity = Gravity.TOP or Gravity.START
        isVerticalScrollBarEnabled = true
        UIUtils.setLineSpacing(this)
    }
    val box = input.box
    // As before: a new thread starts with its subject, anything else with the text, the keyboard open.
    LaunchedEffect(Unit) {
        if (input.panel) return@LaunchedEffect
        if (state.mode == PostHelper.MODE_NEW_THREAD && state.subject.isEmpty()) {
            subjectFocus.requestFocus()
            keyboard?.show()
        } else {
            box.post { box.showKeyboard() }
        }
    }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PostViewModel.Event.Message -> UIUtils.toast(event.text)
                is PostViewModel.Event.LoadFailed -> scope.launch {
                    val result = snackbar.showSnackbar("收集信息失败 : ${event.message}", actionLabel = "重试", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.load()
                }
                is PostViewModel.Event.UploadFailed -> uploadFailed(event.message, event.detail)
                PostViewModel.Event.Sent -> close()
                PostViewModel.Event.DraftRestored -> scope.launch {
                    val result = snackbar.showSnackbar("已恢复上次的草稿", actionLabel = "清空", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.clearDraft()
                }
            }
        }
    }

    // Back leaves at once, what was written kept as a draft as the editor goes; with the smileys open, it closes them
    // first (SmileysOrKeyboard).

    // A surface, so the text and icons on it take its content colour in both themes.
    Surface(color = colors.surfaceContainer, modifier = Modifier.fillMaxSize()) {
        Box {
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
            ) {
                TopBar(
                    state,
                    onBack = onClose,
                    onSend = {
                        box.hideKeyboard()
                        viewModel.send()
                    },
                    onDrafts = viewModel::showDrafts,
                    onDelete = { confirmDelete = true },
                )
                if (state.loading) {
                    LinearProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 2.dp),
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (state.showSubject) {
                        OutlinedTextField(
                            value = state.subject,
                            onValueChange = viewModel::setSubject,
                            placeholder = { Text("主题") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = colors.surfaceContainerLowest,
                                unfocusedContainerColor = colors.surfaceContainerLowest,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(subjectFocus)
                                // The smileys go into the text only.
                                .onFocusChanged { if (it.isFocused) input.panel = false },
                        )
                    }
                    if (state.types.isNotEmpty() || state.mode == PostHelper.MODE_NEW_THREAD) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (state.types.isNotEmpty()) {
                                AssistChip(
                                    onClick = { choosingType = true },
                                    label = { Text("分类：" + state.types[state.typeId].orEmpty()) },
                                )
                            }
                            if (state.mode == PostHelper.MODE_NEW_THREAD) {
                                FilterChip(
                                    selected = state.poll != null,
                                    onClick = { viewModel.setPollEnabled(state.poll == null) },
                                    label = { Text("发起投票") },
                                    modifier = Modifier.testTag(POLL_SWITCH_TAG),
                                )
                            }
                        }
                    }
                    state.poll?.let { poll -> PollSection(poll, state.pollFields, viewModel::setPoll) }
                    state.quote?.let { quote -> QuoteCard(state, quote) { showingQuote = true } }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLowest,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        SmileyTextBox(
                            input,
                            hint = "内容",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (state.images.isNotEmpty() || state.failedImages.isNotEmpty() || state.upload != null) {
                    Images(state, onInsert = viewModel::insertImage, onRetry = viewModel::retryImage)
                    ImageSize(original = state.originalImages, onChange = viewModel::setOriginalImages)
                }
                Toolbar(
                    input,
                    uploading = state.upload != null,
                    onImages = { if (viewModel.canUploadImages()) onPickImages() },
                )
                SmileysOrKeyboard(input, EMOJI_PANEL_TAG)
            }
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
                    .padding(bottom = 64.dp),
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除本帖？") },
            text = { Text("确认删除发表的内容吗？\n\n注意：此操作不可恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.send(delete = true)
                }) { Text("删除", color = colors.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
    UnusedImagesDialog(state, viewModel)
    SessionExpiredSheet(state, viewModel, settings)
    if (choosingType) {
        TypesDialog(state, onChoose = {
            choosingType = false
            viewModel.chooseType(it)
        }, onDismiss = { choosingType = false })
    }
    if (showingQuote) {
        val quote = state.quote.orEmpty()
        AlertDialog(
            onDismissRequest = { showingQuote = false },
            title = { Text("${state.floor}# ${state.floorAuthor.orEmpty()}") },
            text = {
                SelectionContainer(Modifier.verticalScroll(rememberScrollState())) { Text(quote) }
            },
            confirmButton = { TextButton(onClick = { showingQuote = false }) { Text("关闭") } },
            dismissButton = {
                TextButton(onClick = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("COPY FROM HiPDA", quote))
                    UIUtils.toast("内容已复制")
                }) { Text("复制") }
            },
        )
    }
    state.drafts?.let { drafts -> DraftsDialog(drafts, onRestore = viewModel::restoreDraft, onDismiss = viewModel::closeDrafts) }
}


/** The screen's title: what is being written. */
private fun title(state: EditorState): String = when (state.mode) {
    PostHelper.MODE_REPLY_THREAD -> "回复帖子"
    PostHelper.MODE_REPLY_POST -> "回复 ${state.floor}# ${state.floorAuthor.orEmpty()}"
    PostHelper.MODE_QUOTE_POST -> "引用 ${state.floor}# ${state.floorAuthor.orEmpty()}"
    PostHelper.MODE_NEW_THREAD -> "发表 · ${HiUtils.getForumByFid(state.fid)?.name.orEmpty()}"
    PostHelper.MODE_EDIT_POST -> "编辑"
    else -> "回复"
}

@Composable
private fun TopBar(state: EditorState, onBack: () -> Unit, onSend: () -> Unit, onDrafts: () -> Unit, onDelete: () -> Unit) {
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
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
            }
        }
        Text(
            title(state),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("恢复输入内容") }, onClick = {
                    menu = false
                    onDrafts()
                })
                if (state.mode == PostHelper.MODE_EDIT_POST) {
                    DropdownMenuItem(text = { Text("删除本帖") }, enabled = state.deletable, onClick = {
                        menu = false
                        onDelete()
                    })
                }
            }
        }
        val waiting = state.waitSeconds > 0
        Button(
            onClick = onSend,
            enabled = !waiting && state.upload == null,
            modifier = Modifier
                .padding(start = 4.dp)
                .semantics {
                    contentDescription = "发表"
                    if (waiting) stateDescription = "${state.waitSeconds} 秒后可以发表"
                },
        ) {
            Text(if (waiting) "${state.waitSeconds} 秒" else "发表")
        }
    }
}

/** The post replied to or quoted, two lines of it; a tap shows all of it. */
@Composable
private fun QuoteCard(state: EditorState, quote: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("${state.floor}# ${state.floorAuthor.orEmpty()}", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            Text(quote, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}


/** Just above the keyboard: the smileys, or back to the keyboard while they show, and images to upload. */
@Composable
private fun Toolbar(input: SmileyInput, uploading: Boolean, onImages: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp),
    ) {
        SmileyToggle(input)
        IconButton(onClick = onImages, enabled = !uploading) {
            Icon(painterResource(R.drawable.ic_add_photo), contentDescription = "上传图片")
        }
    }
}
