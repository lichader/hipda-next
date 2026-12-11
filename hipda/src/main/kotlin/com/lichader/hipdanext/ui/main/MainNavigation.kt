package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import com.lichader.hipdanext.R

/**
 * Beside the detail, the list's width as the user dragged it, and whether they collapsed it. It lasts through
 * rotation and recreation, not past the app.
 */
@Stable
class ListPaneState(width: Dp = Dp.Unspecified, collapsed: Boolean = false) {
    /** The width the user dragged the list to, or [Dp.Unspecified] for the layout's own. */
    var width by mutableStateOf(width)
    var collapsed by mutableStateOf(collapsed)

    companion object {
        val Saver = listSaver<ListPaneState, Any>(
            save = { listOf(it.width.value, it.collapsed) },
            restore = { ListPaneState(Dp(it[0] as Float), it[1] as Boolean) },
        )
    }
}

@Composable
fun rememberListPaneState(): ListPaneState = rememberSaveable(saver = ListPaneState.Saver) { ListPaneState() }

/** The narrowest the list goes beside the detail. */
internal val MinListWidth = 280.dp

/** The narrowest the detail goes beside the list. */
internal val MinDetailWidth = 360.dp

internal val ListDividerWidth = 24.dp

/** How much wider or narrower the divider's accessibility actions make the list. */
private val ListWidthStep = 40.dp

/**
 * The destinations in a pill that floats over the bottom of the list, clear of the system navigation bar: each with
 * its icon above its label, the selected one's icon on a filled indicator.
 */
@Composable
internal fun FloatingNavigationBar(page: Destination, unreadMessages: Int, unsent: Int, onSelect: (Destination) -> Unit) {
    ShortNavigationBar(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        // The margins around the pill keep it off the system bars.
        windowInsets = WindowInsets(0),
        modifier = Modifier
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
            // Raised as the FAB above it is: both float over the list.
            .shadow(6.dp, CircleShape),
    ) {
        Destination.entries.forEach { destination ->
            // 消息's unread messages, and 我的's posts that did not go out.
            val (count, counted) = when (destination) {
                Destination.Messages -> unreadMessages to "条新消息"
                Destination.Me -> unsent to "条没有发出"
                else -> 0 to ""
            }
            ShortNavigationBarItem(
                selected = destination == page,
                onClick = { onSelect(destination) },
                icon = {
                    BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
                        Icon(painterResource(destination.icon), contentDescription = null)
                    }
                },
                label = { Text(destination.label) },
                // The badge's number alone doesn't say what it counts.
                modifier = Modifier.semantics { if (count > 0) stateDescription = "$count $counted" },
            )
        }
    }
}

/**
 * Between the list and the detail: a grip that drags the list to a width in [widths], and a button that collapses the
 * list and then, at the window's edge, brings it back as wide as it was. Screen readers get both as actions.
 */
@Composable
internal fun ListDivider(pane: ListPaneState, width: Dp, widths: ClosedRange<Dp>) {
    val density = LocalDensity.current
    val collapsed = pane.collapsed
    val toggle = { pane.collapsed = !collapsed }
    // A drag's steps come faster than the screen recomposes, so each one adds to the width the last one left.
    val current = { if (pane.width.isSpecified) pane.width.coerceIn(widths) else width }
    val resize = { to: Dp -> pane.width = to.coerceIn(widths) }
    Column(
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(ListDividerWidth)
            .fillMaxHeight()
            .draggable(
                state = rememberDraggableState { delta -> resize(current() + with(density) { delta.toDp() }) },
                orientation = Orientation.Horizontal,
                enabled = !collapsed,
            )
            .semantics {
                contentDescription = "列表分隔条"
                customActions = buildList {
                    add(CustomAccessibilityAction(if (collapsed) "展开列表" else "收起列表") { toggle(); true })
                    if (!collapsed && width < widths.endInclusive) {
                        add(CustomAccessibilityAction("加宽列表") { resize(current() + ListWidthStep); true })
                    }
                    if (!collapsed && width > widths.start) {
                        add(CustomAccessibilityAction("缩窄列表") { resize(current() - ListWidthStep); true })
                    }
                }
            },
    ) {
        Surface(
            onClick = toggle,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(24.dp),
        ) {
            Icon(
                painterResource(if (collapsed) R.drawable.ic_chevron_right else R.drawable.ic_chevron_left),
                contentDescription = if (collapsed) "展开列表" else "收起列表",
                modifier = Modifier.padding(2.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        // The grip, as Material's drag handle draws it; its place stays when the list is collapsed, so the button
        // doesn't move.
        Box(
            Modifier
                .size(width = 4.dp, height = 48.dp)
                .background(if (collapsed) Color.Transparent else MaterialTheme.colorScheme.outline, CircleShape),
        )
    }
}
