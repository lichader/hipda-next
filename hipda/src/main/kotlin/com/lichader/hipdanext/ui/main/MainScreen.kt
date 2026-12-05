package com.lichader.hipdanext.ui.main

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import kotlinx.coroutines.launch

/** A forum the user follows, as the drawer lists it. */
data class ForumEntry(val fid: Int, val name: String)

/** The signed-in account. */
data class AccountEntry(val username: String, val uid: String)

/** Where users' avatar pictures are, by user ID; null for a user without one. */
fun interface AvatarSource {
    fun url(uid: String): String?
}

/** 打开站内地址: the address typed so far, and whether the app can open it. */
data class UrlDialog(val text: String, val valid: Boolean)

/** The navigation bar's destinations. 论坛 is this screen; the others open their screens. */
/**
 * How the main screen navigates, by the window's width: a bar under the list on phones, a rail on unfolded foldables,
 * and a drawer that stays open on tablets, where the forums and the other destinations are always at hand.
 */
enum class MainNavigation { Bar, Rail, Drawer }

enum class Destination(val label: String, @param:DrawableRes val icon: Int) {
    Forums("论坛", R.drawable.ic_forum),
    NewPosts("新帖", R.drawable.ic_bolt),
    Messages("消息", R.drawable.ic_mail),
    Favorites("收藏", R.drawable.ic_bookmark),
    History("历史", R.drawable.ic_history),
}

/** What the main screen shows. */
data class MainScreenState(
    val forums: List<ForumEntry>,
    val forum: ForumEntry,
    val threads: List<ThreadSummary>,
    val loading: Boolean,
    /** The forum's thread types, 全部 first; empty if it has none. */
    val types: List<ThreadType> = emptyList(),
    /** The type shown, or empty for 全部. */
    val typeId: String = "",
    /** The list is loading again from its first page, for another type: the rows give way to a loading indicator. */
    val reloading: Boolean = false,
    /** The rows are the ones saved when the list was last shown, while its first page loads again. */
    val refreshingSaved: Boolean = false,
    /** The forum said the session is gone. */
    val loggedOut: Boolean,
    val account: AccountEntry?,
    /** Unread private messages and thread notifications, for the 消息 badge. */
    val unreadMessages: Int,
    /** Avatar pictures, or null to show the letter avatars only, as the avatar setting may ask on mobile data. */
    val avatars: AvatarSource? = null,
    val appearance: Appearance = Appearance(),
    /** The forum's threads are in the order they were started rather than of their latest reply. */
    val sortByPostTime: Boolean = false,
    /** Pinned threads are listed; the user can hide them. */
    val showSticky: Boolean = true,
    /** The threads the user has opened, by ID: their rows are a shade darker. */
    val visited: Set<String> = emptySet(),
    /** How many replies each opened thread had when the user last read to its end, where that is known. */
    val seenReplies: Map<String, Int> = emptyMap(),
    /** 打开站内地址, while it is open. */
    val urlDialog: UrlDialog? = null,
    /** The thread open beside the list, on a wide window. */
    val selected: String? = null,
)

/** What the user asked the main screen to do. */
sealed interface MainAction {
    data class SelectForum(val forum: ForumEntry) : MainAction
    data class SelectType(val typeId: String) : MainAction
    data object Refresh : MainAction
    data object LoadMore : MainAction
    /** Opens [thread], at its last reply if [atLastPage]. */
    data class OpenThread(val thread: ThreadSummary, val atLastPage: Boolean = false) : MainAction
    data class SortByPostTime(val byPostTime: Boolean) : MainAction
    data class ShowSticky(val show: Boolean) : MainAction
    data object NewThread : MainAction
    data object Search : MainAction
    data class Open(val destination: Destination) : MainAction
    data object MyThreads : MainAction
    data object MyReplies : MainAction
    data object ThreadNotifications : MainAction
    data object Settings : MainAction
    data object Login : MainAction
    data class ChangeAppearance(val appearance: Appearance) : MainAction
    /** 打开站内地址: ask for an address, as typed, to open. */
    data object AskForUrl : MainAction
    data class EditUrl(val text: String) : MainAction
    data class OpenUrl(val text: String) : MainAction
    data object CloseUrlDialog : MainAction
    /** Log out; [forget] also forgets the account, as 退出并清除登录信息 does. */
    data class Logout(val forget: Boolean) : MainAction
}

/**
 * The redesigned main screen on a phone: a search app bar, the forum's threads, a navigation bar and the forums in a
 * modal drawer.
 */
@Composable
fun MainScreen(
    state: MainScreenState,
    snackbar: SnackbarHostState,
    navigation: MainNavigation = MainNavigation.Bar,
    /** What shows beside the list, on a wide window. */
    detail: (@Composable () -> Unit)? = null,
    onAction: (MainAction) -> Unit,
) {
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var appearanceSheet by rememberSaveable { mutableStateOf(false) }
    val openDrawer = { scope.launch { drawerState.open() }; Unit }
    val showAppearance = {
        scope.launch { drawerState.close() }
        appearanceSheet = true
    }
    val body = @Composable {
        Row(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            when (navigation) {
                MainNavigation.Bar -> Unit
                MainNavigation.Rail -> MainNavigationRail(state, onMenu = openDrawer, onAction)
                MainNavigation.Drawer -> PermanentDrawer(state, showAppearance, onAction)
            }
            val listWidth = if (navigation == MainNavigation.Drawer) 400.dp else 328.dp
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                topBar = { SearchAppBar(state, onMenu = openDrawer.takeIf { navigation == MainNavigation.Bar }, onAction = onAction) },
                bottomBar = { if (navigation == MainNavigation.Bar) MainNavigationBar(state.unreadMessages, onAction) },
                floatingActionButton = {
                    if (navigation == MainNavigation.Bar && !state.loggedOut) {
                        ExtendedFloatingActionButton(
                            onClick = { onAction(MainAction.NewThread) },
                            icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                            text = { Text("发帖") },
                            // The button doesn't pass its label on to screen readers by itself.
                            modifier = Modifier.semantics { contentDescription = "发帖" },
                        )
                    }
                },
                snackbarHost = { SnackbarHost(snackbar) },
                modifier = if (detail != null) Modifier.width(listWidth) else Modifier.weight(1f),
            ) { padding ->
                ThreadList(state, padding, onAction)
            }
            if (detail != null) {
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) { detail() }
            }
        }
    }
    if (navigation == MainNavigation.Drawer) {
        body()
    } else {
        BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ForumsDrawer(state, onAppearance = showAppearance) { action ->
                    scope.launch { drawerState.close() }
                    onAction(action)
                }
            },
        ) { body() }
    }
    state.urlDialog?.let { OpenUrlDialog(it, onAction) }
    if (appearanceSheet) {
        AppearanceSheet(
            state.appearance,
            onChange = { onAction(MainAction.ChangeAppearance(it)) },
            onDismiss = { appearanceSheet = false },
        )
    }
}

/** A search field shaped bar: the forums button, a tap target that opens search in this forum, and the account. */
@Composable
private fun SearchAppBar(state: MainScreenState, onMenu: (() -> Unit)?, onAction: (MainAction) -> Unit) {
    Surface(
        onClick = { onAction(MainAction.Search) },
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
            // With a rail or an open drawer, the forums are there, not behind this button.
            if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    Icon(painterResource(R.drawable.ic_menu), contentDescription = "论坛列表")
                }
            } else {
                Icon(
                    painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp),
                )
            }
            Text(
                "在 ${state.forum.name} 中搜索",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp),
            )
            AccountButton(state.account, state.avatars, onAction)
        }
    }
}

@Composable
private fun AccountButton(account: AccountEntry?, avatars: AvatarSource?, onAction: (MainAction) -> Unit) {
    if (account == null) {
        IconButton(onClick = { onAction(MainAction.Login) }) {
            Icon(painterResource(R.drawable.ic_person), contentDescription = "登录")
        }
        return
    }
    var menu by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            Avatar(account.uid, account.username, 32.dp, avatars, contentDescription = "我的账号")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("我的帖子") }, onClick = { menu = false; onAction(MainAction.MyThreads) })
            DropdownMenuItem(text = { Text("我的回复") }, onClick = { menu = false; onAction(MainAction.MyReplies) })
            DropdownMenuItem(text = { Text("退出登录") }, onClick = { menu = false; confirmLogout = true })
        }
    }
    if (confirmLogout) {
        LogoutDialog(account.username, onDismiss = { confirmLogout = false }) { forget ->
            confirmLogout = false
            onAction(MainAction.Logout(forget))
        }
    }
}

/** 打开站内地址: an address on the forum, such as a thread's, opened in the app. */
@Composable
private fun OpenUrlDialog(dialog: UrlDialog, onAction: (MainAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(MainAction.CloseUrlDialog) },
        title = { Text("打开站内地址") },
        text = {
            OutlinedTextField(
                value = dialog.text,
                onValueChange = { onAction(MainAction.EditUrl(it)) },
                label = { Text("地址") },
                singleLine = true,
                isError = dialog.text.isNotBlank() && !dialog.valid,
            )
        },
        confirmButton = {
            TextButton(onClick = { onAction(MainAction.OpenUrl(dialog.text)) }, enabled = dialog.valid) { Text("打开") }
        },
        dismissButton = { TextButton(onClick = { onAction(MainAction.CloseUrlDialog) }) { Text("取消") } },
    )
}

/** 退出登录, and whether to forget the account too, as the current main screen asks. */
@Composable
private fun LogoutDialog(username: String, onDismiss: () -> Unit, onLogout: (forget: Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("退出登录？") },
        text = { Text("退出当前登录用户 <$username>？") },
        confirmButton = {
            Row {
                TextButton(onClick = { onLogout(true) }) { Text("退出并清除登录信息") }
                TextButton(onClick = { onLogout(false) }) { Text("退出") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@Composable
private fun MainNavigationBar(unreadMessages: Int, onAction: (MainAction) -> Unit) {
    ShortNavigationBar {
        Destination.entries.forEach { destination ->
            ShortNavigationBarItem(
                selected = destination == Destination.Forums,
                onClick = { if (destination != Destination.Forums) onAction(MainAction.Open(destination)) },
                icon = {
                    BadgedBox(badge = {
                        if (destination == Destination.Messages && unreadMessages > 0) Badge { Text("$unreadMessages") }
                    }) {
                        Icon(painterResource(destination.icon), contentDescription = null)
                    }
                },
                label = { Text(destination.label) },
            )
        }
    }
}

/** The bar's destinations down the side, under the button that opens the forums and the one that starts a thread. */
@Composable
private fun MainNavigationRail(state: MainScreenState, onMenu: () -> Unit, onAction: (MainAction) -> Unit) {
    NavigationRail(
        containerColor = Color.Transparent,
        header = {
            IconButton(onClick = onMenu) {
                Icon(painterResource(R.drawable.ic_menu), contentDescription = "论坛列表")
            }
            if (!state.loggedOut) {
                FloatingActionButton(
                    onClick = { onAction(MainAction.NewThread) },
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    modifier = Modifier.padding(top = 4.dp, bottom = 24.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_edit), contentDescription = "发帖")
                }
            }
        },
    ) {
        Destination.entries.forEach { destination ->
            NavigationRailItem(
                selected = destination == Destination.Forums,
                onClick = { if (destination != Destination.Forums) onAction(MainAction.Open(destination)) },
                icon = {
                    BadgedBox(badge = {
                        if (destination == Destination.Messages && state.unreadMessages > 0) Badge { Text("${state.unreadMessages}") }
                    }) {
                        Icon(painterResource(destination.icon), contentDescription = null)
                    }
                },
                label = { Text(destination.label) },
                // The item leaves its icon, with the badge, out of what a screen reader hears.
                modifier = Modifier.semantics {
                    if (destination == Destination.Messages && state.unreadMessages > 0) stateDescription = "${state.unreadMessages} 条新消息"
                },
            )
        }
    }
}

/** On a tablet, the drawer stays open: starting a thread, the forums, then the user's own places and the settings. */
@Composable
private fun PermanentDrawer(state: MainScreenState, onAppearance: () -> Unit, onAction: (MainAction) -> Unit) {
    PermanentDrawerSheet(
        drawerContainerColor = Color.Transparent,
        modifier = Modifier.width(280.dp),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                "HiPDA Next",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
            )
            if (!state.loggedOut) {
                ExtendedFloatingActionButton(
                    onClick = { onAction(MainAction.NewThread) },
                    icon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                    text = { Text("发帖") },
                    elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
                    modifier = Modifier
                        .padding(start = 4.dp, bottom = 8.dp)
                        .semantics { contentDescription = "发帖" },
                )
            }
            DrawerHeading("论坛")
            state.forums.forEach { forum ->
                NavigationDrawerItem(
                    label = { Text(forum.name) },
                    selected = forum.fid == state.forum.fid,
                    icon = { Icon(painterResource(R.drawable.ic_forum), contentDescription = null) },
                    onClick = { onAction(MainAction.SelectForum(forum)) },
                )
            }
            DrawerHeading("我的")
            DrawerLink("今日新帖", Destination.NewPosts.icon) { onAction(MainAction.Open(Destination.NewPosts)) }
            NavigationDrawerItem(
                label = { Text(Destination.Messages.label) },
                selected = false,
                icon = { Icon(painterResource(Destination.Messages.icon), contentDescription = null) },
                badge = { if (state.unreadMessages > 0) Text("${state.unreadMessages}") },
                onClick = { onAction(MainAction.Open(Destination.Messages)) },
            )
            DrawerLink(Destination.Favorites.label, Destination.Favorites.icon) { onAction(MainAction.Open(Destination.Favorites)) }
            DrawerLink("浏览记录", Destination.History.icon) { onAction(MainAction.Open(Destination.History)) }
            DrawerLink("信息提醒", R.drawable.ic_notifications) { onAction(MainAction.ThreadNotifications) }
            DrawerLink("外观与字号", R.drawable.ic_text_format, onAppearance)
            DrawerLink("打开站内地址", R.drawable.ic_link) { onAction(MainAction.AskForUrl) }
            DrawerLink("设置", R.drawable.ic_settings) { onAction(MainAction.Settings) }
        }
    }
}

@Composable
private fun DrawerHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun ForumsDrawer(state: MainScreenState, onAppearance: () -> Unit, onAction: (MainAction) -> Unit) {
    ModalDrawerSheet {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Text(
                "HiPDA Next",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp),
            )
            state.account?.let { account ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                ) {
                    Avatar(account.uid, account.username, 40.dp, state.avatars)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(account.username, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "UID ${account.uid}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                "论坛",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
            )
            state.forums.forEach { forum ->
                NavigationDrawerItem(
                    label = { Text(forum.name) },
                    selected = forum.fid == state.forum.fid,
                    icon = { Icon(painterResource(R.drawable.ic_forum), contentDescription = null) },
                    onClick = { onAction(MainAction.SelectForum(forum)) },
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            DrawerLink("信息提醒", R.drawable.ic_notifications) { onAction(MainAction.ThreadNotifications) }
            DrawerLink("外观与字号", R.drawable.ic_text_format, onAppearance)
            DrawerLink("打开站内地址", R.drawable.ic_link) { onAction(MainAction.AskForUrl) }
            DrawerLink("设置", R.drawable.ic_settings) { onAction(MainAction.Settings) }
        }
    }
}

@Composable
private fun DrawerLink(label: String, @DrawableRes icon: Int, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = false,
        icon = { Icon(painterResource(icon), contentDescription = null) },
        onClick = onClick,
    )
}
