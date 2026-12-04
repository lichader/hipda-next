package com.lichader.hipdanext.ui.main

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.async.LoginHelper
import com.lichader.hipdanext.async.NetworkReady
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.job.PostEvent
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.SimpleListTypes
import com.lichader.hipdanext.ui.ThreadListViewModel
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * The redesigned main screen, opened as a preview from the settings while it is built. The current main screen,
 * underneath, still does the app's start-up work and the login; screens without a new design open as they are.
 */
@AndroidEntryPoint
class MainScreenActivity : AppCompatActivity() {

    @Inject lateinit var settings: HiSettingsHelper
    @Inject lateinit var loginHelper: LoginHelper
    @Inject lateinit var postSender: PostSender
    @Inject lateinit var threadUpdates: ThreadUpdates
    @Inject lateinit var networkReady: NetworkReady
    @Inject lateinit var notiHelper: NotiHelper
    @Inject lateinit var endpoints: HiPdaEndpoints

    private val threadList: ThreadListViewModel by viewModels()
    private val snackbar = SnackbarHostState()
    private lateinit var sessionId: String

    private var forumId by mutableIntStateOf(0)
    private var typeId by mutableStateOf("")
    private var reloading by mutableStateOf(false)
    private var loggedOut by mutableStateOf(false)
    private var account by mutableStateOf<AccountEntry?>(null)
    private var unreadMessages by mutableIntStateOf(0)
    private var avatars by mutableStateOf<AvatarSource?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        sessionId = savedInstanceState?.getString(STATE_SESSION) ?: UUID.randomUUID().toString()
        forumId = savedInstanceState?.getInt(STATE_FORUM) ?: settings.lastForumId
        typeId = savedInstanceState?.getString(STATE_TYPE).orEmpty()
        threadList.setForum(forumId)
        threadList.setType(typeId)
        threadList.start()

        setContent {
            val list by threadList.state.collectAsStateWithLifecycle()
            val forums = forums()
            val state = MainScreenState(
                forums = forums,
                forum = forums.firstOrNull { it.fid == forumId } ?: ForumEntry(forumId, forumName(forumId)),
                threads = list.threads,
                loading = list.loading,
                types = list.types,
                typeId = typeId,
                reloading = reloading,
                loggedOut = loggedOut,
                account = account,
                unreadMessages = unreadMessages,
                avatars = avatars,
            )
            HiPdaTheme(black = settings.darkTheme == HiSettingsHelper.THEME_BLACK) {
                MainScreen(state, snackbar, ::onAction)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { threadList.events.collect(::onListEvent) }
                launch { postSender.events.events.collect(::onPostEvent) }
                launch {
                    threadUpdates.events.collect { event ->
                        if (event.mFid == forumId && event.mTid != null) threadList.updateThread(event.mTid, event.mTitle, event.mReplyCount)
                    }
                }
                launch {
                    networkReady.events.collect {
                        if (threadList.state.value.threads.isEmpty() && !threadList.isLoading) threadList.refresh()
                    }
                }
                launch {
                    notiHelper.newNotifications.events.collect { event ->
                        notiHelper.newNotifications.take(event)
                        updateUnread()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updateAccount()
        updateUnread()
        // The avatar setting can ask for pictures on Wi-Fi only, so the network decides each time.
        avatars = if (settings.isLoadAvatar) AvatarSource(endpoints::avatar) else null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SESSION, sessionId)
        outState.putInt(STATE_FORUM, forumId)
        outState.putString(STATE_TYPE, typeId)
    }

    private fun onAction(action: MainAction) {
        when (action) {
            is MainAction.SelectForum -> selectForum(action.forum.fid)
            is MainAction.SelectType -> selectType(action.typeId)
            MainAction.Refresh -> threadList.refresh()
            MainAction.LoadMore -> threadList.loadMore()
            is MainAction.OpenThread -> with(action.thread) {
                FragmentUtils.showThreadActivity(this@MainScreenActivity, false, tid, title, -1, -1, null, maxPage)
            }
            MainAction.NewThread -> FragmentUtils.showNewPostActivity(this, forumId, sessionId)
            MainAction.Search -> FragmentUtils.showSearchActivity(this, false, forumId, "")
            is MainAction.Open -> when (action.destination) {
                Destination.Forums -> Unit
                Destination.NewPosts -> showList(SimpleListTypes.TYPE_NEW_POSTS)
                // Until 消息 has its own screen: the private messages, or the thread notifications if only they are new.
                Destination.Messages -> {
                    val noti = notiHelper.currentNotification
                    showList(if (noti.smsCount == 0 && noti.threadCount > 0) SimpleListTypes.TYPE_THREAD_NOTIFY else SimpleListTypes.TYPE_SMS)
                }
                Destination.Favorites -> showList(SimpleListTypes.TYPE_FAVORITES)
                Destination.History -> showList(SimpleListTypes.TYPE_HISTORIES)
            }
            MainAction.MyThreads -> showList(SimpleListTypes.TYPE_MYPOST)
            MainAction.MyReplies -> showList(SimpleListTypes.TYPE_MYREPLY)
            MainAction.ThreadNotifications -> showList(SimpleListTypes.TYPE_THREAD_NOTIFY)
            MainAction.Settings -> startActivity(Intent(this, SettingActivity::class.java))
            MainAction.BackToClassic -> finish()
        }
    }

    private fun selectForum(fid: Int) {
        if (fid == forumId) return
        forumId = fid
        typeId = ""
        settings.setLastForumId(fid)
        loggedOut = false
        threadList.clear()
        threadList.setForum(fid)
        threadList.setType(typeId)
        threadList.refresh()
    }

    private fun selectType(id: String) {
        typeId = id
        reloading = true
        threadList.setType(id)
        threadList.refresh()
    }

    private fun showList(type: Int) = FragmentUtils.showSimpleListActivity(this, false, type)

    private fun onListEvent(event: ThreadListViewModel.Event) {
        when (event) {
            is ThreadListViewModel.Event.Loaded -> {
                loggedOut = false
                reloading = false
            }
            is ThreadListViewModel.Event.Failed -> {
                reloading = false
                showMessage(event.message)
            }
            ThreadListViewModel.Event.NotLoggedIn -> {
                reloading = false
                loggedOut = true
            }
            ThreadListViewModel.Event.UidLearned -> updateAccount()
            ThreadListViewModel.Event.FirstPageEmpty -> showMessage("置顶贴较多，请在网页版论坛 个人中心 将 论坛个性化设定 - 每页主题 设为 默认")
        }
    }

    /** Results of posts sent from this screen, and deletions that change this forum's list. */
    private fun onPostEvent(event: PostEvent) {
        val post = event.mPostResult
        if (post != null && post.isDelete && post.fid == forumId && post.floor == 1) {
            postSender.events.take(event)
            threadList.refresh()
        }
        if (event.mSessionId != sessionId) return
        postSender.events.take(event)
        when (event.mStatus) {
            Constants.STATUS_IN_PROGRESS -> showMessage("正在发表...")
            Constants.STATUS_SUCCESS -> {
                showMessage(event.mMessage)
                if (post != null) FragmentUtils.showThreadActivity(this, true, post.tid, post.subject, -1, -1, null, -1)
                threadList.refresh()
            }
            else -> showMessage(event.mMessage)
        }
    }

    private fun showMessage(message: String?) {
        if (message.isNullOrEmpty()) return
        lifecycleScope.launch { snackbar.showSnackbar(message) }
    }

    private fun updateAccount() {
        account = if (loginHelper.isLoggedIn()) AccountEntry(settings.username.orEmpty(), settings.uid.orEmpty()) else null
    }

    private fun updateUnread() {
        val noti = notiHelper.currentNotification
        unreadMessages = noti.smsCount + noti.threadCount
    }

    private fun forums(): List<ForumEntry> = settings.forums.map { ForumEntry(it, forumName(it)) }

    private fun forumName(fid: Int): String = HiUtils.getForumByFid(fid)?.name ?: "论坛 $fid"

    private companion object {
        const val STATE_SESSION = "session"
        const val STATE_FORUM = "forum"
        const val STATE_TYPE = "type"
    }
}
