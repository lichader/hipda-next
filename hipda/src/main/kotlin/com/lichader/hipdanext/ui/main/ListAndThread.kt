package com.lichader.hipdanext.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.thread.ThreadPane
import com.lichader.hipdanext.ui.thread.ThreadRequest
import com.lichader.hipdanext.ui.thread.ThreadServices

/**
 * On a wide window, as the design's unfolded and tablet layouts: the list, with its navigation bar and 发帖, and
 * the thread open beside it. The list starts wider on a tablet; the divider between them, [listPane], drags it
 * wider or narrower and collapses it.
 */
@Composable
internal fun ListAndThread(
    state: MainScreenState,
    snackbar: SnackbarHostState,
    layout: WindowLayout,
    listPane: ListPaneState,
    listMadeWay: MutableState<Boolean>,
    /** The thread open beside the list, or null for none. */
    openThread: ThreadRequest?,
    onCloseThread: () -> Unit,
    threadServices: ThreadServices,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onAction: (MainAction) -> Unit,
) {
    // Back closes the thread first; the drawer's and the sheets' own Back, composed later, come before it.
    BackHandler(enabled = openThread != null) { onCloseThread() }
    // Two panes at most: while an editor is beside the thread, the list makes way, and comes back after unless the
    // user had collapsed it.
    val editorShown = { shown: Boolean ->
        if (shown && !listPane.collapsed) {
            listMadeWay.value = true
            listPane.collapsed = true
        } else if (!shown && listMadeWay.value) {
            listMadeWay.value = false
            listPane.collapsed = false
        }
    }
    val expanded = layout == WindowLayout.Expanded
    MainScreen(state, snackbar, listWidth = if (expanded) 328.dp else 400.dp, listPane = listPane, onAction = onAction, detail = {
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                // The divider is the gap on the list's side.
                .padding(top = 8.dp, end = 8.dp, bottom = 8.dp)
                .clip(RoundedCornerShape(if (expanded) 28.dp else 24.dp)),
        ) {
            val request = openThread
            if (request == null) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("选择一个帖子", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                // Each thread opened beside the list starts afresh: its own posts' results, editor, quick reply
                // and place in the list, none of the thread shown before.
                key(request) {
                    ThreadPane(
                        request, threadServices, appearance,
                        onAppearance = onAppearance,
                        onClose = onCloseThread,
                        showBack = false,
                        onEditorShown = editorShown,
                    )
                }
            }
        }
    })
}
