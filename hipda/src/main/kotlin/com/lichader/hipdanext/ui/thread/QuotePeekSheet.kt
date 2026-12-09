package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.ui.main.Avatar
import kotlinx.coroutines.launch

/**
 * A quoted post over the thread, from the bottom, over a lighter scrim than other sheets': who wrote it, when, on
 * which page and floor, then its words. Its own quotes show the posts they quote in its place, further up the
 * conversation. 跳到这一楼 is the only way it moves the reader; closing it leaves them where they were. Replying to it
 * is offered for a post of this thread ([canReply]). A post by a user on the blacklist ([blocked]) folds until a tap
 * shows it, as their quotes do ([foldQuote]), or stays hidden if they don't fold ([foldBlocked]).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun QuotePeekSheet(
    peek: ThreadScreenViewModel.Peek,
    canReply: Boolean,
    blocked: Set<String>,
    foldBlocked: Boolean,
    foldQuote: (Part.Quote) -> String?,
    extras: ThreadScreenExtras,
    onAction: (ThreadAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // The sheet slides away before what was chosen happens.
    val choose = { then: () -> Unit ->
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }
    val scroll = rememberScrollState()
    // Going further up starts the next post at its top.
    LaunchedEffect(peek.pid) { scroll.scrollTo(0) }
    ModalBottomSheet(
        onDismissRequest = { onAction(ThreadAction.ClosePeek) },
        sheetState = sheet,
        scrimColor = colors.scrim.copy(alpha = PEEK_SCRIM_ALPHA),
    ) {
        val post = peek.post
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .semantics { paneTitle = post?.let { "#${it.floor} ${it.author} 的原楼" } ?: "原楼" },
        ) {
            when {
                post != null -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Avatar(post.uid, post.author, 40.dp, extras.avatars)
                        Column(Modifier.weight(1f)) {
                            Text(post.author, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
                            Text(
                                postTime(post.time) + if (peek.page > 0) " · 第 ${peek.page} 页" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        Text(
                            "#${post.floor}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurfaceVariant,
                            modifier = Modifier
                                .background(colors.surfaceContainer, RoundedCornerShape(12.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val body = @Composable {
                        PostBody(post.parts, extras.postStyle, quoteColor = colors.surfaceContainer, foldQuote = foldQuote) { tap ->
                            onAction(
                                when (tap) {
                                    // Further up: the quoted post shows in this one's place.
                                    is PostTap.Quote -> ThreadAction.PeekQuote(tap.pid, tap.tid, from = null)
                                    is PostTap.Post -> ThreadAction.PeekQuote(tap.pid, tap.tid, from = null)
                                    else -> ThreadAction.Tap(tap)
                                },
                            )
                        }
                    }
                    when {
                        post.author !in blocked -> body()
                        !foldBlocked -> Text("黑名单用户的帖子已隐藏", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                        // Folded afresh for each post further up.
                        else -> key(post.pid) { FoldedQuote("已屏蔽的用户", colors.surfaceContainer, body) }
                    }
                }
                peek.error != null -> Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(peek.error, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    if (!peek.missing) TextButton(onClick = { onAction(ThreadAction.RetryPeek) }) { Text("重试") }
                }
                else -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    Alignment.Center,
                ) { LoadingIndicator() }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (post != null && canReply) {
                TextButton(onClick = { choose { onAction(ThreadAction.ClosePeek); onAction(ThreadAction.ReplyTo(post)) } }) {
                    Icon(painterResource(R.drawable.ic_reply), contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("回复 #${post.floor}", modifier = Modifier.padding(start = 4.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = { choose { onAction(ThreadAction.JumpToPeek) } }, enabled = post != null) {
                Text("跳到这一楼")
            }
        }
    }
}

/** The quoted post's scrim is lighter than other sheets', so the reply that quoted it still shows through. */
private const val PEEK_SCRIM_ALPHA = 0.2f
