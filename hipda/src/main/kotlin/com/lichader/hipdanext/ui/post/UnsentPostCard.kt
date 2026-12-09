package com.lichader.hipdanext.ui.post

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.async.PostHelper

/** 帖子 for a new thread or an edit, 回复 for the rest. */
private fun noun(mode: Int) = if (mode == PostHelper.MODE_NEW_THREAD || mode == PostHelper.MODE_EDIT_POST) "帖子" else "回复"

/** Where 重发 looks first, as [com.lichader.hipdanext.data.post.OutboxRepository.check] does. */
private fun lookedAt(mode: Int) = when (mode) {
    PostHelper.MODE_NEW_THREAD -> "版块里最新的帖子"
    PostHelper.MODE_EDIT_POST -> "帖子所在的那一页"
    else -> "帖子最后一页"
}

/** What the screen says when 重发 found the post on the forum. */
fun alreadyPostedMessage(mode: Int) = "刚才的${noun(mode)}其实已经发出了，没有再发一次。草稿已经删除。"

/**
 * The card of a post that may not have gone out, over the bottom of the screen that sent it: why, that the draft is
 * kept, and that 重发 looks first; with 清除网络缓存后重发 and 重发, which wait while one is on its way. It stays until
 * the post is settled.
 */
@Composable
fun UnsentPostCard(card: UnsentPost, onRetry: (clearCache: Boolean) -> Unit, modifier: Modifier = Modifier) {
    val noun = noun(card.mode)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 6.dp,
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${noun}可能没有发出", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                "${card.cause}，${noun}可能已经发出，也可能没有。内容已经存到草稿，不会丢。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "点“重发”会先看一眼${lookedAt(card.mode)}：已经发出就不再发，没发出才重发。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            card.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .offset(x = (-12).dp),
            ) {
                TextButton(onClick = { onRetry(true) }, enabled = !card.working) { Text("清除网络缓存后重发") }
                Spacer(Modifier.weight(1f))
                Button(onClick = { onRetry(false) }, enabled = !card.working, modifier = Modifier.offset(x = 12.dp)) {
                    if (card.working) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text("重发")
                    }
                }
            }
        }
    }
}
