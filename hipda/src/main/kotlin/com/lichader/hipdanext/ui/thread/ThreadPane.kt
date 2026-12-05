package com.lichader.hipdanext.ui.thread

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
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
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Which thread to show, and where in it: [page] (from 1; below 1 for the last), its last post, or post [pid]. */
data class ThreadRequest(
    val tid: String,
    val title: String,
    /** The forum, if the opener knows it; 0 if not. */
    val fid: Int = 0,
    /** The thread's starter, if the opener knows them. */
    val starterUid: String = "",
    val page: Int = 1,
    val atLastPost: Boolean = false,
    val pid: String? = null,
)

/** The app-wide services a thread uses, injected into each activity that shows one. */
class ThreadServices @Inject constructor(
    val settings: HiSettingsHelper,
    val endpoints: HiPdaEndpoints,
    val postSender: PostSender,
    val okHttpHelper: OkHttpHelper,
    val favorites: FavoriteHelper,
    val history: HistoryDao,
)

/**
 * A thread with all it does: replying and the other posts, sharing, pictures and downloads, 收藏 and 关注, 浏览记录
 * and the results of posts. Its activity owns the 外观与字号 settings, [appearance], which [onAppearance] changes.
 * [onClose] leaves the thread, as its back button does and as deleting the thread does; beside the thread list,
 * where Back closes it, it has no back button ([showBack]).
 */
@Composable
fun ThreadPane(
    request: ThreadRequest,
    services: ThreadServices,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onClose: () -> Unit,
    showBack: Boolean = true,
) {
    val activity = LocalContext.current.findActivity()
    val viewModel: ThreadScreenViewModel = viewModel()
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember(viewModel) { ThreadActions(activity, services, viewModel, sessionId, snackbar, scope) }
    val close by rememberUpdatedState(onClose)
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(request) {
        viewModel.open(request.tid, request.title, request.page, request.atLastPost, request.pid.takeIf { HiUtils.isValidId(it) })
    }
    LaunchedEffect(state.error, state.posts.isEmpty()) {
        // With posts on screen, a failed load is a message; without, the screen says so itself.
        if (state.error != null && state.posts.isNotEmpty()) snackbar.showSnackbar(state.error!!)
    }
    // 收藏 and 关注 can change on other screens.
    LifecycleResumeEffect(state.tid) {
        actions.updateSaved()
        onPauseOrDispose {}
    }
    // Pages load beside the loaded ones only while the thread is in front of the reader.
    LifecycleResumeEffect(viewModel) {
        viewModel.showing(true)
        onPauseOrDispose { viewModel.showing(false) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            services.postSender.events.events.collect { actions.onPostEvent(it, close) }
        }
    }
    LaunchedEffect(request.tid) { actions.saveHistory(request.tid) }
    // Where the reader is, kept when they leave the app or the thread.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.saveReadingPosition() }
    DisposableEffect(viewModel) { onDispose { viewModel.saveReadingPosition() } }

    val extras = remember(request, appearance, showBack) {
        ThreadScreenExtras(
            forumName = HiUtils.getForumByFid(request.fid)?.name.orEmpty(),
            starterUid = request.starterUid,
            ownUid = services.settings.uid.orEmpty(),
            ownName = services.settings.username.orEmpty(),
            blacklisted = services.settings::isInBlacklist,
            avatars = if (services.settings.isLoadAvatar) AvatarSource(services.endpoints::avatar) else null,
            postStyle = postStyle(services.settings),
            appearance = appearance,
            showBack = showBack,
        )
    }
    // Opened from a link, the thread's forum is known once its page is.
    val shown = if (extras.forumName.isEmpty() && state.fid > 0) {
        extras.copy(forumName = HiUtils.getForumByFid(state.fid)?.name.orEmpty())
    } else extras
    val tabletop = currentWindowLayout() == WindowLayout.Tabletop
    ThreadScreen(state, shown, snackbar, viewModel::scrolled, actions.saved, tabletop, viewModel::reading) { action ->
        when (action) {
            ThreadAction.Back, ThreadAction.Login -> close() // Logging in is on the main screen.
            is ThreadAction.ChangeAppearance -> onAppearance(action.appearance)
            else -> actions.handle(action)
        }
    }
}

/** The reader's post text size and line spacing settings, on the design's 17/26. */
private fun postStyle(settings: HiSettingsHelper): TextStyle {
    val size = settings.postTextSize.toFloat()
    return TextStyle(fontSize = size.sp, lineHeight = (size * (1.5f + 0.12f * settings.postLineSpacing)).sp)
}

private tailrec fun Context.findActivity(): FragmentActivity = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("A thread shows in an activity")
}

/** What a thread's actions do, as the current thread screen does them. */
private class ThreadActions(
    private val activity: FragmentActivity,
    private val services: ThreadServices,
    private val viewModel: ThreadScreenViewModel,
    private val sessionId: String,
    private val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    /** Whether the thread is in 收藏 and 关注. */
    var saved by mutableStateOf(SavedState())
        private set

    private val settings get() = services.settings
    private val endpoints get() = services.endpoints

    fun updateSaved() {
        val tid = viewModel.state.value.tid
        saved = SavedState(services.favorites.isInFavorite(tid), services.favorites.isInAttention(tid))
    }

    fun handle(action: ThreadAction) {
        val state = viewModel.state.value
        when (action) {
            ThreadAction.AuthorOnly -> viewModel.toggleAuthorOnly()
            ThreadAction.Share -> share(state)
            ThreadAction.Reply -> FragmentUtils.showPostActivity(
                activity, PostHelper.MODE_REPLY_THREAD, sessionId, state.fid, state.tid, state.page, null, -1, null, null, null,
            )
            is ThreadAction.GoTo -> viewModel.goTo(action.page)
            is ThreadAction.GoToFloor -> viewModel.goToFloor(action.floor)
            ThreadAction.Latest -> viewModel.goToLatest()
            ThreadAction.Retry, ThreadAction.Refresh -> viewModel.refresh()
            ThreadAction.LoadPrevious -> viewModel.loadPrevious()
            ThreadAction.RetryPrevious -> viewModel.retryPrevious()
            ThreadAction.RetryNext -> viewModel.retryNext()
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
                activity, PostHelper.MODE_EDIT_POST, sessionId, state.fid, state.tid, state.pageOf(action.post.pid) ?: state.page,
                action.post.pid, action.post.floor, null, null, null,
            )
            is ThreadAction.Delete -> delete(state, action.post)
            is ThreadAction.SharePost -> sharePost(state, action.post)
            is ThreadAction.Copy -> {
                activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("帖子", postText(action.post.parts)))
                UIUtils.toast("已复制")
            }
            is ThreadAction.UserInfo -> FragmentUtils.showUserInfoActivity(activity, false, action.uid, action.name)
            is ThreadAction.Warnings -> viewModel.showWarnings(action.uid)
            ThreadAction.CloseWarnings -> viewModel.closeWarnings()
            // As the current thread screen does: the helper sends it and says how it went.
            ThreadAction.ToggleFavorite -> {
                if (saved.favorite) services.favorites.removeFavorite(FavoriteHelper.TYPE_FAVORITE, state.tid)
                else services.favorites.addFavorite(FavoriteHelper.TYPE_FAVORITE, state.tid)
                saved = saved.copy(favorite = !saved.favorite)
            }
            ThreadAction.ToggleAttention -> {
                if (saved.attention) services.favorites.removeFavorite(FavoriteHelper.TYPE_ATTENTION, state.tid)
                else services.favorites.addFavorite(FavoriteHelper.TYPE_ATTENTION, state.tid)
                saved = saved.copy(attention = !saved.attention)
            }
            ThreadAction.OpenInBrowser -> UIUtils.openUrlInApp(
                activity, if (state.page > 1) endpoints.threadPage(state.tid, state.page, null) else endpoints.thread(state.tid),
            )
            ThreadAction.CopyAddress -> {
                activity.getSystemService(ClipboardManager::class.java)
                    ?.setPrimaryClip(ClipData.newPlainText("THREAD URL FROM HiPDA", endpoints.thread(state.tid)))
                UIUtils.toast("帖子地址已经复制到粘贴板")
            }
            // The pane handles these itself.
            ThreadAction.Back, ThreadAction.Login, is ThreadAction.ChangeAppearance -> Unit
        }
    }

    /**
     * Records thread [tid] in 浏览记录 once a page loads, as the current thread screen does; again whenever page 1
     * loads, which tells who started it and when, and whenever its last page loads, which tells how many replies
     * the user has now seen (not in 只看楼主, which leaves out the others' posts).
     */
    suspend fun saveHistory(tid: String) {
        var saved = false
        viewModel.state.filter { it.tid == tid && it.posts.isNotEmpty() }
            .map { state ->
                val starter = state.pages.firstOrNull { it.page == 1 }?.posts?.firstOrNull()
                val replies = (state.posts.last().floor - 1).takeIf { state.pages.last().page == state.lastPage && state.authorOnly == null }
                starter to replies
            }
            .distinctUntilChanged()
            .collect { (starter, replies) ->
                if (saved && starter == null && replies == null) return@collect
                saved = true
                val state = viewModel.state.value
                services.history.saveHistoryInBackground(
                    state.tid, state.fid.toString(), state.title, starter?.uid, starter?.author, starter?.time?.removePrefix("发表于")?.trim(),
                    replies,
                )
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
            link == null -> UIUtils.openUrlInApp(activity, url)
            link.type == FragmentArgs.TYPE_THREAD && link.tid == tid && !link.postId.isNullOrEmpty() -> viewModel.openPost(link.postId, tid)
            else -> FragmentUtils.show(activity, link)
        }
    }

    /** Replies to or quotes [post], as the current thread screen does: the editor gets its author and words. */
    private fun writeAbout(mode: Int, state: ThreadScreenViewModel.UiState, post: Post) {
        FragmentUtils.showPostActivity(
            activity, mode, sessionId, state.fid, state.tid, -1, post.pid, post.floor, post.author, null, postText(post.parts),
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
        services.postSender.send(sessionId, PostHelper.MODE_QUICK_DELETE, null, bean, false)
    }

    /** A post's words to share, headed as the current thread screen heads them. */
    private fun sharePost(state: ThreadScreenViewModel.UiState, post: Post) {
        val text = (if (post.floor == 1) "主题 ：" else "回帖 ：") + state.title + "\n" +
            post.floor + "#  作者 ：" + post.author + "\n" + postText(post.parts) + "\n\n" + endpoints.thread(state.tid)
        activity.startActivity(
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享文字内容"),
        )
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
        services.postSender.send(sessionId, PostHelper.MODE_VOTE_POLL, info, post, false)
    }

    /** The loaded posts' pictures in the viewer, at the one tapped, as the current thread screen shows a page's. */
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
        activity.startActivity(
            Intent(activity, ImageViewerActivity::class.java)
                .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, index)
                .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, pictures),
        )
    }

    /** As the current thread screen downloads an attachment: with the forum's login, which only the forum gets. */
    private fun download(url: String, title: String) {
        try {
            UIUtils.toast("开始下载 $title ...")
            Utils.download(activity, services.okHttpHelper, url, title)
        } catch (e: Exception) {
            UIUtils.toast("下载出现错误，请使用浏览器下载\n" + e.message)
        }
    }

    /** As the current thread screen shares a thread: its title, starter and address. */
    private fun share(state: ThreadScreenViewModel.UiState) {
        val starter = state.pages.firstOrNull { it.page == 1 }?.posts?.firstOrNull { it.floor == 1 }?.author
        val text = buildString {
            append("主题：").append(state.title).append('\n')
            if (starter != null) append("作者：").append(starter).append('\n')
            append(endpoints.thread(state.tid))
        }
        activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享"))
    }

    /** A post sent from this thread: when it is posted, the page that shows it opens; deleting the thread leaves it. */
    fun onPostEvent(event: PostEvent, onClose: () -> Unit) {
        if (event.mSessionId != sessionId) return
        services.postSender.events.take(event)
        when (event.mStatus) {
            Constants.STATUS_IN_PROGRESS -> showMessage("正在发表...")
            Constants.STATUS_SUCCESS -> {
                showMessage(event.mMessage)
                // A vote shows its result on the first page, an edit or deletion on its page; a reply is on the last.
                val post = event.mPostResult
                when (event.mMode) {
                    PostHelper.MODE_VOTE_POLL -> viewModel.reload(1)
                    PostHelper.MODE_EDIT_POST, PostHelper.MODE_QUICK_DELETE ->
                        if (post?.isDelete == true && post.floor == 1) onClose()
                        else post?.pid?.let { viewModel.state.value.pageOf(it) }?.let(viewModel::reload) ?: viewModel.refresh()
                    else -> viewModel.openLatest()
                }
            }
            else -> showMessage(event.mMessage)
        }
    }

    private fun showMessage(message: String?) {
        if (message.isNullOrEmpty()) return
        scope.launch { snackbar.showSnackbar(message) }
    }
}
