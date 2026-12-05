package com.lichader.hipdanext.ui.thread

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AppearanceSheet
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.ScrollTarget
import com.lichader.hipdanext.utils.Utils
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** What the thread screen shows besides the view model's state. */
data class ThreadScreenExtras(
    /** The forum's name, for the chip above the title; empty if unknown. */
    val forumName: String = "",
    /** The thread's starter, who gets the 楼主 tag on every page. */
    val starterUid: String = "",
    /** The user's own uid and name: their posts can be edited and deleted. */
    val ownUid: String = "",
    val ownName: String = "",
    val avatars: AvatarSource? = null,
    /** Post text, with the reader's size and line spacing settings applied. */
    val postStyle: TextStyle = TextStyle(fontSize = 17.sp, lineHeight = 26.sp),
    /** The 外观与字号 settings, which can be changed while reading. */
    val appearance: Appearance = Appearance(),
    /** Whether an author is on the user's blacklist; as on the current thread screen, their posts are hidden. */
    val blacklisted: (String) -> Boolean = { false },
    /** False beside the thread list, where the thread has no back button. */
    val showBack: Boolean = true,
)

sealed interface ThreadAction {
    data object Back : ThreadAction
    data object AuthorOnly : ThreadAction
    data object Share : ThreadAction
    data object Reply : ThreadAction
    data class GoTo(val page: Int) : ThreadAction
    data object Retry : ThreadAction
    data object Login : ThreadAction
    data class Tap(val tap: PostTap) : ThreadAction
    /** Votes in the thread's poll for the options with these IDs. */
    data class Vote(val answers: List<String>) : ThreadAction
    data class ReplyTo(val post: Post) : ThreadAction
    data class Quote(val post: Post) : ThreadAction
    data class SharePost(val post: Post) : ThreadAction
    data class Copy(val post: Post) : ThreadAction
    data class Edit(val post: Post) : ThreadAction
    /** Deletes [post], or empties it where the forum doesn't allow deleting; the user confirmed it. */
    data class Delete(val post: Post) : ThreadAction
    data class UserInfo(val uid: String, val name: String) : ThreadAction
    data class Warnings(val uid: String) : ThreadAction
    data object CloseWarnings : ThreadAction
    data object Refresh : ThreadAction
    data object ToggleFavorite : ThreadAction
    data object ToggleAttention : ThreadAction
    data object OpenInBrowser : ThreadAction
    data object CopyAddress : ThreadAction
    data class ChangeAppearance(val appearance: Appearance) : ThreadAction
}

/** Whether the thread is in the user's 收藏 and 关注 lists, for the 更多 menu's wording. */
data class SavedState(val favorite: Boolean = false, val attention: Boolean = false)

/**
 * The redesigned thread screen on a phone: the title, then the page's posts as a segmented list, and a floating
 * toolbar for paging with reply as its button. The toolbar folds away to the button while the reader scrolls down.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThreadScreen(
    state: ThreadScreenViewModel.UiState,
    extras: ThreadScreenExtras,
    snackbar: SnackbarHostState,
    onScrolled: () -> Unit,
    saved: SavedState = SavedState(),
    /** Half-folded, as on a table: the posts above the fold, the reading controls below it. */
    tabletop: Boolean = false,
    /** Told the floor of the post at the top of the screen whenever it changes. */
    onReading: (Int) -> Unit = {},
    onAction: (ThreadAction) -> Unit,
) {
    val listState = rememberLazyListState()
    var expanded by rememberSaveable { mutableStateOf(true) }
    var jumping by rememberSaveable { mutableStateOf(false) }
    var appearanceSheet by rememberSaveable { mutableStateOf(false) }

    // Folds the toolbar while scrolling down, opens it again on the way up.
    LaunchedEffect(listState) {
        var last = 0
        snapshotFlow { listState.firstVisibleItemIndex * 10_000 + listState.firstVisibleItemScrollOffset }.collect {
            if (it > last + 24) expanded = false else if (it < last - 24) expanded = true
            last = it
        }
    }
    // Brings the post the page was opened for into view: the first post, the last one or one a link pointed at.
    LaunchedEffect(state.scrollTo, state.posts) {
        if (state.posts.isEmpty()) return@LaunchedEffect
        when (val target = state.scrollTo) {
            ScrollTarget.Top -> return@LaunchedEffect
            ScrollTarget.LastPost -> listState.scrollToItem(HEADER_ITEMS + state.posts.lastIndex)
            is ScrollTarget.Post -> state.posts.indexOfFirst { it.pid == target.pid }
                .takeIf { it >= 0 }?.let { listState.scrollToItem(HEADER_ITEMS + it) }
            is ScrollTarget.Floor -> state.posts.indexOfLast { it.floor <= target.floor }
                .takeIf { it >= 0 }?.let { listState.scrollToItem(HEADER_ITEMS + it) }
        }
        onScrolled()
    }
    // Tells which post is at the top of the screen, so the thread can open there next time.
    val reading by rememberUpdatedState(onReading)
    LaunchedEffect(listState, state.posts) {
        val posts = state.posts
        snapshotFlow { posts.getOrNull((listState.firstVisibleItemIndex - HEADER_ITEMS).coerceAtLeast(0))?.floor }
            .collect { floor -> if (floor != null) reading(floor) }
    }
    LaunchedEffect(state.page) { if (state.scrollTo == ScrollTarget.Top) listState.scrollToItem(0) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = { TopBar(state, saved, extras.showBack, onAppearance = { appearanceSheet = true }, onAction) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding()),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                when {
                    state.loggedOut -> Message("未登录", "登录后查看帖子", "登录") { onAction(ThreadAction.Login) }
                    state.posts.isEmpty() && state.error != null -> Message("加载失败", state.error, "重试") { onAction(ThreadAction.Retry) }
                    state.posts.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
                    else -> Posts(state, extras, listState, onAction)
                }
                if (state.loading && state.posts.isNotEmpty()) {
                    LoadingIndicator(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp),
                    )
                }
                if (state.lastPage > 0 && !tabletop) {
                    HorizontalFloatingToolbar(
                        expanded = expanded,
                        floatingActionButton = {
                            FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = { onAction(ThreadAction.Reply) }) {
                                Icon(painterResource(R.drawable.ic_reply), contentDescription = "回复")
                            }
                        },
                        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .navigationBarsPadding()
                            .padding(start = 16.dp, bottom = 16.dp),
                    ) {
                        PageButton(R.drawable.ic_first_page, "第一页", state.page > 1) { onAction(ThreadAction.GoTo(1)) }
                        PageButton(R.drawable.ic_chevron_left, "上一页", state.page > 1) { onAction(ThreadAction.GoTo(state.page - 1)) }
                        TextButton(
                            onClick = { jumping = true },
                            enabled = state.lastPage > 1,
                            modifier = Modifier.semantics { contentDescription = "第 ${state.page} 页，共 ${state.lastPage} 页，跳页" },
                        ) { Text("${state.page} / ${state.lastPage}", fontWeight = FontWeight(650)) }
                        PageButton(R.drawable.ic_chevron_right, "下一页", state.page < state.lastPage) { onAction(ThreadAction.GoTo(state.page + 1)) }
                        PageButton(R.drawable.ic_last_page, "最后一页", state.page < state.lastPage) { onAction(ThreadAction.GoTo(state.lastPage)) }
                    }
                }
            }
            if (tabletop) {
                ReadingControls(
                    state, extras.appearance, onAction,
                    Modifier
                        .fillMaxWidth()
                        .weight(1f),
                )
            }
        }
    }
    state.warnings?.let { warnings ->
        AlertDialog(
            onDismissRequest = { onAction(ThreadAction.CloseWarnings) },
            title = { Text(warnings.title) },
            text = { Text(warnings.text) },
            confirmButton = { TextButton(onClick = { onAction(ThreadAction.CloseWarnings) }) { Text("关闭") } },
        )
    }
    if (appearanceSheet) {
        AppearanceSheet(
            extras.appearance,
            onChange = { onAction(ThreadAction.ChangeAppearance(it)) },
            onDismiss = { appearanceSheet = false },
        )
    }
    if (jumping) {
        JumpDialog(state.page, state.lastPage, onDismiss = { jumping = false }) {
            jumping = false
            onAction(ThreadAction.GoTo(it))
        }
    }
}

/** The forum chip, title and floor count above the posts. */
private const val HEADER_ITEMS = 1

@Composable
private fun TopBar(
    state: ThreadScreenViewModel.UiState,
    saved: SavedState,
    showBack: Boolean,
    onAppearance: () -> Unit,
    onAction: (ThreadAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .statusBarsPadding()
            .fillMaxWidth()
            .height(64.dp)
            .padding(start = 12.dp, end = 8.dp),
    ) {
        if (showBack) {
            Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
                IconButton(onClick = { onAction(ThreadAction.Back) }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回")
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Surface(shape = RoundedCornerShape(24.dp), color = colors.surfaceContainerLowest) {
            Row {
                IconToggleButton(checked = state.authorOnly != null, onCheckedChange = { onAction(ThreadAction.AuthorOnly) }) {
                    Icon(painterResource(R.drawable.ic_person), contentDescription = "只看楼主")
                }
                IconButton(onClick = { onAction(ThreadAction.Share) }) {
                    Icon(painterResource(R.drawable.ic_share), contentDescription = "分享")
                }
                ThreadMenu(saved, onAppearance, onAction)
            }
        }
    }
}

@Composable
private fun Posts(
    state: ThreadScreenViewModel.UiState,
    extras: ThreadScreenExtras,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onAction: (ThreadAction) -> Unit,
) {
    LazyColumn(
        state = listState,
        // Room at the end for the toolbar, so it never covers the last post.
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 120.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(key = "header") { Header(state, extras) }
        itemsIndexed(state.posts, key = { _, post -> post.pid }) { index, post ->
            val top = if (index == 0) 24.dp else 6.dp
            val bottom = if (index == state.posts.lastIndex) 24.dp else 6.dp
            if (extras.blacklisted(post.author)) {
                HiddenPost(
                    post.floor,
                    RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                    Modifier.padding(bottom = if (index == state.posts.lastIndex) 0.dp else 2.dp),
                )
                return@itemsIndexed
            }
            PostCard(
                post,
                starter = post.uid == extras.starterUid || (state.page == 1 && index == 0 && post.floor == 1),
                extras,
                RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom),
                onAction,
                Modifier.padding(bottom = if (index == state.posts.lastIndex) 0.dp else 2.dp),
            )
        }
    }
}

@Composable
private fun Header(state: ThreadScreenViewModel.UiState, extras: ThreadScreenExtras) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (extras.forumName.isNotEmpty()) {
            Text(
                extras.forumName,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSecondaryContainer,
                modifier = Modifier
                    .background(colors.secondaryContainer, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Text(state.title, style = MaterialTheme.typography.headlineMediumEmphasized)
        if (state.authorOnly != null) {
            Text("只看楼主", style = MaterialTheme.typography.bodyMedium, color = colors.primary)
        }
    }
}

/** A blacklisted user's post: only its floor shows. */
@Composable
private fun HiddenPost(floor: Int, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = shape, color = colors.surfaceContainerLowest, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("黑名单用户的帖子已隐藏", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(
                "#$floor",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .background(colors.surfaceContainerLow, RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/** A post: who wrote it, when and on which floor, then its content. */
@Composable
private fun PostCard(
    post: Post,
    starter: Boolean,
    extras: ThreadScreenExtras,
    shape: androidx.compose.ui.graphics.Shape,
    onAction: (ThreadAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var showActions by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    // As on the current thread screen, a long press on a post offers what can be done with it.
    Surface(
        shape = shape,
        color = colors.surfaceContainerLowest,
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    showActions = true
                })
            }
            .semantics {
                onLongClick(label = "帖子操作") {
                    showActions = true
                    true
                }
            },
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Avatar(
                    post.uid, post.author, 40.dp, extras.avatars,
                    modifier = Modifier.clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                )
                Column(
                    Modifier
                        .weight(1f)
                        .clickable(onClickLabel = "查看用户信息") { onAction(ThreadAction.UserInfo(post.uid, post.author)) },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(post.author, style = MaterialTheme.typography.titleSmallEmphasized, color = colors.primary)
                        if (starter) {
                            Text(
                                "楼主",
                                fontSize = 11.sp,
                                fontWeight = FontWeight(650),
                                color = colors.onTertiaryContainer,
                                modifier = Modifier
                                    .background(colors.tertiaryContainer, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(postTime(post.time), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                // A warned post's floor shows in the error colours, and opens the warnings, as on the current screen.
                Text(
                    "#${post.floor}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = if (post.warned) colors.onErrorContainer else colors.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (post.warned) colors.errorContainer else colors.surfaceContainerLow)
                        .then(
                            if (post.warned) {
                                Modifier
                                    .semantics { stateDescription = "已被警告" }
                                    .clickable(onClickLabel = "查看警告") { onAction(ThreadAction.Warnings(post.uid)) }
                            } else Modifier,
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            PostBody(post.parts, extras.postStyle) { onAction(ThreadAction.Tap(it)) }
            post.poll?.let { poll -> PollView(poll) { onAction(ThreadAction.Vote(it)) } }
            post.status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
    }
    if (showActions) {
        val own = (extras.ownUid.isNotEmpty() && post.uid == extras.ownUid) ||
            (extras.ownName.isNotEmpty() && post.author.equals(extras.ownName, ignoreCase = true))
        PostActions(
            post, own,
            onDismiss = { showActions = false },
            onDelete = { confirmDelete = true },
            onSelect = { selecting = true },
            onAction = onAction,
        )
    }
    // As 文字选择 on the current thread screen: any part of the post's words can be selected and copied.
    if (selecting) {
        AlertDialog(
            onDismissRequest = { selecting = false },
            title = { Text("选择文字") },
            text = {
                SelectionContainer(Modifier.verticalScroll(rememberScrollState())) {
                    Text(postText(post.parts), style = MaterialTheme.typography.bodyLarge)
                }
            },
            confirmButton = { TextButton(onClick = { selecting = false }) { Text("关闭") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("删除本帖？") },
            text = { Text("确认删除发表的内容吗？\n\n注意：此操作不可恢复。\n\n如帖子可以删除，则进行删除，否则清空帖子内容以及图片和附件。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onAction(ThreadAction.Delete(post)) }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } },
        )
    }
}

/** The forum's "发表于 2026-12-4 08:29", as short as the thread list's times: "今天 08:29". */
internal fun postTime(time: String): String = Utils.shortyTime(time.removePrefix("发表于").trim())

/** 更多 on the thread, the current thread screen's other actions. */
@Composable
private fun ThreadMenu(saved: SavedState, onAppearance: () -> Unit, onAction: (ThreadAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val choose = { action: ThreadAction ->
        open = false
        onAction(action)
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "更多") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("刷新") }, onClick = { choose(ThreadAction.Refresh) })
            DropdownMenuItem(
                text = { Text(if (saved.favorite) "取消收藏" else "添加收藏") },
                onClick = { choose(ThreadAction.ToggleFavorite) },
            )
            DropdownMenuItem(
                text = { Text(if (saved.attention) "取消关注" else "添加关注") },
                onClick = { choose(ThreadAction.ToggleAttention) },
            )
            DropdownMenuItem(text = { Text("浏览器打开") }, onClick = { choose(ThreadAction.OpenInBrowser) })
            DropdownMenuItem(text = { Text("复制帖子地址") }, onClick = { choose(ThreadAction.CopyAddress) })
            DropdownMenuItem(
                text = { Text("外观与字号") },
                onClick = {
                    open = false
                    onAppearance()
                },
            )
        }
    }
}

/** A post's actions: reply to it, quote, share or copy it; the user's own posts can be edited and deleted ([onDelete] asks first). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PostActions(
    post: Post,
    own: Boolean,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
    onAction: (ThreadAction) -> Unit,
) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // The sheet slides away before what was chosen happens.
    val choose = { then: () -> Unit ->
        scope.launch { sheet.hide() }.invokeOnCompletion {
            onDismiss()
            then()
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet) {
        Column(Modifier.padding(bottom = 16.dp)) {
            Text(
                "#${post.floor} · ${post.author}",
                style = MaterialTheme.typography.titleMediumEmphasized,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            )
            val item = @Composable { label: String, then: () -> Unit ->
                ListItem(
                    headlineContent = { Text(label) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .clickable { choose(then) }
                        .padding(horizontal = 8.dp),
                )
            }
            item("回复") { onAction(ThreadAction.ReplyTo(post)) }
            item("引用") { onAction(ThreadAction.Quote(post)) }
            item("分享") { onAction(ThreadAction.SharePost(post)) }
            item("复制文字") { onAction(ThreadAction.Copy(post)) }
            item("选择文字", onSelect)
            if (own) {
                item("编辑") { onAction(ThreadAction.Edit(post)) }
                item("快速删除", onDelete)
            }
        }
    }
}

/**
 * Below the fold of a half-folded phone, as the design's tabletop layout: paging with a slider, 只看楼主, the post
 * text size, and replying. The design's 倒序浏览 waits until the app can show a thread newest first.
 */
@Composable
private fun ReadingControls(
    state: ThreadScreenViewModel.UiState,
    appearance: Appearance,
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PageButton(R.drawable.ic_first_page, "第一页", state.page > 1) { onAction(ThreadAction.GoTo(1)) }
                    var page by remember(state.page) { mutableFloatStateOf(state.page.toFloat()) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("第 ${page.roundToInt()} 页，共 ${state.lastPage} 页", style = MaterialTheme.typography.titleSmall)
                        if (state.lastPage > 1) {
                            Slider(
                                value = page,
                                onValueChange = { page = it },
                                valueRange = 1f..state.lastPage.toFloat(),
                                steps = (state.lastPage - 2).coerceAtLeast(0),
                                onValueChangeFinished = { if (page.roundToInt() != state.page) onAction(ThreadAction.GoTo(page.roundToInt())) },
                            )
                        }
                    }
                    PageButton(R.drawable.ic_last_page, "最后一页", state.page < state.lastPage) { onAction(ThreadAction.GoTo(state.lastPage)) }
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
                val size = appearance.postSizeAdjust
                SingleChoiceSegmentedButtonRow(Modifier.semantics { contentDescription = "字号" }) {
                    SegmentedButton(
                        selected = false,
                        enabled = size > POST_SIZES.first,
                        onClick = { onAction(ThreadAction.ChangeAppearance(appearance.copy(postSizeAdjust = size - 1))) },
                        shape = SegmentedButtonDefaults.itemShape(0, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "减小帖子字号" },
                    ) { Text("A−") }
                    SegmentedButton(
                        selected = size == 0,
                        onClick = { onAction(ThreadAction.ChangeAppearance(appearance.copy(postSizeAdjust = 0))) },
                        shape = SegmentedButtonDefaults.itemShape(1, 3),
                        icon = {},
                    ) { Text("默认") }
                    SegmentedButton(
                        selected = false,
                        enabled = size < POST_SIZES.last,
                        onClick = { onAction(ThreadAction.ChangeAppearance(appearance.copy(postSizeAdjust = size + 1))) },
                        shape = SegmentedButtonDefaults.itemShape(2, 3),
                        icon = {},
                        modifier = Modifier.semantics { contentDescription = "增大帖子字号" },
                    ) { Text("A+") }
                }
            }
            // Replying opens the editor, until the app has a quick-reply box.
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

/** The post text sizes 外观与字号 offers. */
private val POST_SIZES = -3..8

@Composable
private fun PageButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled) { Icon(painterResource(icon), contentDescription = description) }
}

/** 跳页: a slider over the thread's pages. */
@Composable
private fun JumpDialog(page: Int, lastPage: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var value by remember { mutableFloatStateOf(page.toFloat()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("跳到第 ${value.toInt()} 页") },
        text = {
            Slider(
                value = value,
                onValueChange = { value = it },
                valueRange = 1f..lastPage.toFloat(),
                steps = (lastPage - 2).coerceAtLeast(0),
            )
        },
        confirmButton = { TextButton(onClick = { onGo(value.toInt()) }) { Text("跳转") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun Message(title: String, text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp, bottom = 24.dp),
        )
        Button(onClick = onClick) { Text(button) }
    }
}
