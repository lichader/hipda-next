package com.lichader.hipdanext.ui.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.ConnectedButtons
import com.lichader.hipdanext.ui.main.segment

/** What the 屏蔽 screen asks for. */
sealed interface BlacklistAction {
    data object Close : BlacklistAction
    data object Refresh : BlacklistAction
    data class Remove(val username: String) : BlacklistAction
    /** A thread folds the blacklisted users' posts, or hides them. */
    data class FoldPosts(val fold: Boolean) : BlacklistAction
    data class AddKeyword(val word: String) : BlacklistAction
    data class RemoveKeyword(val word: String) : BlacklistAction
}

private val ContentWidth = 600.dp

/**
 * 屏蔽, with two lists the buttons at the top switch between. 用户: the blacklisted users as a segmented list, each with
 * 移出. The forum's list names users only, without their user IDs, so the avatars are the letter ones. Pulling the list
 * down loads it again. 关键词: a field that adds a keyword, and the keywords, each with how many threads it left out
 * today and 移出. Below either list, a switch sets whether a thread folds the blacklisted users' posts to one row or
 * hides them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlacklistScreen(state: BlacklistViewModel.UiState, onAction: (BlacklistAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var keywordsTab by rememberSaveable { mutableStateOf(false) }
    // Pulling shows the indicator until that load ends; the first load shows its own in the middle.
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(state.refreshing) { if (!state.refreshing) pulled = false }
    Scaffold(
        containerColor = colors.surfaceContainer,
        topBar = {
            TopAppBar(
                title = { Text("屏蔽") },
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
        Column(
            Modifier
                .fillMaxSize()
                .padding(start = padding.calculateStartPadding(direction), top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.widthIn(max = ContentWidth).padding(start = 12.dp, end = 12.dp, bottom = 4.dp)) {
                ConnectedButtons(
                    listOf(if (state.loaded) "用户 · ${state.usernames.size}" else "用户", "关键词 · ${state.keywords.size}"),
                    if (keywordsTab) 1 else 0,
                    fill = true,
                ) { keywordsTab = it == 1 }
            }
            val bottom = padding.calculateBottomPadding()
            if (keywordsTab) {
                BlockList(bottom) { keywords(state, onAction) }
            } else {
                PullToRefreshBox(
                    isRefreshing = pulled,
                    onRefresh = {
                        pulled = true
                        onAction(BlacklistAction.Refresh)
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    BlockList(bottom) { users(state, onAction) }
                }
            }
        }
    }
}

/** A tab's list, kept narrow on a wide window. */
@Composable
private fun BlockList(bottom: Dp, content: LazyListScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), Alignment.TopCenter) {
        LazyColumn(
            state = rememberLazyListState(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottom + 24.dp),
            modifier = Modifier.widthIn(max = ContentWidth).fillMaxWidth(),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.users(state: BlacklistViewModel.UiState, onAction: (BlacklistAction) -> Unit) {
    when {
        !state.loaded -> item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { LoadingIndicator() }
        }
        state.usernames.isEmpty() -> item(key = "empty") {
            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), Alignment.Center) {
                Text("没有屏蔽的用户", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        else -> segment(null, state.usernames, key = { it }, row = { username, shape, modifier ->
            Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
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
    footnote("屏蔽的用户保存在论坛账号里，在帖子长按一楼也可以屏蔽。下拉可以刷新。")
    foldSwitch(state, onAction)
}

private fun LazyListScope.keywords(state: BlacklistViewModel.UiState, onAction: (BlacklistAction) -> Unit) {
    item(key = "add") { AddKeyword(onAction) }
    segment(null, state.keywords, key = { it.word }, row = { keyword, shape, modifier ->
        Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.heightIn(min = 64.dp).padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Column(Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(keyword.word, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (keyword.filteredToday > 0) "今天过滤了 ${keyword.filteredToday} 个帖子" else "今天没有遇到",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onAction(BlacklistAction.RemoveKeyword(keyword.word)) }) { Text("移出") }
            }
        }
    })
    footnote("标题里有这些词的帖子，不会出现在帖子列表、新帖和搜索结果里。关键词只存在这台手机上，跟着当前账号。")
    foldSwitch(state, onAction)
}

/** 添加关键词 and 添加; the keyboard's done key adds too. */
@Composable
private fun AddKeyword(onAction: (BlacklistAction) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val add = {
        if (text.isNotBlank()) {
            onAction(BlacklistAction.AddKeyword(text.trim()))
            text = ""
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 12.dp),
    ) {
        TextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("添加关键词") },
            placeholder = { Text("例如：代购") },
            singleLine = true,
            shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = add, enabled = text.isNotBlank()) { Text("添加") }
    }
}

private fun LazyListScope.footnote(text: String) {
    item(key = "footnote") {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
        )
    }
}

private fun LazyListScope.foldSwitch(state: BlacklistViewModel.UiState, onAction: (BlacklistAction) -> Unit) {
    item(key = "fold") {
        SettingsGroup("帖子里") {
            SwitchRow("显示被屏蔽用户的楼层", state.foldPosts, "折叠成一行，可以展开。关掉就完全隐藏") {
                onAction(BlacklistAction.FoldPosts(it))
            }
        }
    }
}
