package com.lichader.hipdanext.ui.post

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.db.Content
import com.lichader.hipdanext.ui.EditorImage
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.FailedImage
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.ui.main.ConnectedButtons
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.UIUtils
import kotlinx.coroutines.launch

/** The test tag of the 发起投票 chip. */
internal const val POLL_SWITCH_TAG = "poll_switch"

/** The test tag of the smiley panel. */
internal const val EMOJI_PANEL_TAG = "emoji_panel"

private val THUMBNAIL_SIZE = 88.dp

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
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val keyboard = LocalSoftwareKeyboardController.current
    val subjectFocus = remember { FocusRequester() }

    var panel by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var choosingType by rememberSaveable { mutableStateOf(false) }
    var showingQuote by rememberSaveable { mutableStateOf(false) }

    val textColor = colors.onSurface.toArgb()
    val hintColor = colors.onSurfaceVariant.toArgb()
    val box = remember {
        PostTextBox(context).apply {
            background = null
            gravity = Gravity.TOP or Gravity.START
            inputType = EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE
            isVerticalScrollBarEnabled = true
            hint = "内容"
            setTextColor(textColor)
            setHintTextColor(hintColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.postTextSize.toFloat())
            UIUtils.setLineSpacing(this)
            setText(viewModel.content)
            doAfterTextChanged { viewModel.setContent(it.toString()) }
            onSelection = viewModel::setCursor
            // Tapping the text brings the keyboard back in the smileys' place.
            setOnClickListener { panel = false }
            setOnFocusChangeListener { _, focused -> if (!focused) viewModel.saveDraft() }
        }
    }
    // The post's images show in the text as 图片 N blocks.
    val imageBlocks = ImageBlockStyle(state.imageNumbers, colors.secondaryContainer.toArgb(), colors.onSecondaryContainer.toArgb())
    SideEffect { box.images = imageBlocks }
    // The editor changed the text: the box follows, with the cursor where the editor put it.
    LaunchedEffect(state.textVersion) {
        if (box.text.toString() != viewModel.content) box.setText(viewModel.content)
        val cursor = viewModel.cursor
        box.setSelection(if (cursor in 0..box.length()) cursor else box.length())
    }
    // As before: a new thread starts with its subject, anything else with the text, the keyboard open.
    LaunchedEffect(Unit) {
        if (panel) return@LaunchedEffect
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
                is PostViewModel.Event.UploadFailed -> onUploadFailed(event.message, event.detail)
                PostViewModel.Event.Sent -> onClose()
                PostViewModel.Event.DraftRestored -> scope.launch {
                    val result = snackbar.showSnackbar("已恢复上次的草稿", actionLabel = "清空", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.clearDraft()
                }
            }
        }
    }

    // The smileys open as high as the keyboard was.
    val imeBottom = WindowInsets.ime.getBottom(density)
    var keyboardHeight by rememberSaveable { mutableIntStateOf(0) }
    SideEffect { if (imeBottom > keyboardHeight) keyboardHeight = imeBottom }
    val panelHeight = if (keyboardHeight > 0) with(density) { keyboardHeight.toDp() } else 280.dp

    fun togglePanel() {
        if (panel) {
            panel = false
            box.showKeyboard()
        } else {
            box.requestFocus()
            box.hideKeyboard()
            panel = true
        }
    }

    // Back leaves at once, what was written kept as a draft as the editor goes; with the smileys open, it closes them
    // first.
    BackHandler(enabled = panel) { panel = false }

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
                                .onFocusChanged { if (it.isFocused) panel = false },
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
                        AndroidView(
                            factory = { box },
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
                    panel = panel,
                    uploading = state.upload != null,
                    onSmileys = ::togglePanel,
                    onImages = { if (viewModel.canUploadImages()) onPickImages() },
                )
                if (panel) {
                    EmojiPanel(
                        onSmiley = box::input,
                        onBackspace = box::backspace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(panelHeight)
                            .testTag(EMOJI_PANEL_TAG),
                    )
                } else {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime.union(WindowInsets.navigationBars)))
                }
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

/** Images the post would send that its text doesn't show: keep them, drop them, or go on writing. */
@Composable
internal fun UnusedImagesDialog(state: EditorState, viewModel: PostViewModel) {
    if (state.unusedImages.isEmpty()) return
    AlertDialog(
        onDismissRequest = viewModel::keepWriting,
        title = { Text("未使用的图片") },
        text = {
            Text("有 ${state.unusedImages.size} 张图片未以标签[attachimg]形式显示在帖子中\n\n如果您希望显示这些图片，请选择「保留图片」，否则请选择「丢弃图片」")
        },
        confirmButton = { TextButton(onClick = viewModel::keepUnusedImages) { Text("保留图片") } },
        dismissButton = { TextButton(onClick = viewModel::discardUnusedImages) { Text("丢弃图片") } },
    )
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

/**
 * The images uploaded while writing, which a tap puts in the text again; those whose upload failed, which a tap
 * uploads again; and how the upload is going.
 */
@Composable
private fun Images(state: EditorState, onInsert: (String) -> Unit, onRetry: (Uri) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp),
    ) {
        state.upload?.let { (current, total) ->
            Column(Modifier.padding(end = 12.dp)) {
                Text("正在上传... ($current/$total)", style = MaterialTheme.typography.labelMedium)
                LinearProgressIndicator(Modifier.width(96.dp).padding(top = 4.dp))
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.images, key = EditorImage::id) { image -> Thumbnail(image, state.imageNumbers[image.id]) { onInsert(image.id) } }
            items(state.failedImages, key = { it.uri }) { image ->
                FailedThumbnail(image, enabled = state.upload == null) { onRetry(image.uri) }
            }
        }
    }
}

/** An image whose upload failed, covered in the error colour: a tap uploads it again. */
@Composable
private fun FailedThumbnail(image: FailedImage, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(THUMBNAIL_SIZE)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerHighest)
            .clickable(enabled = enabled, onClickLabel = "重试", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "图片上传失败，点一下重试" },
        contentAlignment = Alignment.Center,
    ) {
        val thumb = image.thumb
        if (thumb != null && !thumb.isRecycled) {
            Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            modifier = Modifier
                .fillMaxSize()
                .background(colors.error.copy(alpha = 0.78f)),
        ) {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, tint = colors.onError)
            Text("失败 · 重试", style = MaterialTheme.typography.labelMedium, color = colors.onError, maxLines = 1)
        }
    }
}

/** 压缩 or 原图 for the images added from now on, and what each means. */
@Composable
private fun ImageSize(original: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
    ) {
        ConnectedButtons(listOf("压缩", "原图"), if (original) 1 else 0, modifier = Modifier) { onChange(it == 1) }
        Text(
            "压缩后上传更快、更省流量；原图超过论坛的大小限制时仍会压缩",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

/** An uploaded image, captioned 图片 [number] as its block in the text is: a tap puts it in the text again. */
@Composable
private fun Thumbnail(image: EditorImage, number: Int?, onClick: () -> Unit) {
    val name = number?.let { "图片 $it" }
    Box(
        Modifier
            .size(THUMBNAIL_SIZE)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = "插入", role = Role.Button, onClick = onClick)
            .semantics { contentDescription = name ?: "图片" },
        contentAlignment = Alignment.Center,
    ) {
        val thumb = image.thumb
        if (thumb != null && !thumb.isRecycled) {
            Image(thumb.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(painterResource(R.drawable.ic_add_photo), contentDescription = null)
        }
        if (name != null) {
            Text(
                name,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ThumbnailCaption)
                    .heightIn(min = 20.dp)
                    .wrapContentHeight()
                    .padding(horizontal = 8.dp)
                    .clearAndSetSemantics {},
            )
        }
    }
}

/** Behind a thumbnail's caption, which shows on any picture. */
private val ThumbnailCaption = Color(0x99171C1F)

/** Just above the keyboard: the smileys, or back to the keyboard while they show, and images to upload. */
@Composable
private fun Toolbar(panel: Boolean, uploading: Boolean, onSmileys: () -> Unit, onImages: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp),
    ) {
        IconButton(onClick = onSmileys) {
            Icon(
                painterResource(if (panel) R.drawable.ic_keyboard else R.drawable.ic_mood),
                contentDescription = if (panel) "键盘" else "表情",
            )
        }
        IconButton(onClick = onImages, enabled = !uploading) {
            Icon(painterResource(R.drawable.ic_add_photo), contentDescription = "上传图片")
        }
    }
}

@Composable
private fun TypesDialog(state: EditorState, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分类") },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                items(state.types.entries.toList(), key = { it.key }) { (id, name) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = id == state.typeId, role = Role.RadioButton) { onChoose(id) },
                    ) {
                        RadioButton(selected = id == state.typeId, onClick = null)
                        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 恢复输入内容: the latest drafts of other posts, newest first; a tap adds one to the text. */
@Composable
private fun DraftsDialog(drafts: List<Content>, onRestore: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("恢复输入内容") },
        text = {
            LazyColumn {
                items(drafts) { draft ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onRestore(draft.content) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            draft.content.replace("\n", " "),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(draft.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
