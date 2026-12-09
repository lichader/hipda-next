package com.lichader.hipdanext.ui

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.post.EditorScreen
import com.lichader.hipdanext.ui.smiley.SmileySpans
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The post editor, for a new thread, a reply, a reply to or a quote of a post, and an edit, drawn in Compose. The
 * post is in [PostViewModel]; `PostSender` sends it and tells the screen that opened the editor ([ARG_PARENT_ID]).
 */
@AndroidEntryPoint
class PostActivity : AppCompatActivity() {

    // 字体大小 takes the place of the system's text size.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    @Inject lateinit var settings: HiSettingsHelper

    private val viewModel: PostViewModel by viewModels()

    private val pickImages = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        viewModel.uploadImages(uris)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appearance = readAppearance(settings)
        setContent {
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                EditorScreen(
                    viewModel,
                    settings,
                    onPickImages = { pickImages.launch("image/*") },
                    onUploadFailed = { message, detail -> UIUtils.errorSnack(findViewById<View>(android.R.id.content), message, detail) },
                    onClose = ::finish,
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.saveDraft()
    }

    override fun onDestroy() {
        // A configuration change recreates the screen, whose text still draws the uploaded images' thumbnails: they
        // are freed when the editor goes.
        if (!isChangingConfigurations) SmileySpans.recycleThumbnails()
        super.onDestroy()
    }

    companion object {
        const val ARG_FID_KEY = "fid"
        const val ARG_TID_KEY = "tid"
        const val ARG_PAGE_KEY = "page"
        const val ARG_PID_KEY = "pid"
        const val ARG_FLOOR_KEY = "floor"
        const val ARG_FLOOR_AUTHOR_KEY = "floor_author"
        const val ARG_TEXT_KEY = "text"
        const val ARG_QUOTE_TEXT_KEY = "quote_text"
        const val ARG_MODE_KEY = "mode"

        /** The title of the thread the post replies to or edits in, which its draft keeps. */
        const val ARG_THREAD_TITLE_KEY = "thread_title"

        /** The session of the screen that opened the editor, which hears how the post went. */
        const val ARG_PARENT_ID = "parent_id"

        /**
         * The thread's quick-reply bar: the forum's editor loads only when the post needs it, to upload images or to
         * send, and not as it opens.
         */
        const val ARG_QUICK_KEY = "quick"

        /** The quick-reply bar handed its post over: the editor goes on from the bar's draft without saying so. */
        const val ARG_CONTINUED_KEY = "continued"

        /** The forum didn't take the post because the session had expired: the editor asks the user to log in again. */
        const val ARG_SESSION_EXPIRED = "session_expired"

        /**
         * [args] that go on with a post the forum didn't take because the session had expired: the login sheet opens
         * over the editor, which restores the post's draft without saying so.
         */
        fun afterSessionExpired(args: Bundle): Bundle = args.apply {
            putBoolean(ARG_SESSION_EXPIRED, true)
            putBoolean(ARG_CONTINUED_KEY, true)
        }

        /**
         * The editor's arguments: a post in [mode] (`PostHelper.MODE_*`) for the screen of [parentSessionId], about
         * thread [tid] of forum [fid] on [page], post [pid] on [floor] by [author], starting from [text]; [quoteText]
         * is the replied or quoted post's words; [threadTitle] is the thread's title.
         */
        @JvmStatic
        fun args(
            mode: Int, parentSessionId: String?, fid: Int, tid: String?, page: Int, pid: String?, floor: Int,
            author: String?, text: String?, quoteText: String?, threadTitle: String? = null,
        ): Bundle = Bundle().apply {
            putInt(ARG_MODE_KEY, mode)
            putInt(ARG_FID_KEY, fid)
            putString(ARG_PARENT_ID, parentSessionId)
            putString(ARG_TID_KEY, tid)
            putInt(ARG_PAGE_KEY, page)
            putString(ARG_PID_KEY, pid)
            putInt(ARG_FLOOR_KEY, floor)
            if (text != null) putString(ARG_TEXT_KEY, text)
            if (author != null) putString(ARG_FLOOR_AUTHOR_KEY, author)
            if (quoteText != null) putString(ARG_QUOTE_TEXT_KEY, quoteText)
            if (!threadTitle.isNullOrEmpty()) putString(ARG_THREAD_TITLE_KEY, threadTitle)
        }
    }
}
