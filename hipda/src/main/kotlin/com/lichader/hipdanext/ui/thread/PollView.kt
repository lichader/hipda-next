package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

/** An option's votes, read from the forum's "6 (50%)": the count and the share; null where the text says otherwise. */
internal data class PollRate(val votes: Int, val percent: Float)

internal fun pollRate(rates: String?): PollRate? {
    val match = Regex("""(\d+)\s*\(\s*(\d+(?:\.\d+)?)\s*%\s*\)""").find(rates.orEmpty()) ?: return null
    return PollRate(match.groupValues[1].toInt(), match.groupValues[2].toFloat())
}

/**
 * The thread's poll: its description, then the options as bars filled to their share of the votes. While the user
 * can vote, the options can be chosen, one or up to [Poll.maxAnswer], and 投票 sends the choice.
 */
@Composable
internal fun PollView(poll: Poll, onVote: (List<String>) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val canVote = poll.formhash != null && poll.options.any { it.id != null }
    val max = poll.maxAnswer ?: 1
    var chosen by rememberSaveable { mutableStateOf(listOf<String>()) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            listOfNotNull(if (poll.maxAnswer != null) "多选投票，最多 ${poll.maxAnswer} 项" else "单选投票", plain(poll.titleHtml).takeIf { it.isNotBlank() })
                .joinToString(" · "),
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        for (option in poll.options) {
            val id = option.id
            val on = id != null && id in chosen
            val rate = pollRate(option.rates)
            val shape = RoundedCornerShape(if (on) 26.dp else 14.dp)
            val choose = if (canVote && id != null) {
                if (poll.maxAnswer == null) {
                    Modifier.selectable(selected = on, role = Role.RadioButton) { chosen = listOf(id) }
                } else {
                    Modifier.toggleable(value = on, role = Role.Checkbox) {
                        chosen = if (on) chosen - id else if (chosen.size < max) chosen + id else chosen
                    }
                }
            } else Modifier
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .clip(shape)
                    .background(colors.surfaceContainerLow)
                    .then(if (on) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                    .then(choose),
                contentAlignment = Alignment.CenterStart,
            ) {
                // The bar: the option's share of the votes.
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(((rate?.percent ?: 0f) / 100f).coerceIn(0f, 1f))
                            .background(if (on) colors.primaryContainer else colors.surfaceContainerHighest),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    if (on) {
                        Icon(
                            painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(18.dp),
                        )
                    }
                    Text(
                        option.text,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (on) FontWeight(650) else null,
                        color = if (on) colors.onPrimaryContainer else colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    val label = rate?.let { "${formatPercent(it.percent)}% · ${it.votes} 票" } ?: option.rates?.trim()
                    if (!label.isNullOrEmpty()) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (on) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 10.dp),
                        )
                    }
                }
            }
        }
        poll.footer?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        if (canVote) {
            Button(
                onClick = { onVote(chosen) },
                enabled = chosen.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 6.dp),
            ) { Text("投票") }
        }
    }
}

private fun formatPercent(percent: Float) = if (percent % 1f == 0f) percent.toInt().toString() else "%.1f".format(percent)
