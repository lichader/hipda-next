package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R

/**
 * The account's avatar, which opens the account menu. Logged out, it is a button that logs in, or with saved accounts
 * opens the menu to choose one.
 */
@Composable
internal fun AccountButton(account: AccountEntry?, saved: List<AccountEntry>, avatars: AvatarSource?, onAction: (MainAction) -> Unit) {
    if (account == null && saved.isEmpty()) {
        IconButton(onClick = { onAction(MainAction.Login) }) {
            Icon(painterResource(R.drawable.ic_person), contentDescription = "登录")
        }
        return
    }
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) {
            if (account == null) {
                Icon(painterResource(R.drawable.ic_person), contentDescription = "登录")
            } else {
                // The avatar fills the button's 40 dp circle.
                Avatar(account.uid, account.username, 40.dp, avatars, contentDescription = "我的账号")
            }
        }
        AccountMenu(menu, onDismiss = { menu = false }, account, saved, avatars, onAction)
    }
}

/**
 * The account menu, from the account button: the saved accounts, the signed-in one marked, to switch to another;
 * 添加账号; and with an account, 退出登录. Taking a saved account off the list and logging out each ask first.
 */
@Composable
internal fun AccountMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    account: AccountEntry?,
    saved: List<AccountEntry>,
    avatars: AvatarSource?,
    onAction: (MainAction) -> Unit,
) {
    var confirmLogout by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<String?>(null) }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        saved.forEach { entry ->
            val current = entry.username.equals(account?.username, ignoreCase = true)
            DropdownMenuItem(
                text = { Text(entry.username, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                // Only the signed-in account's picture, which shows already: the others' would each be a request.
                leadingIcon = { Avatar(entry.uid, entry.username, 24.dp, avatars.takeIf { current }) },
                trailingIcon = {
                    if (current) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = "当前账号")
                    } else {
                        IconButton(onClick = { onDismiss(); confirmRemove = entry.username }) {
                            Icon(painterResource(R.drawable.ic_action_cancel), contentDescription = "移除 ${entry.username}")
                        }
                    }
                },
                onClick = {
                    onDismiss()
                    if (!current) onAction(MainAction.SwitchAccount(entry.username))
                },
            )
        }
        DropdownMenuItem(
            text = { Text("添加账号") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            onClick = { onDismiss(); onAction(MainAction.AddAccount) },
        )
        if (account != null) {
            HorizontalDivider()
            DropdownMenuItem(text = { Text("退出登录") }, onClick = { onDismiss(); confirmLogout = true })
        }
    }
    if (confirmLogout && account != null) {
        LogoutDialog(account.username, onDismiss = { confirmLogout = false }) { forget ->
            confirmLogout = false
            onAction(MainAction.Logout(forget))
        }
    }
    confirmRemove?.let { username ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("移除账号？") },
            text = { Text("从保存的账号中移除 <$username>？再用它需要重新登录。") },
            confirmButton = {
                TextButton(onClick = { confirmRemove = null; onAction(MainAction.RemoveAccount(username)) }) { Text("移除") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("取消") } },
        )
    }
}

/** 退出登录, and whether to forget the account too. */
@Composable
internal fun LogoutDialog(username: String, onDismiss: () -> Unit, onLogout: (forget: Boolean) -> Unit) {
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
