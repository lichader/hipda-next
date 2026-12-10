package com.lichader.hipdanext.ui.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.setting.ImportError

/** How wide the login sheet gets on a wide window; it is centred. */
private val SheetWidth = 560.dp

/**
 * 登录 as a bottom sheet over the main screen, sending its [MainAction]s, with 导入设置文件 for a new phone;
 * [importError] tells why the file picked couldn't be imported.
 */
@Composable
internal fun LoginSheet(form: LoginForm, importError: String?, onAction: (MainAction) -> Unit) {
    LoginSheet(
        form,
        onEdit = { username, password, question, answer -> onAction(MainAction.EditLogin(username, password, question, answer)) },
        onSubmit = { onAction(MainAction.SubmitLogin) },
        onClose = { onAction(MainAction.CloseLogin) },
        title = "登录 HiPDA",
        note = "登录后才能看帖和发帖。密码只用来登录论坛，不保存在手机上。",
        onImport = { onAction(MainAction.ImportSettings) },
        importError = importError,
    )
}

/**
 * 登录 as a bottom sheet: [title], and [note] under it if there is one; username, password with a toggle to show it,
 * the security question and its answer, and [submitLabel], which shows its progress while the login is on its way.
 * The forum's reason for a refusal shows under the fields. A sheet whose login is on its way cannot be dragged away.
 * With [onImport], 导入设置文件 follows, and [importError] under it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoginSheet(
    form: LoginForm,
    onEdit: (username: String, password: String, question: String, answer: String) -> Unit,
    onSubmit: () -> Unit,
    onClose: () -> Unit,
    title: String,
    note: String? = null,
    submitLabel: String = "登录",
    onImport: (() -> Unit)? = null,
    importError: String? = null,
) {
    val submitting by rememberUpdatedState(form.submitting)
    val sheetState = rememberModalBottomSheetState(
        // Fully open: the keyboard needs the room.
        skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || !submitting },
    )
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState, sheetMaxWidth = SheetWidth) {
        var showPassword by remember { mutableStateOf(false) }
        val titles = stringArrayResource(R.array.pref_login_question_list_titles)
        val values = stringArrayResource(R.array.pref_login_question_list_values)
        val edit = onEdit
        val submit = { if (form.canSubmit) onSubmit() }

        Column(
            Modifier
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (note == null) {
                Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
                    Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            OutlinedTextField(
                value = form.username,
                onValueChange = { edit(it, form.password, form.question, form.answer) },
                label = { Text("用户名") },
                singleLine = true,
                enabled = !form.submitting,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.password,
                onValueChange = { edit(form.username, it, form.question, form.answer) },
                label = { Text("密码") },
                singleLine = true,
                enabled = !form.submitting,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            painterResource(if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = if (showPassword) "隐藏密码" else "显示密码",
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            var menu by remember { mutableStateOf(false) }
            val selected = values.indexOf(form.question).coerceAtLeast(0)
            Box(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = titles[selected],
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("安全提问") },
                    enabled = !form.submitting,
                    trailingIcon = { Icon(painterResource(R.drawable.ic_arrow_drop_down), contentDescription = null) },
                    modifier = Modifier.fillMaxWidth(),
                )
                // A tap anywhere on the field opens the choices, which a read-only field does not do by itself.
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(enabled = !form.submitting, role = Role.DropdownList, onClickLabel = "选择安全提问") { menu = true },
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    titles.forEachIndexed { index, title ->
                        DropdownMenuItem(
                            text = { Text(title) },
                            onClick = {
                                menu = false
                                edit(form.username, form.password, values[index], form.answer)
                            },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = form.answer,
                onValueChange = { edit(form.username, form.password, form.question, it) },
                label = { Text("回答") },
                singleLine = true,
                enabled = !form.submitting,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )

            if (form.error != null) {
                Text(
                    form.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            Button(onClick = { submit() }, enabled = form.canSubmit, modifier = Modifier.fillMaxWidth()) {
                if (form.submitting) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                        Text("正在登录...")
                    }
                } else {
                    Text(submitLabel)
                }
            }
            if (onImport != null) {
                TextButton(
                    onClick = onImport,
                    enabled = !form.submitting,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .offset(y = (-8).dp),
                ) {
                    Icon(painterResource(R.drawable.ic_upload_file), contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("导入设置文件")
                }
                if (importError != null) ImportError(importError)
            }
        }
    }
}
