package com.lichader.hipdanext.ui.main

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R

/** 打开站内地址: an address on the forum, such as a thread's, opened in the app. */
@Composable
internal fun OpenUrlDialog(dialog: UrlDialog, onAction: (MainAction) -> Unit) {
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

@Composable
internal fun ForumsDrawer(state: MainScreenState, onAppearance: () -> Unit, onAction: (MainAction) -> Unit) {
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
            DrawerLink("屏蔽", R.drawable.ic_block) { onAction(MainAction.Blacklist) }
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
