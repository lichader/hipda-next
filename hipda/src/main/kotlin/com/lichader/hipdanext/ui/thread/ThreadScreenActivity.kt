package com.lichader.hipdanext.ui.thread

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.ThreadDetailFragment
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.main.saveAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The redesigned thread screen. With the redesigned main screen, threads open here from everywhere; the user can go
 * back to the current thread screen (设置 → 使用新帖子页).
 */
@AndroidEntryPoint
class ThreadScreenActivity : AppCompatActivity() {

    // 字体大小 takes the place of the system's text size.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    @Inject lateinit var services: ThreadServices

    private var appearance by mutableStateOf(Appearance())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val request = ThreadRequest(
            tid = intent.getStringExtra(EXTRA_TID).orEmpty(),
            title = intent.getStringExtra(EXTRA_TITLE).orEmpty(),
            fid = intent.getIntExtra(EXTRA_FID, 0),
            starterUid = intent.getStringExtra(EXTRA_STARTER).orEmpty(),
            page = intent.getIntExtra(EXTRA_PAGE, 1),
            atLastPost = intent.getBooleanExtra(EXTRA_LAST_POST, false),
            pid = intent.getStringExtra(EXTRA_PID),
        )
        appearance = readAppearance(services.settings)
        setContent {
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                ThreadPane(request, services, appearance, onAppearance = ::changeAppearance, onClose = ::finish)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appearance = readAppearance(services.settings)
    }

    private fun changeAppearance(new: Appearance) {
        saveAppearance(services.settings, appearance, new)
        appearance = new
    }

    companion object {
        private const val EXTRA_TID = "tid"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_LAST_POST = "last_post"
        private const val EXTRA_FID = "fid"
        private const val EXTRA_STARTER = "starter"
        private const val EXTRA_PID = "pid"

        /** Opens thread [tid] of forum [fid], started by [starterUid], at its first page or at its last post. */
        fun intent(context: Context, tid: String, title: String, fid: Int, starterUid: String, atLastPost: Boolean): Intent =
            intent(context, ThreadRequest(tid, title, fid, starterUid, if (atLastPost) -1 else 1, atLastPost))

        /** Opens the thread [request] asks for. */
        fun intent(context: Context, request: ThreadRequest): Intent =
            Intent(context, ThreadScreenActivity::class.java)
                .putExtra(EXTRA_TID, request.tid)
                .putExtra(EXTRA_TITLE, request.title)
                .putExtra(EXTRA_FID, request.fid)
                .putExtra(EXTRA_STARTER, request.starterUid)
                .putExtra(EXTRA_PAGE, request.page)
                .putExtra(EXTRA_LAST_POST, request.atLastPost)
                .putExtra(EXTRA_PID, request.pid)

        /**
         * Opens thread [tid] as `FragmentUtils.showThreadActivity` asks: at [page] (from 1; -1 for the first,
         * [ThreadDetailFragment.LAST_PAGE] for the last), at the page's last post if [floor] says so, or at post [pid].
         */
        @JvmStatic
        fun intent(context: Context, tid: String, title: String?, page: Int, floor: Int, pid: String?): Intent {
            val lastPage = page == ThreadDetailFragment.LAST_PAGE
            val lastPost = floor == ThreadDetailFragment.LAST_FLOOR_OF_PAGE || lastPage
            return Intent(context, ThreadScreenActivity::class.java)
                .putExtra(EXTRA_TID, tid)
                .putExtra(EXTRA_TITLE, title.orEmpty())
                .putExtra(EXTRA_PAGE, if (lastPage) -1 else page.coerceAtLeast(1))
                .putExtra(EXTRA_LAST_POST, lastPost)
                .putExtra(EXTRA_PID, pid)
        }
    }
}
