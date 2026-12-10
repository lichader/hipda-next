package com.lichader.hipdanext.ui.thread

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.VerticalDivider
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.HistoryDao
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.ui.FavoritesViewModel
import com.lichader.hipdanext.ui.FragmentArgs
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.ImageViewerActivity
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.main.Appearance
import com.lichader.hipdanext.ui.main.AvatarSource
import com.lichader.hipdanext.ui.post.EditorPane
import com.lichader.hipdanext.ui.post.EditorPlacement
import com.lichader.hipdanext.ui.post.QuickReplyBar
import com.lichader.hipdanext.ui.post.UnsentPostCard
import com.lichader.hipdanext.ui.post.UnsentPostViewModel
import com.lichader.hipdanext.ui.post.alreadyPostedMessage
import com.lichader.hipdanext.ui.post.editorPlacement
import com.lichader.hipdanext.ui.post.editorWidth
import com.lichader.hipdanext.ui.post.paneEditorArgs
import com.lichader.hipdanext.ui.post.quickReplyArgs
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.ui.theme.font
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Which thread to show, and where in it: [page] (from 1; below 1 for the last), its last post, or post [pid]; and
 * [draft], the key of a draft to go on with once the page is in, as the drafts' page asks.
 */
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
    val draft: String? = null,
)

/** The app-wide services a thread uses, injected into each activity that shows one. */
class ThreadServices @Inject constructor(
    val settings: HiSettingsHelper,
    val endpoints: HiPdaEndpoints,
    val postSender: PostSender,
    val okHttpHelper: OkHttpHelper,
    val history: HistoryDao,
)

/**
 * A thread with all it does: replying and the other posts, sharing, pictures and downloads, 收藏 and 关注, 浏览记录
 * and the results of posts. Its activity owns the 外观与字号 settings, [appearance], which [onAppearance] changes.
 * [onClose] leaves the thread, as its back button does and as deleting the thread does; beside the thread list,
 * where Back closes it, it has no back button ([showBack]). [onEditorShown] hears when the editor opens in the pane
 * and when it goes.
 */
@Composable
fun ThreadPane(
    request: ThreadRequest,
    services: ThreadServices,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    onClose: () -> Unit,
    showBack: Boolean = true,
    onEditorShown: (Boolean) -> Unit = {},
) {
    val activity = LocalContext.current.findActivity()
    val viewModel: ThreadScreenViewModel = viewModel()
    val favorites: FavoritesViewModel = viewModel()
    val report: ReportViewModel = viewModel()
    val sessionId = rememberSaveable { UUID.randomUUID().toString() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // On a wide or half-folded window the editor opens in the pane, beside or below the thread; else on its own screen.
    var editor by rememberSaveable { mutableStateOf<Bundle?>(null) }
    val layout = currentWindowLayout()
    val write by rememberUpdatedState { args: Bundle ->
        if (layout == WindowLayout.Compact) FragmentUtils.showPostActivity(activity, args) else editor = paneEditorArgs(args)
    }
    // On a phone, a reply starts in the quick-reply bar above the keyboard; elsewhere in the editor, as before.
    var quickReply by rememberSaveable { mutableStateOf<Bundle?>(null) }
    val reply by rememberUpdatedState { args: Bundle ->
        if (layout == WindowLayout.Compact) quickReply = quickReplyArgs(args) else write(args)
    }
    // A post sent from this thread that may not have gone out: its card, this thread's own.
    val unsent: UnsentPostViewModel = viewModel(key = "unsent:$sessionId")
    val actions = remember(viewModel) {
        ThreadActions(activity, services, viewModel, favorites, unsent, sessionId, snackbar, scope, write = { write(it) }, reply = { reply(it) })
    }
    val editorShown = editor != null
    val shownChanged by rememberUpdatedState(onEditorShown)
    DisposableEffect(editorShown) {
        shownChanged(editorShown)
        // The thread closing takes its editor with it; a configuration change keeps both.
        onDispose { if (editorShown && !activity.isChangingConfigurations) shownChanged(false) }
    }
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
        // A reply may have been written, or sent, in the editor's own screen.
        viewModel.loadDraft()
        onPauseOrDispose { viewModel.showing(false) }
    }
    // The reply button goes on with the reply the user left unsent: read again once the thread is known, and each time
    // the quick-reply bar or the editor beside the thread closes, which saved it.
    val writing = quickReply != null || editor != null
    LaunchedEffect(state.tid, writing) { if (!writing) viewModel.loadDraft() }
    // Opened from the drafts' page: once the page is in, the draft goes on as 继续写草稿 goes on with one, only once.
    var draftOpened by rememberSaveable { mutableStateOf(request.draft == null) }
    LaunchedEffect(draftOpened) {
        val key = request.draft
        if (draftOpened || key == null) return@LaunchedEffect
        viewModel.state.first { it.posts.isNotEmpty() }
        viewModel.draft(key)?.let(actions::continueDraft)
        draftOpened = true
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch { services.postSender.events.events.collect { actions.onPostEvent(it, close) } }
            unsent.events.collect(actions::onUnsentEvent)
        }
    }
    val unsentCard by unsent.card.collectAsStateWithLifecycle()
    // 屏蔽 says it is done, with 撤销; a failure is a message.
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.notices.collect { notice ->
                when (notice) {
                    is ThreadScreenViewModel.Notice.Blocked -> {
                        val result = snackbar.showSnackbar("已屏蔽 ${notice.username}", actionLabel = "撤销", duration = SnackbarDuration.Long)
                        if (result == SnackbarResult.ActionPerformed) viewModel.unblock(notice.username)
                    }
                    is ThreadScreenViewModel.Notice.Message -> snackbar.showSnackbar(notice.text)
                }
            }
        }
    }
    // A link to a post may come without its thread, which its page tells.
    LaunchedEffect(state.tid) { if (state.tid.isNotEmpty()) actions.saveHistory(state.tid) }
    // Where the reader is, kept when they leave the app or the thread.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.saveReadingPosition() }
    DisposableEffect(viewModel) { onDispose { viewModel.saveReadingPosition() } }

    val font = MaterialTheme.typography.font
    val extras = remember(request, appearance, showBack) {
        ThreadScreenExtras(
            forumName = HiUtils.getForumByFid(request.fid)?.name.orEmpty(),
            starterUid = request.starterUid,
            ownUid = services.settings.uid.orEmpty(),
            ownName = services.settings.username.orEmpty(),
            avatars = AvatarSource(services.endpoints::avatar),
            postStyle = postStyle(services.settings, font),
            appearance = appearance,
            showBack = showBack,
        )
    }
    // Opened from a link, the thread's forum is known once its page is.
    val shown = if (extras.forumName.isEmpty() && state.fid > 0) {
        extras.copy(forumName = HiUtils.getForumByFid(state.fid)?.name.orEmpty())
    } else extras
    val tabletop = layout == WindowLayout.Tabletop
    val reporting by report.state.collectAsStateWithLifecycle()
    if (reporting.shown) ReportSheet(reporting, report::setReason, report::send, report::dismiss)
    // The thread stays in the same place in the tree whether or not the editor shows, so it keeps where the reader is.
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val args = editor
        val placement = args?.let { editorPlacement(layout, maxWidth) }
        val threadModifier = when (placement) {
            EditorPlacement.Beside -> Modifier
                .fillMaxHeight()
                .width(maxWidth - editorWidth(maxWidth))
            EditorPlacement.Below -> Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.5f)
                .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            else -> Modifier.fillMaxSize()
        }
        Box(threadModifier) {
            // Below the hinge is the editor, not the reading controls.
            val replyBar: (@Composable () -> Unit)? = quickReply?.let { quick ->
                {
                    QuickReplyBar(
                        quick, services.settings,
                        threadReply = actions::threadReplyArgs,
                        onRetarget = { quickReply = it },
                        onExpand = {
                            quickReply = null
                            write(it)
                        },
                        onClose = { quickReply = null },
                    )
                }
            }
            val card: (@Composable BoxScope.() -> Unit)? = unsentCard?.let { unsentPost ->
                {
                    UnsentPostCard(
                        unsentPost, unsent::retry,
                        Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
                    )
                }
            }
            ThreadScreen(
                state, shown, snackbar, viewModel::scrolled, actions.saved, tabletop && args == null, viewModel::reading, replyBar, card,
            ) { action ->
                when (action) {
                    ThreadAction.Back, ThreadAction.Login -> close() // Logging in is on the main screen.
                    ThreadAction.CloseReply -> quickReply = null
                    is ThreadAction.ChangeAppearance -> onAppearance(action.appearance)
                    is ThreadAction.Report -> report.open(
                        state.fid.takeIf { it > 0 } ?: request.fid, state.tid, action.post.pid, "#${action.post.floor} · ${action.post.author}",
                    )
                    else -> actions.handle(action)
                }
            }
        }
        if (args != null && placement != null) {
            val editorModifier = when (placement) {
                EditorPlacement.Beside -> Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .width(editorWidth(maxWidth))
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                EditorPlacement.Below -> Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.5f)
                    .consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
                EditorPlacement.Over -> Modifier.fillMaxSize()
            }
            Box(editorModifier) {
                EditorPane(args, services.settings, onClose = { editor = null }, modifier = Modifier.fillMaxSize())
                // The line between the thread and the editor.
                when (placement) {
                    EditorPlacement.Beside -> VerticalDivider(Modifier.align(Alignment.CenterStart))
                    EditorPlacement.Below -> HorizontalDivider(Modifier.align(Alignment.TopCenter))
                    EditorPlacement.Over -> Unit
                }
            }
        }
    }
}

/** Post text in [font], with lines one and a half times its size apart, on the design's 17/26; 字体大小 scales it. */
private fun postStyle(settings: HiSettingsHelper, font: FontFamily?) =
    TextStyle(fontFamily = font, fontSize = settings.postTextSize.sp, lineHeight = 1.5.em)

private tailrec fun Context.findActivity(): FragmentActivity = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> error("A thread shows in an activity")
}

/** What a thread's actions do. */
private class ThreadActions(
    private val activity: FragmentActivity,
    private val services: ThreadServices,
    private val viewModel: ThreadScreenViewModel,
    private val favorites: FavoritesViewModel,
    private val unsent: UnsentPostViewModel,
    private val sessionId: String,
    private val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
    /** Opens the editor with `PostActivity.args`. */
    private val write: (Bundle) -> Unit,
    /** Starts a reply, to the thread or to a post, with `PostActivity.args`. */
    private val reply: (Bundle) -> Unit,
) {
    /** Whether the thread is in 收藏 and 关注. */
    var saved by mutableStateOf(SavedState())
        private set

    private val settings get() = services.settings
    private val endpoints get() = services.endpoints

    fun updateSaved() {
        val tid = viewModel.state.value.tid
        saved = SavedState(favorites.isSaved(SavedThreads.FAVORITES, tid), favorites.isSaved(SavedThreads.ATTENTION, tid))
    }

    fun handle(action: ThreadAction) {
        val state = viewModel.state.value
        when (action) {
            ThreadAction.AuthorOnly -> viewModel.toggleAuthorOnly()
            ThreadAction.Share -> share(state)
            ThreadAction.Reply -> reply(threadReplyArgs())
            ThreadAction.ContinueDraft -> state.draft?.let(::continueDraft) ?: reply(threadReplyArgs())
            is ThreadAction.GoTo -> viewModel.goTo(action.page)
            is ThreadAction.GoToFloor -> viewModel.goToFloor(action.floor)
            ThreadAction.Latest -> viewModel.goToLatest()
            ThreadAction.Retry, ThreadAction.Refresh -> viewModel.refresh()
            ThreadAction.CheckNew -> viewModel.checkNew()
            ThreadAction.ClearCacheAndRetry -> viewModel.clearCacheAndRetry()
            ThreadAction.LoadPrevious -> viewModel.loadPrevious()
            ThreadAction.RetryPrevious -> viewModel.retryPrevious()
            ThreadAction.RetryNext -> viewModel.retryNext()
            is ThreadAction.Tap -> when (val tap = action.tap) {
                is PostTap.Post -> viewModel.openPost(tap.pid, tap.tid.ifEmpty { state.tid })
                is PostTap.Quote -> viewModel.peek(tap.pid, tap.tid.ifEmpty { state.tid })
                is PostTap.Link -> openLink(tap.url, state.tid)
                is PostTap.Image -> openPictures(state, tap.url)
                is PostTap.Attachment -> download(tap.url, tap.title)
            }
            is ThreadAction.PeekQuote -> viewModel.peek(action.pid, action.tid.ifEmpty { state.tid }, action.from)
            ThreadAction.ClosePeek -> viewModel.closePeek()
            ThreadAction.RetryPeek -> viewModel.retryPeek()
            ThreadAction.JumpToPeek -> viewModel.jumpToPeek()
            is ThreadAction.Vote -> vote(state, action.answers)
            is ThreadAction.ReplyTo -> writeAbout(PostHelper.MODE_REPLY_POST, state, action.post)
            is ThreadAction.Quote -> writeAbout(PostHelper.MODE_QUOTE_POST, state, action.post)
            is ThreadAction.Edit -> write(
                PostActivity.args(
                    PostHelper.MODE_EDIT_POST, sessionId, state.fid, state.tid, state.pageOf(action.post.pid) ?: state.page,
                    action.post.pid, action.post.floor, null, null, null, state.title,
                ),
            )
            is ThreadAction.Delete -> delete(state, action.post)
            is ThreadAction.SharePost -> sharePost(state, action.post)
            is ThreadAction.ShowOnly -> viewModel.showOnly(action.post.uid, action.post.author)
            is ThreadAction.Block -> viewModel.block(action.post.author)
            is ThreadAction.Unblock -> viewModel.unblock(action.post.author)
            is ThreadAction.Copy -> {
                activity.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("帖子", postText(action.post.parts)))
                UIUtils.toast("已复制")
            }
            is ThreadAction.UserInfo -> FragmentUtils.showUserInfoActivity(activity, false, action.uid, action.name)
            is ThreadAction.Warnings -> viewModel.showWarnings(action.uid)
            ThreadAction.CloseWarnings -> viewModel.closeWarnings()
            // The view model sends it and says how it went; the menu shows the change at once, and what the forum
            // made of it once it answers, as before it if it failed.
            ThreadAction.ToggleFavorite -> {
                if (saved.favorite) favorites.remove(SavedThreads.FAVORITES, state.tid, ::updateSaved)
                else favorites.add(SavedThreads.FAVORITES, state.tid, ::updateSaved)
                saved = saved.copy(favorite = !saved.favorite)
            }
            ThreadAction.ToggleAttention -> {
                if (saved.attention) favorites.remove(SavedThreads.ATTENTION, state.tid, ::updateSaved)
                else favorites.add(SavedThreads.ATTENTION, state.tid, ::updateSaved)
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
            ThreadAction.Back, ThreadAction.Login, ThreadAction.CloseReply, is ThreadAction.ChangeAppearance, is ThreadAction.Report -> Unit
        }
    }

    /**
     * Records thread [tid] in 浏览记录 once a page loads; again whenever page 1 loads, which tells who started it and
     * when, and whenever its last page loads, which tells how many replies the user has now seen (not in 只看楼主,
     * which leaves out the others' posts).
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
            link.type == FragmentArgs.TYPE_THREAD && link.tid == tid && !link.postId.isNullOrEmpty() -> viewModel.openPost(link.postId!!, tid)
            else -> FragmentUtils.show(activity, link)
        }
    }

    /** The arguments of a reply to the thread. */
    fun threadReplyArgs(): Bundle {
        val state = viewModel.state.value
        return PostActivity.args(
            PostHelper.MODE_REPLY_THREAD, sessionId, state.fid, state.tid, state.page, null, -1, null, null, null, state.title,
        )
    }

    /**
     * Goes on with [draft], of this thread: a reply in the quick-reply bar or the editor, an edit in the editor. With
     * [sessionExpired], the forum didn't take it because the session had expired: the login sheet opens over it.
     */
    fun continueDraft(draft: Draft, sessionExpired: Boolean = false) {
        val after = { args: Bundle -> if (sessionExpired) PostActivity.afterSessionExpired(args) else args }
        if (draft.mode != PostHelper.MODE_EDIT_POST) return reply(after(draftArgs(draft)))
        val state = viewModel.state.value
        write(
            after(
                PostActivity.args(
                    PostHelper.MODE_EDIT_POST, sessionId, state.fid.takeIf { it > 0 } ?: draft.fid, state.tid, draft.page, draft.pid,
                    draft.floor, null, null, null, state.title,
                ),
            ),
        )
    }

    /**
     * The arguments that go on with [draft], an unsent reply in this thread: to the floor it replied to or quoted, as
     * it was, or to the thread. The editor restores its text and images.
     */
    private fun draftArgs(draft: Draft): Bundle {
        if (draft.mode != PostHelper.MODE_REPLY_POST && draft.mode != PostHelper.MODE_QUOTE_POST) return threadReplyArgs()
        val state = viewModel.state.value
        return PostActivity.args(
            draft.mode, sessionId, state.fid.takeIf { it > 0 } ?: draft.fid, state.tid, draft.page, draft.pid, draft.floor,
            draft.floorAuthor, null, draft.quote, state.title,
        )
    }

    /** Replies to or quotes [post]: the editor gets its author and words. */
    private fun writeAbout(mode: Int, state: ThreadScreenViewModel.UiState, post: Post) {
        reply(PostActivity.args(mode, sessionId, state.fid, state.tid, -1, post.pid, post.floor, post.author, null, postText(post.parts), state.title))
    }

    /** Deletes a post: the forum deletes it if it can, or else the post is emptied. */
    private fun delete(state: ThreadScreenViewModel.UiState, post: Post) {
        val bean = PostBean().apply {
            fid = state.fid
            tid = state.tid
            pid = post.pid
            floor = post.floor
            content = postText(post.parts)
            if (post.floor == 1) subject = state.title
        }
        services.postSender.send(sessionId, PostHelper.MODE_QUICK_DELETE, null, bean, draft = null)
    }

    /** A post's words to share, headed with whether it starts the thread or replies, and the thread's title. */
    private fun sharePost(state: ThreadScreenViewModel.UiState, post: Post) {
        val text = (if (post.floor == 1) "主题 ：" else "回帖 ：") + state.title + "\n" +
            post.floor + "#  作者 ：" + post.author + "\n" + postText(post.parts) + "\n\n" + endpoints.thread(state.tid)
        activity.startActivity(
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享文字内容"),
        )
    }

    /** Votes in the poll: the chosen options with the poll's form hash, sent as a post. */
    private fun vote(state: ThreadScreenViewModel.UiState, answers: List<String>) {
        val poll = state.posts.firstNotNullOfOrNull { it.poll } ?: return
        val post = PostBean().apply {
            fid = state.fid
            tid = state.tid
            pollAnswers = answers
        }
        val info = PrePostInfoBean().apply { formhash = poll.formhash }
        services.postSender.send(sessionId, PostHelper.MODE_VOTE_POLL, info, post, draft = null)
    }

    /** The loaded posts' pictures in the viewer, at the one tapped. */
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
        // A picture of a quoted post that isn't loaded shows alone.
        if (pictures.none { it.content == url }) {
            pictures.clear()
            pictures += ContentImg(url, 0, "")
        }
        val index = pictures.indexOfFirst { it.content == url }.coerceAtLeast(0)
        activity.startActivity(
            Intent(activity, ImageViewerActivity::class.java)
                .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, index)
                .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, pictures),
        )
    }

    /** Downloads an attachment with the forum's login, which only the forum gets. */
    private fun download(url: String, title: String) {
        try {
            UIUtils.toast("开始下载 $title ...")
            Utils.download(activity, services.okHttpHelper, url, title)
        } catch (e: Exception) {
            UIUtils.toast("下载出现错误，请使用浏览器下载\n" + e.message)
        }
    }

    /** Shares a thread: its title, starter and address. */

    private fun share(state: ThreadScreenViewModel.UiState) {
        val starter = state.pages.firstOrNull { it.page == 1 }?.posts?.firstOrNull { it.floor == 1 }?.author
        val text = buildString {
            append("主题：").append(state.title).append('\n')
            if (starter != null) append("作者：").append(starter).append('\n')
            append(endpoints.thread(state.tid))
        }
        activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "分享"))
    }

    /**
     * A post sent from this thread: when it is posted, the page that shows it opens; deleting the thread leaves it. One
     * the forum didn't take because the session had expired goes on in the editor, with the login sheet over it.
     */
    fun onPostEvent(event: PostEvent, onClose: () -> Unit) {
        if (event.mSessionId != sessionId) return
        val post = event.mPostResult
        // A thread deleted is left for the main screen too, which is stopped behind this one on a phone: its list
        // loads again when it comes back, and takes the event then.
        val threadDeleted = event.mStatus == Constants.STATUS_SUCCESS && post?.isDelete == true && post.floor == 1
        if (!threadDeleted) services.postSender.events.take(event)
        when (event.mStatus) {
            Constants.STATUS_IN_PROGRESS -> showMessage("正在发表...")
            Constants.STATUS_SUCCESS -> {
                showMessage(event.mMessage)
                // The forum took the post, whose draft is gone now.
                viewModel.loadDraft()
                // A vote shows its result on the first page, an edit or deletion on its page; a reply is on the last.
                when (event.mMode) {
                    PostHelper.MODE_VOTE_POLL -> {
                        viewModel.voted(post?.tid.orEmpty(), post?.pollAnswers.orEmpty())
                        viewModel.reload(1)
                    }
                    PostHelper.MODE_EDIT_POST, PostHelper.MODE_QUICK_DELETE ->
                        if (post?.isDelete == true && post.floor == 1) onClose()
                        else post?.pid?.let { viewModel.state.value.pageOf(it) }?.let(viewModel::reload) ?: viewModel.refresh()
                    else -> viewModel.openLatest()
                }
            }
            else -> {
                val draft = event.mDraft
                val unsentId = event.mMaybeSentId
                when {
                    event.mSessionExpired && draft != null -> continueDraft(draft, sessionExpired = true)
                    // It may have gone out: the card asks before anything is sent again.
                    unsentId != null -> {
                        // 正在发表... is over, and would cover the card's buttons.
                        snackbar.currentSnackbarData?.dismiss()
                        unsent.show(unsentId, event.mMode, event.mMaybeSentCause.orEmpty())
                    }
                    else -> showMessage(event.mMessage)
                }
            }
        }
    }

    /** 重发 settled a post that may not have gone out: it says how, and the thread shows the post as after any post. */
    fun onUnsentEvent(event: UnsentPostViewModel.Event) {
        val mode = when (event) {
            is UnsentPostViewModel.Event.AlreadyPosted -> event.mode.also { showMessage(alreadyPostedMessage(it)) }
            is UnsentPostViewModel.Event.Sent -> event.mode.also { showMessage("发表成功!") }
        }
        // The draft went with it.
        viewModel.loadDraft()
        if (mode == PostHelper.MODE_EDIT_POST) viewModel.refresh() else viewModel.openLatest()
    }

    private fun showMessage(message: String?) {
        if (message.isNullOrEmpty()) return
        scope.launch { snackbar.showSnackbar(message) }
    }
}
