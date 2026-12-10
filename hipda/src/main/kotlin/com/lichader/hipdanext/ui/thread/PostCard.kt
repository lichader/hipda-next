package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.launch

/** A post: who wrote it, when and on which floor, then its content. */
@Composable
internal fun PostCard(
    post: Post,
    starter: Boolean,
    /** The user's unsent reply is to this post: it is tagged 草稿. */
    draft: Boolean,
    /** The post whose quote in this post shows over the thread, so the quote is marked; null if none. */
    markedQuote: String?,
    extras: ThreadScreenExtras,
    shape: androidx.compose.ui.graphics.Shape,
    onAction: (ThreadAction) -> Unit,
    modifier: Modifier = Modifier,
    /** What a folded quote of a blacklisted user's post says, or null for a quote that shows. */
    foldQuote: (Part.Quote) -> String? = { null },
    /** For a blacklisted user's opened post: folds it again. It shows a shade darker, with 收起 and 移出黑名单. */
    onFold: (() -> Unit)? = null,
    /** The places, from 0, of the options of the post's poll the account voted for in this app. */
    pollVote: List<Int> = emptyList(),
) {
    val colors = MaterialTheme.colorScheme
    var showActions by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    // A long press on a post offers what can be done with it.
    Surface(
        shape = shape,
        color = if (onFold != null) colors.surfaceContainerLow else colors.surfaceContainerLowest,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showActions = true
                })
            }
            .semantics {
                onLongClick(label = "帖子操作") {
                    showActions = true
                    true
                }
            },
    ) {
        // An opened post's buttons end it, with their own room below.
        val bottom = if (onFold != null) 6.dp else 18.dp
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottom), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(
                    post.uid, post.author, 40.dp, extras.avatars,
                    modifier = Modifier.clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                )
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(post.author, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
                        if (starter) {
                            Text(
                                "楼主",
                                fontSize = 11.sp,
                                fontWeight = FontWeight(650),
                                color = colors.onTertiaryContainer,
                                modifier = Modifier
                                    .background(colors.tertiaryContainer, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(postTime(post.time), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                if (onFold != null) {
                    Text(
                        "已屏蔽",
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .offset(x = 6.dp)
                            .background(colors.surfaceContainerHigh, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (draft) {
                    Text(
                        "草稿",
                        fontSize = 11.sp,
                        fontWeight = FontWeight(650),
                        color = colors.onTertiaryContainer,
                        modifier = Modifier
                            // Closer to the floor than the row's spacing, as one group with it.
                            .offset(x = 6.dp)
                            .background(colors.tertiaryContainer, RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                // A warned post's floor shows in the error colours, and opens the warnings.
                Text(
                    "#${post.floor}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (post.warned) colors.onErrorContainer else colors.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (post.warned) colors.errorContainer else colors.surfaceContainerLow)
                        .then(
                            if (post.warned) {
                                Modifier
                                    .semantics { stateDescription = "已被警告" }
                                    .clickable(onClickLabel = "查看警告") { onAction(ThreadAction.Warnings(post.uid)) }
                            } else Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            PostBody(post.parts, extras.postStyle, markedQuote, foldQuote = foldQuote) { tap ->
                onAction(if (tap is PostTap.Quote) ThreadAction.PeekQuote(tap.pid, tap.tid, from = post.pid) else ThreadAction.Tap(tap))
            }
            post.poll?.let { poll -> PollView(poll, pollVote) { onAction(ThreadAction.Vote(it)) } }
            post.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
            if (onFold != null) {
                // Text buttons in line with the post's words.
                Row(Modifier.offset(x = (-12).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onFold) { Text("收起") }
                    TextButton(onClick = { onAction(ThreadAction.Unblock(post)) }) { Text("移出黑名单") }
                }
            }
        }
    }
    if (showActions) {
        val own = (extras.ownUid.isNotEmpty() && post.uid == extras.ownUid) ||
            (extras.ownName.isNotEmpty() && post.author.equals(extras.ownName, ignoreCase = true))
        PostActions(
            post, own,
            onDismiss = { showActions = false },
            onDelete = { confirmDelete = true },
            onSelect = { selecting = true },
            onAction = onAction,
        )
    }
    // 文字选择: any part of the post's words can be selected and copied.
    if (selecting) {
        AlertDialog(
            onDismissRequest = { selecting = false },
            title = { Text("选择文字") },
            text = {
                SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                    Text(postText(post.parts), style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { TextButton(onClick = { selecting = false }) { Text("关闭") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除本帖？") },
            text = { Text("确认删除发表的内容吗？\n\n注意：此操作不可恢复。\n\n如帖子可以删除，则进行删除，否则清空帖子内容以及图片和附件。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onAction(ThreadAction.Delete(post)) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

/** The forum's "发表于 2026-12-4 08:29", as short as the thread list's times: "今天 08:29". */
internal fun postTime(time: String): String = Utils.shortyTime(time.removePrefix("发表于").trim())
/**
 * A post's actions: reply to it, quote, show only its author's posts, share or copy it; other users can be blocked and
 * their posts reported, below a line, and the user's own posts can be edited and deleted ([onDelete] asks first).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PostActions(
    post: Post,
    own: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
    onAction: (ThreadAction) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(false) }
    // The sheet slides away before what was chosen happens, once: a second tap while it slides away does nothing.
    val choose = { then: () -> Unit ->
        if (!chosen) {
            chosen = true
            scope.launch { sheet.hide() }.invokeOnCompletion {
                onDismiss()
                then()
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(
                "#${post.floor} · ${post.author}",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            @Composable
            fun item(icon: Int, label: String, note: String? = null, color: Color = Color.Unspecified, then: () -> Unit) {
                ListItem(
                    headlineContent = { Text(label) },
                    supportingContent = note?.let { { Text(it) } },
                    leadingContent = { Icon(painterResource(icon), contentDescription = null) },
                    colors = ListItemDefaults.colors(
                        containerColor = Color.Transparent,
                        headlineColor = color.takeOrElse { MaterialTheme.colorScheme.onSurface },
                        leadingIconColor = color.takeOrElse { MaterialTheme.colorScheme.onSurfaceVariant },
                    ),
                    modifier = Modifier
                        .clickable { choose(then) }
                        .padding(horizontal = 8.dp),
                )
            }
            item(R.drawable.ic_reply, "回复") { onAction(ThreadAction.ReplyTo(post)) }
            item(R.drawable.ic_format_quote, "引用") { onAction(ThreadAction.Quote(post)) }
            item(R.drawable.ic_person, "只看 ${post.author}", "只显示这位作者在这个帖子里的回复") { onAction(ThreadAction.ShowOnly(post)) }
            item(R.drawable.ic_share, "分享") { onAction(ThreadAction.SharePost(post)) }
            item(R.drawable.ic_content_copy, "复制文字") { onAction(ThreadAction.Copy(post)) }
            item(R.drawable.ic_select_all, "选择文字", then = onSelect)
            if (!own) {
                HorizontalDivider(Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                val error = MaterialTheme.colorScheme.error
                item(R.drawable.ic_block, "屏蔽 ${post.author}", "加入黑名单，之后可以在黑名单里移出", error) { onAction(ThreadAction.Block(post)) }
                item(R.drawable.ic_flag, "举报") { onAction(ThreadAction.Report(post)) }
            }
            if (own) {
                item(R.drawable.ic_edit, "编辑") { onAction(ThreadAction.Edit(post)) }
                item(R.drawable.ic_delete, "快速删除", then = onDelete)
            }
        }
    }
}
