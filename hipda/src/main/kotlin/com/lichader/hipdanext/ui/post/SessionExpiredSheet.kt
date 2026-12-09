package com.lichader.hipdanext.ui.post

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.EditorState
import com.lichader.hipdanext.ui.PostViewModel
import com.lichader.hipdanext.ui.main.LoginSheet
import com.lichader.hipdanext.ui.main.LoginViewModel
import com.lichader.hipdanext.utils.UIUtils
import kotlinx.coroutines.launch

/**
 * 登录已过期: while the editor's session has expired, the login sheet opens over it for the account, which logs in as
 * the main screen's sheet does. Once logged in the user is back in the editor, which loads the forum's editor again;
 * the post waits for them to send it again. Closing the sheet leaves the editor as it is.
 */
@Composable
internal fun SessionExpiredSheet(state: EditorState, editor: PostViewModel, settings: HiSettingsHelper) {
    if (!state.sessionExpired) return
    // The editor's own, not a screen's: the main screen beside it has its sheet.
    val login: LoginViewModel = viewModel(key = "session-expired:${editor.draftKey}")
    val form by login.form.collectAsStateWithLifecycle()
    LaunchedEffect(login) {
        login.open(settings.username, settings.secQuestion)
        launch { login.messages.collect(UIUtils::toast) }
        login.loggedIn.collect { editor.loggedIn() }
    }
    val shown = form ?: return
    LoginSheet(
        shown,
        onEdit = login::edit,
        onSubmit = login::submit,
        onClose = {
            // A login on its way finishes first.
            if (!shown.submitting) {
                login.close()
                editor.closeLogin()
            }
        },
        title = "登录已过期",
        note = "重新登录后回到刚才的${if (state.mode == PostHelper.MODE_NEW_THREAD || state.mode == PostHelper.MODE_EDIT_POST) "帖子" else "回复"}。写的内容已经存成草稿，不会丢。",
        submitLabel = "登录并继续",
    )
}
