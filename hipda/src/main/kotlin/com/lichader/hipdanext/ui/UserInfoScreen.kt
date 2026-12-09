package com.lichader.hipdanext.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.main.CardRow
import com.lichader.hipdanext.ui.main.LoadMoreNearTheEnd
import com.lichader.hipdanext.ui.main.segment
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.utils.Utils

/** What the user does on 用户信息; [UserInfoActivity] carries them out. */
sealed interface UserInfoAction {
    object Close : UserInfoAction

    /** 发短消息: opens the conversation with the user. */
    object SendMessage : UserInfoAction

    /** 看他的帖子 or 显示信息: [show] is whether the threads are now shown; the first time loads them. */
    data class ShowThreads(val show: Boolean) : UserInfoAction

    /** On a wide window the threads show beside the profile from the start; the first time loads them. */
    object ThreadsPaneShown : UserInfoAction

    /** A thread of the user; [atLastPage] for a long press, which opens its last page. */
    data class OpenThread(val item: ListItem, val atLastPage: Boolean) : UserInfoAction

    object LoadMoreThreads : UserInfoAction

    /** 重试 under the threads' failure: the page that failed, once. */
    object RetryThreads : UserInfoAction

    /** The avatar was tapped: load it again, bypassing the cache. */
    object RefreshAvatar : UserInfoAction

    /** 加入黑名单 or 移出黑名单, after the user confirmed it. */
    data class ChangeBlacklist(val add: Boolean) : UserInfoAction
}

/** How wide the content gets on a phone's wide window, so lines stay readable and the cards don't stretch. */
private val ContentWidth = 600.dp

/** Narrower than a button's usual padding, so the three actions fit on one line on most phones. */
private val ActionPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

private val Outer = 24.dp
private val Inner = 6.dp

/**
 * 用户信息: a large avatar, the name and the user ID, the actions, then the stat cards, the signature and the other
 * profile lines. On a phone the content is one column, at most [ContentWidth] wide and centred, and 看他的帖子 shows the
 * user's threads in place of the profile. On a wide window, unfolded or a tablet, the profile is a column on the left
 * and the user's threads are always on the right: the first time they show, their first page loads with the profile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserInfoScreen(
    uid: String,
    state: UserInfoViewModel.UiState,
    threads: SimpleListViewModel.UiState,
    onAction: (UserInfoAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var threadsShown by rememberSaveable { mutableStateOf(false) }
    // 加入黑名单 (true) or 移出黑名单 (false), while the user is asked to confirm it.
    var confirm by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var avatarLoads by remember { mutableIntStateOf(0) }
    // Each list keeps its place when the window folds or unfolds.
    val listState = rememberLazyListState()
    val profileState = rememberLazyListState()
    val threadsState = rememberLazyListState()
    val layout = currentWindowLayout()
    val wide = layout == WindowLayout.Expanded || layout == WindowLayout.Large

    val header: @Composable () -> Unit = {
        Header(uid, state, avatarLoads) {
            onAction(UserInfoAction.RefreshAvatar)
            avatarLoads++
        }
    }
    val topBar: @Composable () -> Unit = {
        TopAppBar(
            title = { Text("用户信息") },
            navigationIcon = {
                IconButton(onClick = { onAction(UserInfoAction.Close) }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surfaceContainer),
        )
    }

    if (wide) {
        // Each time the wide layout appears; the activity loads the threads only the first time.
        LaunchedEffect(Unit) { onAction(UserInfoAction.ThreadsPaneShown) }
        Row(
            Modifier
                .fillMaxSize()
                .background(colors.surfaceContainer)
                .safeDrawingPadding(),
        ) {
            Column(Modifier.width(if (layout == WindowLayout.Large) 400.dp else 344.dp).fillMaxHeight()) {
                topBar()
                LazyColumn(
                    state = profileState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item(key = "header") { header() }
                    item(key = "actions") {
                        // Stacked and centred under the name, as the column is narrow.
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            Arrangement.spacedBy(8.dp),
                            Alignment.CenterHorizontally,
                        ) {
                            SendMessageButton(state, onAction)
                            BlacklistButton(state) { confirm = !state.blacklisted }
                        }
                    }
                    profileRows(state)
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(colors.surfaceContainerLow),
            ) {
                Text(
                    "他的帖子",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp).semantics { heading() },
                )
                LazyColumn(
                    state = threadsState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    threadRows(threads, onAction, label = null)
                }
            }
        }
    } else {
        Scaffold(containerColor = colors.surfaceContainer, topBar = topBar) { padding ->
            val direction = LocalLayoutDirection.current
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = padding.calculateStartPadding(direction), top = padding.calculateTopPadding(), end = padding.calculateEndPadding(direction)),
                Alignment.TopCenter,
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                    modifier = Modifier.widthIn(max = ContentWidth).fillMaxWidth(),
                ) {
                    item(key = "header") { header() }
                    item(key = "actions") {
                        // Sized to their labels and centred; on a narrow phone the last one wraps to a second line.
                        FlowRow(
                            Modifier.fillMaxWidth().padding(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SendMessageButton(state, onAction)
                            FilledTonalButton(
                                onClick = {
                                    threadsShown = !threadsShown
                                    onAction(UserInfoAction.ShowThreads(threadsShown))
                                },
                                enabled = state.loaded,
                                contentPadding = ActionPadding,
                            ) { Text(if (threadsShown) "显示信息" else "看他的帖子") }
                            BlacklistButton(state) { confirm = !state.blacklisted }
                        }
                    }
                    if (threadsShown) {
                        threadRows(threads, onAction, label = "他的帖子")
                    } else {
                        profileRows(state)
                    }
                }
            }
        }
    }

    LoadMoreNearTheEnd(listState, threads.loading, threads.items.size, enabled = !wide && threadsShown && !threads.complete) {
        onAction(UserInfoAction.LoadMoreThreads)
    }
    LoadMoreNearTheEnd(threadsState, threads.loading, threads.items.size, enabled = wide && !threads.complete) {
        onAction(UserInfoAction.LoadMoreThreads)
    }

    confirm?.let { add ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (add) "加入黑名单" else "移出黑名单") },
            text = { Text(if (add) "确定要将 ${state.username} 加入黑名单吗？" else "确定要将 ${state.username} 移出黑名单吗？") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    onAction(UserInfoAction.ChangeBlacklist(add))
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}

/** The avatar, which loads again when tapped, the name, the user ID and whether the user is online. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Header(uid: String, state: UserInfoViewModel.UiState, avatarLoads: Int, onAvatarClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val source = state.avatarUrl?.takeIf { it.isNotEmpty() }?.let { url -> AvatarSource { url } }
        key(avatarLoads) {
            Avatar(
                uid,
                state.username,
                96.dp,
                source,
                modifier = Modifier.clickable(role = Role.Button, onClickLabel = "刷新头像", onClick = onAvatarClick),
                contentDescription = "头像",
            )
        }
        Text(
            state.username,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text("UID: $uid", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        if (state.online) {
            Text("目前在线", style = MaterialTheme.typography.labelLarge, color = colors.primary)
        }
    }
}

@Composable
private fun SendMessageButton(state: UserInfoViewModel.UiState, onAction: (UserInfoAction) -> Unit) {
    Button(
        onClick = { onAction(UserInfoAction.SendMessage) },
        enabled = state.loaded,
        contentPadding = ActionPadding,
    ) {
        Icon(painterResource(R.drawable.ic_mail), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text("发短消息", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

/** 加入黑名单 or 移出黑名单, outlined in the error colour, apart from the other actions. */
@Composable
private fun BlacklistButton(state: UserInfoViewModel.UiState, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        enabled = state.loaded,
        contentPadding = ActionPadding,
        border = BorderStroke(1.dp, if (state.loaded) colors.error else colors.onSurface.copy(alpha = 0.12f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.error),
    ) {
        Icon(painterResource(R.drawable.ic_block), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(if (state.blacklisted) "移出黑名单" else "加入黑名单", modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

/** The profile: loading or failing in place, or the stat cards, the signature and the lines. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.profileRows(state: UserInfoViewModel.UiState) {
    if (state.loading) {
        item(key = "loading") {
            Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { LoadingIndicator() }
        }
        return
    }
    if (state.error != null) {
        item(key = "error") {
            Text(
                state.error,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(8.dp),
            )
        }
        return
    }
    val stats = state.stats
    if (stats.isNotEmpty()) {
        item(key = "stats") {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                stats.forEachIndexed { index, stat ->
                    val start = if (index == 0) Outer else Inner
                    val end = if (index == stats.lastIndex) Outer else Inner
                    Surface(
                        shape = RoundedCornerShape(topStart = start, bottomStart = start, topEnd = end, bottomEnd = end),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            // A long count, such as a five-digit 页面访问量 in the wide layout's narrow column, gets smaller
                            // until it fits instead of being cut short.
                            val style = MaterialTheme.typography.titleLargeEmphasized
                            Text(
                                stat.value,
                                style = style,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize, stepSize = 1.sp),
                            )
                            Text(stat.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
    val signature = state.signature
    if (signature != null) {
        segment("签名", listOf(signature), null, { text, shape, modifier ->
            Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
            }
        })
    }
    val details = state.details
    if (details.isNotEmpty()) {
        segment("资料", details, { it.first + it.second }, { (label, value), shape, modifier ->
            Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                    if (label.isNotEmpty()) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), textAlign = if (label.isEmpty()) TextAlign.Start else TextAlign.End)
                }
            }
        })
    }
}

/**
 * The user's threads, as the thread list's rows, under [label]; a long press opens a thread's last page, as before. A
 * user who never posted a thread is told apart from a failure, which shows why with 重试.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun LazyListScope.threadRows(
    threads: SimpleListViewModel.UiState,
    onAction: (UserInfoAction) -> Unit,
    label: String?,
) {
    if (threads.items.isEmpty()) {
        when {
            threads.loading -> item(key = "loading-threads") {
                Box(Modifier.fillMaxWidth().padding(top = 32.dp), Alignment.Center) { LoadingIndicator() }
            }
            threads.error != null -> item(key = "threads-failed") { ThreadsFailed(threads.error, onAction) }
            threads.complete -> item(key = "no-threads") {
                Text(
                    "还没有发过帖子",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
                )
            }
        }
        return
    }
    segment(label, threads.items, null, { item, shape, modifier ->
        CardRow(
            uid = "",
            author = null,
            time = Utils.shortyTime(item.time),
            title = item.title.orEmpty(),
            shape = shape,
            avatars = null,
            onClick = { onAction(UserInfoAction.OpenThread(item, atLastPage = false)) },
            onLongClick = { onAction(UserInfoAction.OpenThread(item, atLastPage = true)) },
            longClickLabel = "打开最后一页",
            modifier = modifier,
            details = item.forum?.takeIf { it.isNotBlank() }?.let { forum ->
                { Text(forum, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            },
        )
    })
    if (threads.loading) {
        item(key = "loading-more-threads") {
            Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { LoadingIndicator() }
        }
    } else if (threads.error != null) {
        item(key = "threads-failed") { ThreadsFailed(threads.error, onAction) }
    }
}

/** 加载失败, the reason and 重试, in place of the threads or after the ones loaded. */
@Composable
private fun ThreadsFailed(reason: String, onAction: (UserInfoAction) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterHorizontally,
    ) {
        Text("加载失败", style = MaterialTheme.typography.titleMedium)
        Text(reason, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        FilledTonalButton(onClick = { onAction(UserInfoAction.RetryThreads) }, modifier = Modifier.padding(top = 8.dp)) { Text("重试") }
    }
}
