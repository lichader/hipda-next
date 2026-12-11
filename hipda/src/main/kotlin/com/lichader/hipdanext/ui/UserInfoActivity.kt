package com.lichader.hipdanext.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.SearchBean
import com.lichader.hipdanext.data.lists.SimpleListType
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.ui.main.readAppearance
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * A user's profile, drawn in Compose by [UserInfoScreen]. The profile and the blacklist go through
 * [UserInfoViewModel]; the list of the user's threads through a [SimpleListViewModel]. Sending a message opens the
 * conversation screen.
 */
@AndroidEntryPoint
class UserInfoActivity : AppCompatActivity() {

    @Inject lateinit var settings: HiSettingsHelper

    private val viewModel: UserInfoViewModel by viewModels()
    private val threadsViewModel: SimpleListViewModel by viewModels()

    // The app's 字体大小, in place of the system's when the user chose one.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        threadsViewModel.init(SimpleListType.SEARCH_USER_THREADS)
        val appearance = readAppearance(settings)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val threads by threadsViewModel.state.collectAsStateWithLifecycle()
            HiPdaTheme(black = appearance.black, wallpaperColors = appearance.wallpaperColors) {
                UserInfoScreen(viewModel.uid, state, threads, ::onAction)
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.messages.collect(UIUtils::toast) }
            }
        }
    }

    private fun onAction(action: UserInfoAction) {
        when (action) {
            UserInfoAction.Close -> finish()
            UserInfoAction.SendMessage -> FragmentUtils.showSmsActivity(this, false, viewModel.uid, viewModel.state.value.username)
            // Only the first time: showing them again, folding, unfolding or rotating keeps what the view model has,
            // and a failure waits for 重试.
            is UserInfoAction.ShowThreads -> if (action.show && threadsViewModel.search == null) loadThreads()
            UserInfoAction.ThreadsPaneShown -> if (threadsViewModel.search == null) loadThreads()
            UserInfoAction.RetryThreads -> retryThreads()
            is UserInfoAction.OpenThread -> openThread(action)
            UserInfoAction.LoadMoreThreads -> if (!threadsViewModel.isLoading) threadsViewModel.loadMore()
            UserInfoAction.RefreshAvatar -> refreshAvatar()
            is UserInfoAction.ChangeBlacklist -> if (action.add) viewModel.addToBlacklist() else viewModel.removeFromBlacklist()
        }
    }

    private fun loadThreads() {
        threadsViewModel.setSearch(SearchBean(uid = viewModel.uid))
        threadsViewModel.refresh()
    }

    /** 重试: the page that failed, once; the first page again if none loaded. */
    private fun retryThreads() {
        if (threadsViewModel.isLoading) return
        if (threadsViewModel.state.value.items.isEmpty()) loadThreads() else threadsViewModel.loadMore()
    }

    private fun openThread(action: UserInfoAction.OpenThread) {
        val item = action.item
        val tid = item.tid ?: return
        if (action.atLastPage) {
            FragmentUtils.showThreadActivity(
                this, false, tid, item.title,
                ThreadScreenActivity.LAST_PAGE, ThreadScreenActivity.LAST_FLOOR_OF_PAGE, null,
            )
        } else {
            FragmentUtils.showThreadActivity(this, false, tid, item.title, -1, -1, null)
        }
    }

    private fun refreshAvatar() {
        val url = viewModel.state.value.avatarUrl
        if (url.isNullOrEmpty()) {
            UIUtils.toast("用户未设置头像")
            return
        }
        lifecycleScope.launch {
            GlideHelper.clearAvatarCache(url)
            viewModel.avatarRefreshed()
            UIUtils.toast("头像已经刷新")
        }
    }

    companion object {
        const val ARG_USERNAME = "USERNAME"
        const val ARG_UID = "UID"
    }
}
