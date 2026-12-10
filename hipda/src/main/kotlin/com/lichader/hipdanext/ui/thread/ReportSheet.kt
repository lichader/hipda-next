package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * The sheet for reporting a post to the moderators: what a report does, the form's reasons to pick from if it has
 * any, the reason to type, and 举报 and 取消. A failure shows the forum's message and keeps the text; once the
 * report is in, the sheet shows the forum's confirmation.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
fun ReportSheet(
    state: ReportViewModel.UiState,
    onReason: (String) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // Scrolls when the keyboard, which the sheet stays above, leaves too little room, as in landscape.
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("举报 ${state.label}", style = MaterialTheme.typography.titleMediumEmphasized)
            when {
                state.sent != null -> {
                    Text(state.sent, style = MaterialTheme.typography.bodyLarge)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(onClick = onDismiss) { Text("关闭") }
                    }
                }
                state.form == null -> {
                    if (state.loading) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), Alignment.Center) { LoadingIndicator() }
                    } else {
                        Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = onDismiss) { Text("取消") }
                    }
                }
                else -> {
                    Text("举报会发给版主。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (state.form.reasons.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (reason in state.form.reasons) {
                                FilterChip(
                                    selected = state.reason == reason,
                                    onClick = { onReason(reason) },
                                    label = { Text(reason) },
                                    enabled = !state.sending,
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = state.reason,
                        onValueChange = onReason,
                        label = { Text("举报理由") },
                        supportingText = {
                            Text(state.error ?: "${state.reason.length}/${state.maxLength}")
                        },
                        isError = state.error != null,
                        enabled = !state.sending,
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        TextButton(onClick = onDismiss) { Text("取消") }
                        Button(onClick = onSend, enabled = state.canSend) { Text(if (state.sending) "正在举报…" else "举报") }
                    }
                }
            }
        }
    }
}
