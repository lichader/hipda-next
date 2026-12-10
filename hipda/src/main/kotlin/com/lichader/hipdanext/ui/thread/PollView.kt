package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Poll
import com.lichader.hipdanext.forum.thread.PollOption
import kotlin.math.roundToInt

/**
 * The thread's poll as a card under the first post: 投票, then what kind of poll it is, how long it has left and how
 * many have voted. While the account can vote, the options can be chosen, one or up to [Poll.maxAnswer], with their
 * results behind them once the forum shows them, and 投票 sends the choice. Otherwise each option shows its result,
 * and the options at positions [voted], which the account chose in this app, are marked.
 */
@Composable
internal fun PollView(poll: Poll, voted: List<Int>, onVote: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.surfaceContainerLow)
            .padding(start = 14.dp, top = 14.dp, end = 14.dp, bottom = 12.dp),
    ) {
        Text("投票", style = MaterialTheme.typography.titleMediumEmphasized, color = colors.onSurface)
        Text(remember(poll) { pollSubtitle(poll) }, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (poll.canVote) Choices(poll, onVote) else Results(poll, voted)
    }
}

@Composable
private fun Choices(poll: Poll, onVote: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val max = if (poll.multiple) poll.maxAnswer ?: poll.options.size else 1
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }
    Column(
        Modifier
            .padding(top = 10.dp)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in poll.options) {
            val id = option.id ?: continue
            val on = id in chosen
            val choose = if (poll.multiple) {
                Modifier.toggleable(value = on, role = Role.Checkbox) {
                    chosen = if (on) chosen - id else if (chosen.size < max) chosen + id else chosen
                }
            } else {
                Modifier.selectable(selected = on, role = Role.RadioButton) { chosen = listOf(id) }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) colors.primaryContainer else colors.surfaceContainerLowest)
                    .then(choose),
                contentAlignment = Alignment.CenterStart,
            ) {
                // The option's share of the votes, behind it, once the forum shows the results.
                option.percent?.let { percent ->
                    Box(Modifier.matchParentSize()) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(share(percent))
                                .background(if (on) colors.primary.copy(alpha = 0.18f) else colors.surfaceContainerHighest),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    if (poll.multiple) Checkbox(checked = on, onCheckedChange = null) else RadioButton(selected = on, onClick = null)
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (on) colors.onPrimaryContainer else colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    votesLabel(option)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 12.dp),
    ) {
        if (poll.showsResults) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                "投票后才能看结果",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Button(onClick = { onVote(chosen) }, enabled = chosen.isNotEmpty()) { Text("投票") }
    }
}

@Composable
private fun Results(poll: Poll, voted: List<Int>) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 6.dp)) {
        poll.options.forEachIndexed { i, option ->
            val mine = i in voted
            Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mine) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = "你投的",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (mine) FontWeight(650) else null,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    votesLabel(option)?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.surfaceContainerHighest),
                ) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(share(option.percent ?: 0f))
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (mine) colors.primary else colors.outline),
                    )
                }
            }
        }
    }
    val names = remember(poll, voted) { poll.options.filterIndexed { i, _ -> i in voted }.map { "“${it.text}”" } }
    if (names.isNotEmpty()) {
        Text(
            "你投了" + names.joinToString("、"),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/**
 * "单选 · 还剩 3 天 · 43 人已投": the kind of poll, 公开投票 while a vote would show to others, the time it has left or
 * that it ended, and how many voted.
 */
internal fun pollSubtitle(poll: Poll): String = listOfNotNull(
    if (!poll.multiple) "单选" else poll.maxAnswer?.let { "多选 · 最多选 $it 项" } ?: "多选",
    "公开投票".takeIf { poll.public && poll.canVote },
    when {
        poll.ended -> "已结束"
        poll.timeLeft != null -> "还剩 " + timeLeft(poll.timeLeft!!)
        else -> null
    },
    poll.voters?.let { "$it 人已投" },
).joinToString(" · ")

/** The largest unit of the forum's "8 天22 小时49 分钟": "8 天". */
private fun timeLeft(text: String): String = TIME_UNIT.find(text)?.let { it.groupValues[1] + " " + it.groupValues[2] } ?: text

private val TIME_UNIT = Regex("""(\d+)\s*(天|小时|分钟)""")

/** "22 票 · 51%", or null while the forum hides the results. */
private fun votesLabel(option: PollOption): String? {
    val votes = option.votes ?: return null
    return "$votes 票" + (option.percent?.let { " · ${it.roundToInt()}%" } ?: "")
}

private fun share(percent: Float) = (percent / 100f).coerceIn(0f, 1f)
