package com.lichader.hipdanext.ui.post

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.db.Content
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostViewModel

/** Images the post would send that its text doesn't show: keep them, drop them, or go on writing. */
@Composable
internal fun UnusedImagesDialog(state: EditorState, viewModel: PostViewModel) {
    if (state.unusedImages.isEmpty()) return
    AlertDialog(
        onDismissRequest = viewModel::keepWriting,
        title = { Text("未使用的图片") },
        text = {
            Text("有 ${state.unusedImages.size} 张图片未以标签[attachimg]形式显示在帖子中\n\n如果您希望显示这些图片，请选择「保留图片」，否则请选择「丢弃图片」")
        },
        confirmButton = { TextButton(onClick = viewModel::keepUnusedImages) { Text("保留图片") } },
        dismissButton = { TextButton(onClick = viewModel::discardUnusedImages) { Text("丢弃图片") } },
    )
}
@Composable
internal fun TypesDialog(state: EditorState, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分类") },
        text = {
            LazyColumn(Modifier.selectableGroup()) {
                items(state.types.entries.toList(), key = { it.key }) { (id, name) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = id == state.typeId, role = Role.RadioButton) { onChoose(id) },
                    ) {
                        RadioButton(selected = id == state.typeId, onClick = null)
                        Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 恢复输入内容: the latest drafts of other posts, newest first; a tap adds one to the text. */
@Composable
internal fun DraftsDialog(drafts: List<Content>, onRestore: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("恢复输入内容") },
        text = {
            LazyColumn {
                items(drafts) { draft ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onRestore(draft.content) }
                            .padding(vertical = 10.dp),
                    ) {
                        Text(
                            draft.content.replace("\n", " "),
                            style = MaterialTheme.typography.bodyLarge,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(draft.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
