package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// What the main screen's list pages share: the frame that refreshes when pulled, the list in it, its heading, the
// rows that say it is loading or empty, and loading its next page near the end.

/**
 * A page in the list's place, inside [contentPadding] but for its bottom, which the list runs on under. With
 * [onRefresh], pulling refreshes it: the indicator shows until that load ends, or until [resetKey] changes, as well
 * as while [refreshing]. Without, as for search results, pulling does nothing, so it shows nothing either.
 */
@Composable
internal fun RefreshFrame(
    loading: Boolean,
    contentPadding: PaddingValues,
    onRefresh: (() -> Unit)?,
    refreshing: Boolean = false,
    resetKey: Any? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(loading, resetKey) { if (!loading) pulled = false }
    val direction = LocalLayoutDirection.current
    val modifier = Modifier
        .fillMaxSize()
        .padding(
            start = contentPadding.calculateStartPadding(direction),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(direction),
        )
    if (onRefresh != null) {
        PullToRefreshBox(
            isRefreshing = pulled || refreshing,
            onRefresh = {
                pulled = true
                onRefresh()
            },
            modifier = modifier,
            content = content,
        )
    } else {
        Box(modifier, content = content)
    }
}

/**
 * A page's list, which scrolls to the top when the navigation bar's current button is tapped. Its end has room for
 * the navigation bar, [bar] tall, and [endRoom] more, so nothing covers the last row.
 */
@Composable
internal fun PageList(listState: LazyListState, bar: Dp, endRoom: Dp = 24.dp, content: LazyListScope.() -> Unit) {
    ScrollToTopEffect(listState)
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bar + endRoom),
        modifier = Modifier.fillMaxSize(),
        content = content,
    )
}

/** A page's heading, such as the forum's name. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PageHeading(name: String, modifier: Modifier = Modifier) {
    Text(
        name,
        style = MaterialTheme.typography.displaySmallEmphasized,
        modifier = modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
    )
}

internal fun LazyListScope.headingItem(text: String) {
    item(key = "heading") { PageHeading(text) }
}

/** What a page says when it has nothing to show, or nothing that matches the search. */
internal fun LazyListScope.emptyItem(text: String) {
    item(key = "empty") {
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, top = 16.dp),
        )
    }
}

/**
 * A loading indicator: in the room of the rows while the list's first page loads, or with [more], at the end while
 * the next one does.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun LazyListScope.loadingItem(key: String, more: Boolean = false) {
    item(key = key) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(if (more) PaddingValues(16.dp) else PaddingValues(top = 64.dp)),
            Alignment.Center,
        ) { LoadingIndicator() }
    }
}

/**
 * Asks for the next page of a list of [size] items near its end, while [enabled]. Once per list size, so a page that
 * failed or added nothing isn't asked for again and again; scrolling well away from the end and back asks again, as
 * does another list in its place.
 */
@Composable
internal fun LoadMoreNearTheEnd(listState: LazyListState, loading: Boolean, size: Int, enabled: Boolean = true, onLoadMore: () -> Unit) {
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)
    // Before the first layout there are no items to be near the end of, or away from it.
    val nearEnd by remember(listState) { derivedStateOf { listState.rowsAfterLastVisible()?.let { it < LOAD_MORE_AHEAD } == true } }
    // Further than near, so the loading row coming and going at the end never counts as the user scrolling away.
    val awayFromEnd by remember(listState) { derivedStateOf { listState.rowsAfterLastVisible()?.let { it >= 2 * LOAD_MORE_AHEAD } == true } }
    var askedAtSize by remember(listState) { mutableIntStateOf(-1) }
    LaunchedEffect(awayFromEnd, size) {
        if (awayFromEnd || size == 0) askedAtSize = -1
    }
    LaunchedEffect(nearEnd, loading, size, enabled) {
        if (enabled && nearEnd && !loading && size > 0 && askedAtSize != size) {
            askedAtSize = size
            currentOnLoadMore()
        }
    }
}

/** How many rows follow the last one shown; null before the first layout. */
private fun LazyListState.rowsAfterLastVisible(): Int? {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull()?.index ?: return null
    return info.totalItemsCount - 1 - last
}

private const val LOAD_MORE_AHEAD = 5
