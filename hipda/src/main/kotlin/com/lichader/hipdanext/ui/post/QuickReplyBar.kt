package com.lichader.hipdanext.ui.post

import android.os.Bundle
import android.view.Gravity
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.hideKeyboard
import com.lichader.hipdanext.utils.requireActivity

/** The test tag of the quick-reply bar. */
internal const val QUICK_REPLY_TAG = "quick_reply"

/** The test tag of the quick-reply bar's smileys. */
internal const val QUICK_REPLY_SMILEYS_TAG = "quick_reply_smileys"

/** [args] (`PostActivity.args`) for the quick-reply bar: each opening is a post of its own. */
fun quickReplyArgs(args: Bundle): Bundle = paneEditorArgs(args).apply { putBoolean(PostActivity.ARG_QUICK_KEY, true) }

/** The full editor's arguments for the bar's post [args], written as far as [text]: it goes on from the bar's draft. */
internal fun expandedArgs(args: Bundle, text: String): Bundle = Bundle(args).apply {
    remove(PostActivity.ARG_QUICK_KEY)
    remove(ARG_EDITOR_KEY)
    putString(PostActivity.ARG_TEXT_KEY, text)
    putBoolean(PostActivity.ARG_CONTINUED_KEY, true)
}

/** What the bar says it replies to: a floor replied to or quoted, as on the editor's title. */
internal fun quickReplyTarget(state: EditorState): String? = when (state.mode) {
    PostHelper.MODE_REPLY_POST -> "回复 #${state.floor} · ${state.floorAuthor.orEmpty()}"
    PostHelper.MODE_QUOTE_POST -> "引用 #${state.floor} · ${state.floorAuthor.orEmpty()}"
    else -> null
}

/**
 * The thread's quick-reply bar, just above the keyboard: what the post replies to, with × to reply to the thread
 * instead ([threadReply] gives that post's arguments, [onRetarget] hears of the change), and the full editor
 * ([onExpand]); under it smileys, the text, images and send. Its post is the editor's own, [PostViewModel] with
 * [args] from [quickReplyArgs]: the same draft, images, checks and sending, except that the forum's editor loads only
 * to upload images or to send. Back closes the bar, and [onClose] keeps the draft; sending closes it too.
 */
@Composable
fun QuickReplyBar(
    args: Bundle,
    settings: HiSettingsHelper,
    threadReply: () -> Bundle,
    onRetarget: (Bundle) -> Unit,
    onExpand: (Bundle) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activity = LocalContext.current.requireActivity()
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner, args) { postViewModel(owner, args) }
    val current by rememberUpdatedState(viewModel)
    val close by rememberUpdatedState(onClose)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = MaterialTheme.colorScheme
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { viewModel.uploadImages(it) }

    // The post's images show in the text as 图片 N blocks, as in the editor; the box follows the bar's post.
    val input = rememberPostInput(viewModel, state, settings.postTextSize) {
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        maxLines = 5
    }
    val box = input.box
    // The bar opens with the keyboard.
    LaunchedEffect(Unit) { if (!input.panel) box.post { box.showKeyboard() } }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PostViewModel.Event.Message -> UIUtils.toast(event.text)
                is PostViewModel.Event.LoadFailed -> UIUtils.toast("收集信息失败 : ${event.message}")
                is PostViewModel.Event.UploadFailed ->
                    UIUtils.errorSnack(activity.findViewById<View>(android.R.id.content), event.message, event.detail)
                // The thread says how the post goes, as it does for the editor's.
                PostViewModel.Event.Sent -> close()
                // The draft shows in the box, which is all the bar says of it.
                PostViewModel.Event.DraftRestored -> Unit
            }
        }
    }
    // The draft is kept when the bar is left, as the editor's is.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { current.saveDraft() }
    DisposableEffect(viewModel) {
        onDispose {
            viewModel.saveDraft()
            // Closed, or moved to another post: its view model goes. A configuration change keeps it.
            if (!activity.isChangingConfigurations) closeEditor(owner, args)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            // A configuration change keeps the bar, and the keyboard.
            if (!activity.isChangingConfigurations) activity.hideKeyboard()
        }
    }

    // Back closes the bar; with the smileys open, it closes them first (SmileysOrKeyboard).
    BackHandler(onBack = onClose)

    // ×: the text and images written for the floor go on as a reply to the thread; the floor's draft goes.
    val replyToThread = {
        val next = quickReplyArgs(threadReply())
        val replying = postViewModel(owner, next)
        val images = viewModel.state.value.images
        if (viewModel.content.isNotEmpty() || images.isNotEmpty()) {
            replying.takeOver(viewModel.content, images)
            viewModel.discardDraft()
        }
        onRetarget(next)
    }
    val expand = {
        viewModel.handOver()
        onExpand(expandedArgs(args, viewModel.content))
    }
    val busy = state.loading || state.upload != null

    Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag(QUICK_REPLY_TAG),
    ) {
        Column {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 4.dp, top = 4.dp),
                ) {
                    val target = quickReplyTarget(state)
                    if (target != null) {
                        InputChip(
                            selected = false,
                            onClick = replyToThread,
                            enabled = state.upload == null,
                            label = { Text(target, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = {
                                Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "改为回复楼主", modifier = Modifier.size(18.dp))
                            },
                            colors = InputChipDefaults.inputChipColors(
                                containerColor = colors.secondaryContainer,
                                labelColor = colors.onSecondaryContainer,
                                trailingIconColor = colors.onSecondaryContainer,
                            ),
                            border = null,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    } else {
                        Text("回复楼主", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = expand, enabled = state.upload == null) {
                        Icon(painterResource(R.drawable.ic_open_in_full), contentDescription = "全屏编辑")
                    }
                }
                if (busy) {
                    LinearProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 2.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 12.dp),
                ) {
                    SmileyToggle(input)
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLowest,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                    ) {
                        Box(contentAlignment = Alignment.CenterStart) {
                            SmileyTextBox(
                                input,
                                hint = "说点什么…",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                        }
                    }
                    IconButton(onClick = { if (viewModel.canUploadImages()) pickImages.launch("image/*") }, enabled = !busy) {
                        Icon(painterResource(R.drawable.ic_add_photo), contentDescription = "上传图片")
                    }
                    val waiting = state.waitSeconds > 0
                    FilledIconButton(
                        onClick = viewModel::send,
                        enabled = !input.blank && !waiting && !busy,
                        modifier = Modifier.semantics {
                            contentDescription = "发送"
                            if (waiting) stateDescription = "${state.waitSeconds} 秒后可以发送"
                        },
                    ) {
                        if (waiting) Text("${state.waitSeconds}") else Icon(painterResource(R.drawable.ic_send), contentDescription = null)
                    }
                }
            }
            SmileysOrKeyboard(input, QUICK_REPLY_SMILEYS_TAG)
        }
    }
    UnusedImagesDialog(state, viewModel)
    SessionExpiredSheet(state, viewModel, settings)
}
