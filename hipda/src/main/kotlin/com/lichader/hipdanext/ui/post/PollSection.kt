package com.lichader.hipdanext.ui.post

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.ui.PollInput

/** Test tags of the poll section: the option rows are `poll_option_<index>`. */
internal const val POLL_OPTION_TAG = "poll_option_"
internal const val POLL_MULTIPLE_TAG = "poll_multiple"
internal const val POLL_LIMITED_TAG = "poll_limited"
internal const val POLL_ADD_TAG = "poll_add_option"
internal const val POLL_MAX_CHOICES_TAG = "poll_max_choices"
internal const val POLL_DAYS_TAG = "poll_days"

/**
 * 发起投票 for a new thread: the options, 多选投票 with 最多可选, 限制天数 with the days, 投票后结果可见 and, where the forum has
 * it, 公开投票参与人. [fields] are the forum's limits, or null while its poll form is still on its way.
 */
@Composable
internal fun PollSection(poll: PollInput, fields: PollFields?, onChange: (PollInput) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val limits = fields ?: PollFields()
    val field = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.surfaceContainerLowest,
        unfocusedContainerColor = colors.surfaceContainerLowest,
    )
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(
            Modifier
                .heightIn(max = 280.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            poll.options.forEachIndexed { index, option ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = option,
                        onValueChange = { text -> onChange(poll.copy(options = poll.options.toMutableList().also { it[index] = text })) },
                        placeholder = { Text("选项 ${index + 1}") },
                        singleLine = true,
                        isError = option.trim().length > limits.maxOptionLength,
                        supportingText = if (option.trim().length > limits.maxOptionLength) {
                            { Text("不能超过 ${limits.maxOptionLength} 个字") }
                        } else {
                            null
                        },
                        shape = RoundedCornerShape(16.dp),
                        colors = field,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(POLL_OPTION_TAG + index),
                    )
                    IconButton(
                        onClick = { onChange(poll.copy(options = poll.options.filterIndexed { i, _ -> i != index })) },
                        enabled = poll.options.size > limits.minOptions,
                    ) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = "删除选项 ${index + 1}")
                    }
                }
            }
            TextButton(
                onClick = { onChange(poll.copy(options = poll.options + "")) },
                enabled = poll.options.size < limits.maxOptions,
                modifier = Modifier.testTag(POLL_ADD_TAG),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null)
                Text("添加选项", modifier = Modifier.padding(start = 8.dp))
            }
            SwitchRow("多选投票", poll.multiple, Modifier.testTag(POLL_MULTIPLE_TAG)) { onChange(poll.copy(multiple = it)) }
            if (poll.multiple) {
                OutlinedTextField(
                    value = poll.maxChoices,
                    onValueChange = { onChange(poll.copy(maxChoices = it.filter(Char::isDigit).take(2))) },
                    label = { Text("最多可选") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    colors = field,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(POLL_MAX_CHOICES_TAG),
                )
            }
            if (limits.expirationName != null) {
                SwitchRow("限制天数", poll.limited, Modifier.testTag(POLL_LIMITED_TAG)) { onChange(poll.copy(limited = it)) }
                if (poll.limited) {
                    OutlinedTextField(
                        value = poll.days,
                        onValueChange = { onChange(poll.copy(days = it.filter(Char::isDigit).take(3))) },
                        label = { Text("有效天数") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        colors = field,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(POLL_DAYS_TAG),
                    )
                }
            }
            SwitchRow("投票后结果可见", poll.hideResults) { onChange(poll.copy(hideResults = it)) }
            if (limits.overtName != null) SwitchRow("公开投票参与人", poll.overt) { onChange(poll.copy(overt = it)) }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.width(52.dp))
    }
}
