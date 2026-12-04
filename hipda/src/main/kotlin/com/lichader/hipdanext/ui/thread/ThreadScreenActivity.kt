package com.lichader.hipdanext.ui.thread

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.async.FavoriteHelper
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.db.HistoryDao
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.ui.FragmentArgs
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.ImageViewerActivity
import com.lichader.hipdanext.ui.ThreadDetailFragment
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.main.saveAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The redesigned thread screen, previewed from the redesigned main screen while it is built (设置 → 预览新帖子页).
 * The current thread screen still opens from everywhere else.
 */
@AndroidEntryPoint
class ThreadScreenActivity : AppCompatActivity() {

    @Inject lateinit var settings: HiSettingsHelper
    @Inject lateinit var endpoints: HiPdaEndpoints
    @Inject lateinit var postSender: PostSender
    @Inject lateinit var okHttpHelper: OkHttpHelper
    @Inject lateinit var favorites: FavoriteHelper
    @Inject lateinit var history: HistoryDao

    private val viewModel: ThreadScreenViewModel by viewModels()
    private val snackbar = SnackbarHostState()
    private lateinit var sessionId: String
    private var saved by mutableStateOf(SavedState())
    private var appearance by mutableStateOf(Appearance())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        sessionId = savedInstanceState?.getString(STATE_SESSION) ?: UUID.randomUUID().toString()
        val tid = intent.getStringExtra(EXTRA_TID).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val pid = intent.getStringExtra(EXTRA_PID)
        viewModel.open(
            tid, title,
            page = intent.getIntExtra(EXTRA_PAGE, 1),
            atLastPost = intent.getBooleanExtra(EXTRA_LAST_POST, false),
            pid = pid.takeIf { HiUtils.isValidId(it) },
        )
        val intentForum = intent.getIntExtra(EXTRA_FID, 0)
        val extras = ThreadScreenExtras(
            forumName = HiUtils.getForumByFid(intentForum)?.name.orEmpty(),
            starterUid = intent.getStringExtra(EXTRA_STARTER).orEmpty(),
            ownUid = settings.uid.orEmpty(),
            ownName = settings.username.orEmpty(),
            blacklisted = settings::isInBlacklist,
            avatars = if (settings.isLoadAvatar) AvatarSource(endpoints::avatar) else null,
        )
        appearance = readAppearance(settings)

        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            LaunchedEffect(state.error, state.posts.isEmpty()) {
                // With posts on screen, a failed load is a message; without, the screen says so itself.
                if (state.error != null && state.posts.isNotEmpty()) snackbar.showSnackbar(state.error!!)
            }
            // Opened from a link, the thread's forum is known once its page is.
            val forumName = extras.forumName.ifEmpty { HiUtils.getForumByFid(state.fid)?.name.orEmpty() }
            // The text settings can change while the thread shows.
            val postStyle = remember(appearance) { postStyle() }
            val shown = extras.copy(forumName = forumName, postStyle = postStyle, appearance = appearance)
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                ThreadScreen(state, shown, snackbar, viewModel::scrolled, saved, ::onAction)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                postSender.events.events.collect(::onPostEvent)
            }
        }
        lifecycleScope.launch {
            viewModel.state.map { it.page to it.posts.firstOrNull() }.distinctUntilChanged().collect { (page, first) ->
                if (first != null) saveHistory(page, first)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateSaved()
        appearance = readAppearance(settings)
    }

    /** Whether the thread is in 收藏 and 关注, which the lists' screens change too. */
    private fun updateSaved() {
        val tid = viewModel.state.value.tid
        saved = SavedState(favorites.isInFavorite(tid), favorites.isInAttention(tid))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SESSION, sessionId)
    }

    /** The reader's post text size and line spacing settings, on the design's 17/26. */
    private fun postStyle(): TextStyle {
        val size = settings.postTextSize.toFloat()
        return TextStyle(fontSize = size.sp, lineHeight = (size * (1.5f + 0.12f * settings.postLineSpacing)).sp)
    }

    private fun onAction(action: ThreadAction) {
        val state = viewModel.state.value
        when (action) {
            ThreadAction.Back -> finish()
            ThreadAction.AuthorOnly -> viewModel.toggleAuthorOnly()
            ThreadAction.Share -> share(state)
            ThreadAction.Reply -> FragmentUtils.showPostActivity(
                this, PostHelper.MODE_REPLY_THREAD, sessionId, state.fid, state.tid, state.page, null, -1, null, null, null,
            )
            is ThreadAction.GoTo -> viewModel.goTo(action.page)
            ThreadAction.Retry -> viewModel.refresh()
            // Logging in is on the main screen.
            ThreadAction.Login -> finish()
            is ThreadAction.Tap -> when (val tap = action.tap) {
                is PostTap.Post -> viewModel.openPost(tap.pid, tap.tid.ifEmpty { state.tid })
                is PostTap.Link -> openLink(tap.url, state.tid)
                is PostTap.Image -> openPictures(state, tap.url)
                is PostTap.Attachment -> download(tap.url, tap.title)
            }
            is ThreadAction.Vote -> vote(state, action.answers)
            is ThreadAction.ReplyTo -> writeAbout(PostHelper.MODE_REPLY_POST, state, action.post)
            is ThreadAction.Quote -> writeAbout(PostHelper.MODE_QUOTE_POST, state, action.post)
            is ThreadAction.Edit -> FragmentUtils.showPostActivity(
                this, PostHelper.MODE_EDIT_POST, sessionId, state.fid, state.tid, state.page, action.post.pid, action.post.floor, null, null, null,
            )
            is ThreadAction.Delete -> delete(state, action.post)
            is ThreadAction.SharePost -> sharePost(state, action.post)
            is ThreadAction.Copy -> {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("帖子", postText(action.post.parts)))
                UIUtils.toast("已复制")
            }
            is ThreadAction.UserInfo -> FragmentUtils.showUserInfoActivity(this, false, action.uid, action.name)
            is ThreadAction.Warnings -> viewModel.showWarnings(action.uid)
            ThreadAction.CloseWarnings -> viewModel.closeWarnings()
            ThreadAction.Refresh -> viewModel.refresh()
            is ThreadAction.ChangeAppearance -> {
                saveAppearance(settings, appearance, action.appearance)
                appearance = action.appearance
            }
            // As the current thread screen does: the helper sends it and says how it went.
            ThreadAction.ToggleFavorite -> {
                if (saved.favorite) favorites.removeFavorite(FavoriteHelper.TYPE_FAVORITE, state.tid)
                else favorites.addFavorite(FavoriteHelper.TYPE_FAVORITE, state.tid)
                saved = saved.copy(favorite = !saved.favorite)
            }
            ThreadAction.ToggleAttention -> {
                if (saved.attention) favorites.removeFavorite(FavoriteHelper.TYPE_ATTENTION, state.tid)
                else favorites.addFavorite(FavoriteHelper.TYPE_ATTENTION, state.tid)
                saved = saved.copy(attention = !saved.attention)
            }
            ThreadAction.OpenInBrowser -> UIUtils.openUrlInApp(
                this, if (state.page > 1) endpoints.threadPage(state.tid, state.page, null) else endpoints.thread(state.tid),
            )
            ThreadAction.CopyAddress -> {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("THREAD URL FROM HiPDA", endpoints.thread(state.tid)))
                UIUtils.toast("帖子地址已经复制到粘贴板")
            }
        }
    }

    /**
     * A forum address opens in the app, a post of this thread in place, an attachment downloads; anything else opens
     * in the in-app browser.
     */
    private fun openLink(url: String, tid: String) {
        val link = FragmentUtils.parseUrl(url)
        when {
            HiUtils.isForumAttachmentUrl(url) -> download(url, "")
            link == null -> UIUtils.openUrlInApp(this, url)
            link.type == FragmentArgs.TYPE_THREAD && link.tid == tid && !link.postId.isNullOrEmpty() -> viewModel.openPost(link.postId, tid)
            else -> FragmentUtils.show(this, link)
        }
    }

    private var historySaved = false

    /**
     * Records the thread in 浏览记录 once a page shows, as the current thread screen does; again whenever page 1
     * shows, which tells who started it and when.
     */
    private fun saveHistory(page: Int, first: Post) {
        if (historySaved && page != 1) return
        historySaved = true
        val state = viewModel.state.value
        val starter = first.takeIf { page == 1 }
        history.saveHistoryInBackground(state.tid, state.fid.toString(), state.title, starter?.uid, starter?.author, starter?.time?.removePrefix("发表于")?.trim())
    }

    /** Replies to or quotes [post], as the current thread screen does: the editor gets its author and words. */
    private fun writeAbout(mode: Int, state: ThreadScreenViewModel.UiState, post: Post) {
        FragmentUtils.showPostActivity(
            this, mode, sessionId, state.fid, state.tid, -1, post.pid, post.floor, post.author, null, postText(post.parts),
        )
    }

    /** As the current thread screen deletes a post: the forum deletes it if it can, or else the post is emptied. */
    private fun delete(state: ThreadScreenViewModel.UiState, post: Post) {
        val bean = PostBean().apply {
            fid = state.fid
            tid = state.tid
            pid = post.pid
            floor = post.floor
            content = postText(post.parts)
            if (post.floor == 1) subject = state.title
        }
        postSender.send(sessionId, PostHelper.MODE_QUICK_DELETE, null, bean, false)
    }

    /** A post's words to share, headed as the current thread screen heads them. */
    private fun sharePost(state: ThreadScreenViewModel.UiState, post: Post) {
        val text = (if (post.floor == 1) "主题 ：" else "回帖 ：") + state.title + "\n" +
            post.floor + "#  作者 ：" + post.author + "\n" + postText(post.parts) + "\n\n" + endpoints.thread(state.tid)
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享文字内容"))
    }

    /** As the current thread screen votes: the chosen options with the poll's form hash, sent as a post. */
    private fun vote(state: ThreadScreenViewModel.UiState, answers: List<String>) {
        val poll = state.posts.firstNotNullOfOrNull { it.poll } ?: return
        val post = PostBean().apply {
            fid = state.fid
            tid = state.tid
            pollAnswers = answers
        }
        val info = PrePostInfoBean().apply { formhash = poll.formhash }
        postSender.send(sessionId, PostHelper.MODE_VOTE_POLL, info, post, false)
    }

    /** The page's pictures in the viewer, at the one tapped, as the current thread screen shows them. */
    private fun openPictures(state: ThreadScreenViewModel.UiState, url: String) {
        val pictures = ArrayList<ContentImg>()
        for (post in state.posts) {
            for (part in post.parts) {
                val picture = when (part) {
                    is Part.AttachedImage -> ContentImg(part.url, part.size, part.thumbUrl)
                    is Part.ExternalImage -> ContentImg(part.src, 0, "")
                    is Part.UnknownImage -> ContentImg(part.src, 0, "")
                    else -> continue
                }
                // The viewer labels each picture with its post.
                picture.floor = post.floor
                picture.author = post.author
                picture.indexInPage = pictures.size
                pictures += picture
            }
        }
        val index = pictures.indexOfFirst { it.content == url }.coerceAtLeast(0)
        startActivity(
            Intent(this, ImageViewerActivity::class.java)
                .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, index)
                .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, pictures),
        )
    }

    /** As the current thread screen downloads an attachment: with the forum's login, which only the forum gets. */
    private fun download(url: String, title: String) {
        try {
            UIUtils.toast("开始下载 $title ...")
            Utils.download(this, okHttpHelper, url, title)
        } catch (e: Exception) {
            UIUtils.toast("下载出现错误，请使用浏览器下载\n" + e.message)
        }
    }

    /** As the current thread screen shares a thread: its title, starter and address. */
    private fun share(state: ThreadScreenViewModel.UiState) {
        val starter = state.posts.firstOrNull { state.page == 1 && it.floor == 1 }?.author
        val text = buildString {
            append("主题：").append(state.title).append('\n')
            if (starter != null) append("作者：").append(starter).append('\n')
            append(endpoints.thread(state.tid))
        }
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享"))
    }

    /** A reply sent from here: when it is posted, the last page shows it. */
    private fun onPostEvent(event: PostEvent) {
        if (event.mSessionId != sessionId) return
        postSender.events.take(event)
        when (event.mStatus) {
            Constants.STATUS_IN_PROGRESS -> showMessage("正在发表...")
            Constants.STATUS_SUCCESS -> {
                showMessage(event.mMessage)
                // A vote shows its result on the first page, an edit or deletion on its page; a reply is on the last.
                when (event.mMode) {
                    PostHelper.MODE_VOTE_POLL -> viewModel.goTo(1)
                    PostHelper.MODE_EDIT_POST, PostHelper.MODE_QUICK_DELETE ->
                        if (event.mPostResult?.isDelete == true && event.mPostResult?.floor == 1) finish() else viewModel.refresh()
                    else -> viewModel.openLatest()
                }
            }
            else -> showMessage(event.mMessage)
        }
    }

    private fun showMessage(message: String?) {
        if (message.isNullOrEmpty()) return
        lifecycleScope.launch { snackbar.showSnackbar(message) }
    }

    companion object {
        private const val EXTRA_TID = "tid"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_LAST_POST = "last_post"
        private const val EXTRA_FID = "fid"
        private const val EXTRA_STARTER = "starter"
        private const val EXTRA_PID = "pid"
        private const val STATE_SESSION = "session"

        /** Opens thread [tid] of forum [fid], started by [starterUid], at its first page or at its last post. */
        fun intent(context: Context, tid: String, title: String, fid: Int, starterUid: String, atLastPost: Boolean): Intent =
            Intent(context, ThreadScreenActivity::class.java)
                .putExtra(EXTRA_TID, tid)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_FID, fid)
                .putExtra(EXTRA_STARTER, starterUid)
                .putExtra(EXTRA_PAGE, if (atLastPost) -1 else 1)
                .putExtra(EXTRA_LAST_POST, atLastPost)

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
