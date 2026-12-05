package com.lichader.hipdanext.ui.theme

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo

/** The redesign's layouts by window size. */
enum class WindowLayout {
    /**
     * Under 840 dp wide, such as a folded phone's cover screen: one pane, a navigation bar, forums in a modal drawer
     * and 发帖 as an extended FAB. The design is for under 600 dp; 600 to 840 dp keeps it too, as two panes need 840.
     */
    Compact,

    /**
     * 840 dp wide and up, such as an unfolded inner screen: the thread list, with its navigation bar and 发帖, and the
     * thread side by side, split on the fold so no text crosses the hinge.
     */
    Expanded,

    /** Half-folded with the hinge across: the thread reads on the top half, its controls sit on the bottom half. */
    Tabletop,

    /** 1200 dp wide and up, a tablet: a wider thread list, with its navigation bar and 发帖, and the thread. */
    Large,
}

/** The layout for the window as it is now; it changes as the device folds, unfolds or rotates. */
@Composable
fun currentWindowLayout(): WindowLayout {
    val widthDp = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp().value }
    return windowLayout(widthDp, currentWindowAdaptiveInfo().windowPosture.isTabletop)
}

internal fun windowLayout(widthDp: Float, tabletop: Boolean): WindowLayout = when {
    tabletop -> WindowLayout.Tabletop
    widthDp >= 1200 -> WindowLayout.Large
    widthDp >= 840 -> WindowLayout.Expanded
    else -> WindowLayout.Compact
}
