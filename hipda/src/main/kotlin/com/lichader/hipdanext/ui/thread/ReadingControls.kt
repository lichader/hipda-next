package com.lichader.hipdanext.ui.thread

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.theme.TextScale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * Below the fold of a half-folded phone, as the design's tabletop layout: where the reader is, which opens 跳转, and
 * 最新; 只看楼主, 字体大小, and replying. The design's 倒序浏览 waits until the app can show a thread newest
 * first.
 */
@Composable
internal fun ReadingControls(
    state: ThreadScreenViewModel.UiState,
    position: Position,
    appearance: Appearance,
    /** The thread's last post is in view, so there is no 最新. */
    atLatest: Boolean,
    onJump: () -> Unit,
    onAction: (ThreadAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    // A shade above the page, so the controls read as a panel of their own.
    Surface(
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = modifier.padding(top = 12.dp),
    ) {
        Column(
            Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (state.lastPage > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerHighest) { PositionCapsule(position, onClick = onJump) }
                    Spacer(Modifier.weight(1f))
                    EndsGroup(
                        iconOnly = false,
                        onEarliest = { onAction(ThreadAction.GoTo(1)) },
                        onLatest = if (atLatest) null else ({ onAction(ThreadAction.Latest) }),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = state.authorOnly != null,
                    onClick = { onAction(ThreadAction.AuthorOnly) },
                    label = { Text("只看楼主") },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null, modifier = Modifier.size(18.dp)) },
                )
                Spacer(Modifier.weight(1f))
                // 字体大小 a step at a time from the size the text has now; 默认 follows the system.
                val follow = appearance.fontScale == TextScale.FOLLOW_SYSTEM
                val size = if (follow) TextScale.systemPercent() else appearance.fontScale
                val change = { percent: Int -> onAction(ThreadAction.ChangeAppearance(appearance.copy(fontScale = percent))) }
                SingleChoiceSegmentedButtonRow(Modifier.semantics { contentDescription = "字体大小" }) {
                    SegmentedButton(
                        selected = false,
                        enabled = size > TextScale.MIN_PERCENT,
                        onClick = { change((size - FONT_STEP).coerceAtLeast(TextScale.MIN_PERCENT)) },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "减小字体" },
                    ) { Text("A−") }
                    SegmentedButton(
                        selected = follow,
                        onClick = { change(TextScale.FOLLOW_SYSTEM) },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        icon = {},
                    ) { Text("默认") }
                    SegmentedButton(
                        selected = false,
                        enabled = size < TextScale.MAX_PERCENT,
                        onClick = { change((size + FONT_STEP).coerceAtMost(TextScale.MAX_PERCENT)) },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "增大字体" },
                    ) { Text("A+") }
                }
            }
            // Half-folded, replying opens the editor below the hinge.
            Surface(
                onClick = { onAction(ThreadAction.Reply) },
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerHighest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 20.dp)) {
                    Text("写回复…", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_reply), contentDescription = null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** How much A− and A+ change 字体大小, in percent. */
private const val FONT_STEP = 10

/** Where the reader is, as 第 3 页 · #52; it opens 跳转. */
@Composable
internal fun PositionCapsule(
    position: Position,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    onClick: () -> Unit,
) {
    val floor = position.floor
    TextButton(
        onClick = onClick,
        colors = if (color.isSpecified) ButtonDefaults.textButtonColors(contentColor = color) else ButtonDefaults.textButtonColors(),
        contentPadding = contentPadding,
        modifier = modifier.semantics {
            contentDescription = "第 ${position.page} 页" + (if (floor != null) "，第 $floor 楼" else "") + "，跳转"
        },
    ) { Text("第 ${position.page} 页" + (if (floor != null) " · #$floor" else ""), fontWeight = FontWeight(650), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
}

/**
 * The floating row: the page button at the left, the reply button at the right, and 最早 | 最新 beside the reply
 * button. The reply button always keeps its size. When the labels don't fit, 最早 and 最新 are icons only; when the
 * page button still doesn't fit, its text is cut short. What fits is measured, not guessed from the window width. The
 * page button and the group show only while [expanded].
 */
@Composable
internal fun FloatingRow(
    expanded: Boolean,
    page: @Composable () -> Unit,
    group: @Composable (iconOnly: Boolean) -> Unit,
    reply: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Whether the group showed icons only when the row was last measured open.
    val shown = remember { object { var iconOnly: Boolean? = null } }
    SubcomposeLayout(modifier) { constraints ->
        val gap = 8.dp.roundToPx()
        val loose = Constraints(maxWidth = constraints.maxWidth)
        val fab = subcompose("reply", reply).map { it.measure(loose) }
        val replyWidth = fab.maxOfOrNull { it.width } ?: 0
        val room = (constraints.maxWidth - replyWidth).coerceAtLeast(0)
        // Each placeable is zero wide once folded away; a gap goes with each shown one.
        fun used(vararg widths: Int) = widths.filter { it > 0 }.sumOf { it + gap }
        // Folding away, the group stays as it was shown, so the copies that measure it aren't composed while folded.
        val iconOnly = shown.iconOnly.takeUnless { expanded } ?: run {
            // The group with labels and the page button are composed once more to measure them as they come, and never
            // placed: no semantics of their own.
            val withLabels = subcompose("labels") { Box(Modifier.clearAndSetSemantics {}) { group(false) } }.map { it.measure(loose) }
            val natural = subcompose("natural") { Box(Modifier.clearAndSetSemantics {}) { page() } }.map { it.measure(loose) }
            val labelsWidth = withLabels.maxOfOrNull { it.width } ?: 0
            val pageWidth = natural.maxOfOrNull { it.width } ?: 0
            (used(labelsWidth, pageWidth) > room).also { shown.iconOnly = it }
        }
        val groups = subcompose("group") { Visible(expanded) { group(iconOnly) } }.map { it.measure(loose) }
        val groupWidth = groups.maxOfOrNull { it.width } ?: 0
        val pageWidthMax = (room - used(groupWidth) - gap).coerceAtLeast(0)
        val pages = subcompose("page") { Visible(expanded) { page() } }.map { it.measure(Constraints(maxWidth = pageWidthMax)) }
        val height = (fab + groups + pages).maxOfOrNull { it.height } ?: 0
        layout(constraints.maxWidth, height) {
            pages.forEach { it.placeRelative(0, (height - it.height) / 2) }
            fab.forEach { it.placeRelative(constraints.maxWidth - it.width, (height - it.height) / 2) }
            groups.forEach { it.placeRelative(constraints.maxWidth - replyWidth - gap - it.width, (height - it.height) / 2) }
        }
    }
}

/** [content] while [visible], faded and slid in and out. */
@Composable
private fun Visible(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it }) {
        content()
    }
}

/** How far the list scrolls one way before the toolbar folds or opens, in pixels. */
internal const val FOLD_DISTANCE = 24f

/** The shadow of the floating buttons. */
internal val FLOATING_ELEVATION = 6.dp

/** 最早 | 最新: to floor #1 and to the thread's last post, as one white capsule; only 最早 without [onLatest]. */
@Composable
internal fun EndsGroup(iconOnly: Boolean, onEarliest: () -> Unit, onLatest: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = colors.surfaceContainerLowest, shadowElevation = FLOATING_ELEVATION) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            EndsButton("最早", R.drawable.ic_first_page, "跳到第一楼", iconOnly, onEarliest)
            if (onLatest != null) {
                VerticalDivider(Modifier.height(20.dp), color = colors.outlineVariant)
                EndsButton("最新", R.drawable.ic_last_page, "跳到最新回复", iconOnly, onLatest)
            }
        }
    }
}

@Composable
private fun EndsButton(label: String, icon: Int, description: String, iconOnly: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        contentPadding = if (iconOnly) PaddingValues(horizontal = 11.dp) else PaddingValues(start = 6.dp, end = 10.dp),
        modifier = Modifier
            .defaultMinSize(minWidth = if (iconOnly) 40.dp else Dp.Unspecified)
            .height(40.dp)
            .semantics { contentDescription = description },
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            modifier = Modifier
                .padding(end = if (iconOnly) 0.dp else 4.dp)
                .size(18.dp),
        )
        if (!iconOnly) Text(label, fontWeight = FontWeight(650), maxLines = 1, softWrap = false)
    }
}

/** At most this many pages are offered as their numbers; more are a slider. */
private const val PAGE_NUMBERS = 20

/** The most pages the 跳转 slider marks each of with a tick; beyond, it slides smoothly and rounds to a page. */
private const val SLIDER_TICKS = 50

/**
 * 跳转: a page, from its number or, for many pages, a slider; a floor typed in; the first page or the latest reply.
 * [page] is the reader's.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun JumpSheet(page: Int, lastPage: Int, onDismiss: () -> Unit, onAction: (ThreadAction) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    var chosen by remember { mutableStateOf(false) }
    // The sheet slides away before the jump, once: a second tap while it slides away does nothing.
    val choose = { action: ThreadAction ->
        if (!chosen) {
            chosen = true
            scope.launch { sheet.hide() }.invokeOnCompletion {
                onDismiss()
                onAction(action)
            }
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        // Scrolls when the keyboard, which the sheet stays above, leaves too little room, as in landscape.
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("跳转", style = MaterialTheme.typography.titleLargeEmphasized)
            if (lastPage <= PAGE_NUMBERS) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (number in 1..lastPage) {
                        val button = Modifier
                            .size(48.dp)
                            .semantics {
                                contentDescription = "第 $number 页"
                                selected = number == page
                            }
                        if (number == page) {
                            Button(onClick = { choose(ThreadAction.GoTo(number)) }, contentPadding = PaddingValues(0.dp), modifier = button) {
                                Text("$number")
                            }
                        } else {
                            OutlinedButton(onClick = { choose(ThreadAction.GoTo(number)) }, contentPadding = PaddingValues(0.dp), modifier = button) {
                                Text("$number")
                            }
                        }
                    }
                }
            } else {
                var value by remember { mutableFloatStateOf(page.toFloat()) }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("第 ${value.roundToInt()} 页，共 $lastPage 页", style = MaterialTheme.typography.titleSmall)
                    Slider(
                        value = value,
                        onValueChange = { value = it },
                        valueRange = 1f..lastPage.toFloat(),
                        // Each page a step while the steps' ticks are far enough apart to see.
                        steps = if (lastPage <= SLIDER_TICKS) lastPage - 2 else 0,
                        onValueChangeFinished = { choose(ThreadAction.GoTo(value.roundToInt())) },
                    )
                }
            }
            FloorField { choose(ThreadAction.GoToFloor(it)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { choose(ThreadAction.GoTo(1)) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "跳到第一楼" },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_first_page),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp),
                    )
                    Text("最早")
                }
                Button(
                    onClick = { choose(ThreadAction.Latest) },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { contentDescription = "跳到最新回复" },
                ) {
                    Icon(
                        painterResource(R.drawable.ic_last_page),
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp),
                    )
                    Text("最新")
                }
            }
        }
    }
}

/** A floor number to go to. */
@Composable
private fun FloorField(onGo: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val floor = text.toIntOrNull()?.takeIf { it >= 1 }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { new -> text = new.filter(Char::isDigit).take(7) },
            label = { Text("楼层") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { floor?.let(onGo) }),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { floor?.let(onGo) }, enabled = floor != null) { Text("跳到楼层") }
    }
}
