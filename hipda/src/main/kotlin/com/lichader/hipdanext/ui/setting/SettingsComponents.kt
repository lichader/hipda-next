package com.lichader.hipdanext.ui.setting

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R

/**
 * A settings page: a back button where there is somewhere to go back to, the page's title, then its groups.
 * [onBack] is null in the detail pane of a wide window; [scroll] is where the page is scrolled to.
 */
@Composable
internal fun PageScaffold(
    title: String,
    onBack: (() -> Unit)?,
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        if (onBack != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(64.dp)
                    .padding(start = 12.dp),
            ) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest) {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                    }
                }
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.displaySmallEmphasized,
                modifier = Modifier.padding(start = 8.dp, top = if (onBack != null) 4.dp else 20.dp, bottom = 8.dp),
            )
            content()
        }
    }
}

/**
 * A group of settings as a segmented list, as the main screen's lists: its rows are cards 2 dp apart, with 24 dp
 * corners at the group's ends and small ones between rows. [label] names it above.
 */
@Composable
internal fun SettingsGroup(label: String? = null, content: @Composable ColumnScope.() -> Unit) {
    if (label != null) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp),
        )
    } else {
        Spacer(Modifier.height(16.dp))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

private val RowShape = RoundedCornerShape(6.dp)

/**
 * A row of a group: an icon if it has one, the title and a summary, and [trailing] at its end. [modifier] makes it
 * clickable or toggleable. [selected] marks the page open beside the list on a wide window.
 */
@Composable
internal fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    singleLineSummary: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RowShape,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                // The colour alone doesn't reach screen readers.
                .semantics { if (selected) this.selected = true }
                .heightIn(min = 64.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val contentAlpha = if (enabled) 1f else 0.38f
            if (icon != null) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.alpha(contentAlpha),
                )
                Spacer(Modifier.width(16.dp))
            }
            Column(
                Modifier
                    .weight(1f)
                    .alpha(contentAlpha),
            ) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (!summary.isNullOrEmpty()) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = if (singleLineSummary) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                trailing()
            }
        }
    }
}

/** A row that opens a page, with a chevron at its end. */
@Composable
internal fun LinkRow(
    title: String,
    summary: String?,
    @DrawableRes icon: Int? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    SettingRow(
        title,
        Modifier.clickable(onClick = onClick),
        summary = summary,
        icon = icon,
        selected = selected,
        singleLineSummary = true,
    ) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A row that does something, or asks for a value, when tapped. */
@Composable
internal fun ActionRow(
    title: String,
    summary: String?,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    SettingRow(title, Modifier.clickable(enabled = enabled, onClick = onClick), summary, icon, enabled)
}

/** A setting turned on and off, with its switch at the end; the whole row toggles it. */
@Composable
internal fun SwitchRow(
    title: String,
    checked: Boolean,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    SettingRow(
        title,
        Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        summary,
        icon,
        enabled,
    ) {
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A setting with one value of a few; its summary is the chosen one, and a tap asks for another. */
@Composable
internal fun <T> ChoiceRow(
    title: String,
    choices: List<Pair<T, String>>,
    selected: T,
    @DrawableRes icon: Int? = null,
    onSelect: (T) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionRow(title, choices.firstOrNull { it.first == selected }?.second, icon) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column(Modifier.selectableGroup()) {
                    choices.forEach { (value, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = value == selected, role = Role.RadioButton) {
                                    open = false
                                    if (value != selected) onSelect(value)
                                },
                        ) {
                            RadioButton(selected = value == selected, onClick = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
        )
    }
}

/** A setting with one of two or three values, chosen with segmented buttons under its title. */
@Composable
internal fun <T> SegmentedChoice(title: String, choices: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Surface(shape = RowShape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                choices.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = value == selected,
                        onClick = { if (value != selected) onSelect(value) },
                        shape = SegmentedButtonDefaults.itemShape(index, choices.size),
                    ) { Text(label) }
                }
            }
        }
    }
}

/** A setting with any of several values; its summary lists the chosen ones, in order. */
@Composable
internal fun <T> MultiChoiceRow(
    title: String,
    choices: List<Pair<T, String>>,
    selected: Set<T>,
    onSelect: (Set<T>) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionRow(title, choices.filter { it.first in selected }.joinToString(", ") { it.second }) { open = true }
    if (open) {
        var chosen by remember { mutableStateOf(selected.toList()) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = {
                Column {
                    choices.forEach { (value, label) ->
                        val checked = value in chosen
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(value = checked, role = Role.Checkbox) {
                                    chosen = if (it) chosen + value else chosen - value
                                },
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onSelect(chosen.toSet())
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
        )
    }
}

/** A setting that is a line of text; its summary is the text, or 无, and a tap edits it. */
@Composable
internal fun TextRow(title: String, value: String, onChange: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ActionRow(title, value.ifEmpty { "无" }) { open = true }
    if (open) {
        var text by rememberSaveable { mutableStateOf(value) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    open = false
                    onChange(text)
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } },
        )
    }
}

/** A setting changed a step at a time, with its value between the buttons. */
@Composable
internal fun StepperRow(title: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    SettingRow(title) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(value - 1) }, enabled = value > range.first) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = "减小$title")
            }
            Text(
                signed(value),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(40.dp),
            )
            IconButton(onClick = { onChange(value + 1) }, enabled = value < range.last) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = "增大$title")
            }
        }
    }
}

/** A question before a step that can't be undone. */
@Composable
internal fun ConfirmDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** A size or spacing step as the settings show it: +1, 0, -1. */
internal fun signed(value: Int) = if (value > 0) "+$value" else "$value"
