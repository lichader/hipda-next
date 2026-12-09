package com.lichader.hipdanext.ui.drafts

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.thread.ThreadRequest
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.Constants
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * 草稿, opened from the main screen's drawer and from its notice of posts that did not go out; drawn by [DraftsScreen].
 * A reply or an edit goes on in its thread, at its page; a new thread in the editor, whose result shows here.
 */
@AndroidEntryPoint
class DraftsActivity : AppCompatActivity() {

    @Inject lateinit var settings: HiSettingsHelper
    @Inject lateinit var postSender: PostSender

    private val viewModel: DraftsViewModel by viewModels()
    private val snackbar = SnackbarHostState()
    private lateinit var sessionId: String

    // The app's 字体大小, in place of the system's when the user chose one.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        sessionId = savedInstanceState?.getString(STATE_SESSION) ?: UUID.randomUUID().toString()
        val appearance = readAppearance(settings)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                DraftsScreen(state, snackbar, onAction = ::onAction)
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.events.collect(::onEvent) }
                launch { postSender.events.events.collect(::onPostEvent) }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // A draft may have been written, changed or sent since.
        viewModel.refresh()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SESSION, sessionId)
    }

    private fun onAction(action: DraftsAction) {
        when (action) {
            DraftsAction.Close -> finish()
            is DraftsAction.Open -> viewModel.open(action.draft)
            is DraftsAction.Delete -> viewModel.delete(action.draft.key)
            is DraftsAction.Check -> viewModel.check(action.id)
            is DraftsAction.Resend -> viewModel.resend(action.id)
            is DraftsAction.Edit -> viewModel.edit(action.id)
            is DraftsAction.DeleteUnsent -> viewModel.deleteUnsent(action.id)
        }
    }

    private fun onEvent(event: DraftsViewModel.Event) {
        when (event) {
            is DraftsViewModel.Event.Message -> lifecycleScope.launch { snackbar.showSnackbar(event.text) }
            is DraftsViewModel.Event.Open -> open(event.draft)
            is DraftsViewModel.Event.Deleted -> lifecycleScope.launch {
                if (snackbar.showSnackbar("已删除 1 条草稿", actionLabel = "撤销") == SnackbarResult.ActionPerformed) {
                    viewModel.undo(event.draft)
                }
            }
        }
    }

    /**
     * Goes on with [draft]: a new thread in the editor; a reply or an edit in its thread, opened at the post it is about
     * or at the page it was written on, as opening the thread anywhere else would load it.
     */
    private fun open(draft: Draft) {
        if (draft.mode == PostHelper.MODE_NEW_THREAD) return FragmentUtils.showNewPostActivity(this, draft.fid, sessionId)
        val pid = draft.pid?.takeIf { draft.mode != PostHelper.MODE_REPLY_THREAD && draft.mode != PostHelper.MODE_QUICK_REPLY }
        startActivity(
            ThreadScreenActivity.intent(
                this,
                ThreadRequest(
                    tid = draft.tid.orEmpty(),
                    title = draft.threadTitle.orEmpty(),
                    fid = draft.fid,
                    page = draft.page.coerceAtLeast(1),
                    pid = pid,
                    draft = draft.key,
                ),
            ),
        )
    }

    /** How a new thread written from here went, as the main screen tells it: once taken, the thread opens. */
    private fun onPostEvent(event: PostEvent) {
        if (event.mSessionId != sessionId) return
        postSender.events.take(event)
        // The session had expired: the new thread goes on in the editor, with the login sheet over it.
        val draft = event.mDraft
        if (event.mStatus == Constants.STATUS_FAIL && event.mSessionExpired && draft != null) {
            FragmentUtils.showNewPostActivity(this, draft.fid, sessionId, sessionExpired = true)
            return viewModel.refresh()
        }
        val message = if (event.mStatus == Constants.STATUS_IN_PROGRESS) "正在发表..." else event.mMessage
        message?.takeIf { it.isNotEmpty() }?.let { lifecycleScope.launch { snackbar.showSnackbar(it) } }
        val post = event.mPostResult
        if (event.mStatus == Constants.STATUS_SUCCESS && post != null) {
            FragmentUtils.showThreadActivity(this, true, post.tid, post.subject, -1, -1, null)
        }
        viewModel.refresh()
    }

    private companion object {
        const val STATE_SESSION = "session"
    }
}
