package com.lichader.hipdanext.ui.setting

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.segment

/** What the blacklist screen asks for. */
sealed interface BlacklistAction {
    data object Close : BlacklistAction
    data object Refresh : BlacklistAction
    data class Remove(val username: String) : BlacklistAction
    /** A thread folds the blacklisted users' posts, or hides them. */
    data class FoldPosts(val fold: Boolean) : BlacklistAction
}

private val ContentWidth = 600.dp

/**
 * 黑名单: the blacklisted users as a segmented list, each with 移出. The forum's list names users only, without their
 * user IDs, so the avatars are the letter ones. Pulling the list down loads it again. Below the list, a switch sets
 * whether a thread folds these users' posts to one row or hides them.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlacklistScreen(state: BlacklistViewModel.UiState, onAction: (BlacklistAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // Pulling shows the indicator until that load ends; the first load shows its own in the middle.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.refreshing) { if (!state.refreshing) pulled = false }
    Scaffold(
        containerColor = colors.surfaceContainer,
        topBar = {
            TopAppBar(
                title = { Text("黑名单") },
                navigationIcon = {
                    IconButton(onClick = { onAction(BlacklistAction.Close) }) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainer),
            )
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        PullToRefreshBox(
            isRefreshing = pulled,
            onRefresh = {
                pulled = true
                onAction(BlacklistAction.Refresh)
            },
            modifier = Modifier
                .fillMaxSize()
                .padding(start = padding.calculateStartPadding(direction), top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction)),
        ) {
            Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
                LazyColumn(
                    state = rememberLazyListState(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                    modifier = Modifier.widthIn(max = ContentWidth).fillMaxWidth(),
                ) {
                    when {
                        !state.loaded -> item(key = "loading") {
                            Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { LoadingIndicator() }
                        }
                        state.usernames.isEmpty() -> item(key = "empty") {
                            Box(Modifier.fillMaxWidth().padding(top = 48.dp), Alignment.Center) {
                                Text("黑名单是空的", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                            }
                        }
                        else -> segment(null, state.usernames, key = { it }, row = { username, shape, modifier ->
                            Surface(shape = shape, color = colors.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                ) {
                                    // The list has no user IDs, so the name stands in for the ID that colours the letter.
                                    Avatar(username, username, 40.dp, avatars = null)
                                    Text(
                                        username,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(horizontal = 16.dp),
                                    )
                                    TextButton(onClick = { onAction(BlacklistAction.Remove(username)) }, enabled = username !in state.removing) {
                                        Text("移出")
                                    }
                                }
                            }
                        })
                    }
                    item(key = "fold") {
                        SettingsGroup("帖子里") {
                            SwitchRow("显示被屏蔽用户的楼层", state.foldPosts, "折叠成一行，可以展开。关掉就完全隐藏") {
                                onAction(BlacklistAction.FoldPosts(it))
                            }
                        }
                    }
                }
            }
        }
    }
}
