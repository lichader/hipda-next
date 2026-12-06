package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.HistoryDao
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The main screen's background chores, as the app always did them: at start-up the image host, read again at most
 * once an hour; once a day, and after each login, the clean-up of the local caches and, when logged in, the blacklist
 * sync. Each chore goes on even if the screen goes.
 */
@HiltViewModel
class ChoresViewModel @Inject constructor(
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
    private val blacklist: BlacklistRepository,
    private val server: ForumServerRepository,
    private val contentDao: ContentDao,
    private val historyDao: HistoryDao,
) : ViewModel() {

    /** As the app starts: the image host if an hour has passed, then the daily chores if a day has. */
    fun onStart() {
        background {
            try {
                server.update(force = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // As before, a refresh at start-up fails silently.
            }
        }
        runDaily(force = false)
    }

    /** After a login: the daily chores now, the blacklist sync with them. */
    fun afterLogin() = runDaily(force = true)

    private fun runDaily(force: Boolean) {
        val last = settings.getStringValue(HiSettingsHelper.PERF_LAST_TASK_TIME, "0").toLongOrNull()
        if (force || last == null || System.currentTimeMillis() > last + DAY_MILLIS) {
            background {
                withContext(Dispatchers.IO) {
                    contentDao.cleanup()
                    historyDao.cleanup()
                    Utils.cleanPictures()
                    Utils.cleanTempUploadFiles()
                    Utils.cleanShareTempFiles()
                }
            }
            settings.setStringValue(HiSettingsHelper.PERF_LAST_TASK_TIME, System.currentTimeMillis().toString())
        }
        val synced = settings.blacklistSyncTime
        if (account.isLoggedIn() && (force || synced == null || System.currentTimeMillis() > synced.time + DAY_MILLIS)) {
            background {
                try {
                    blacklist.sync()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // As before, a failed background sync is only logged.
                    Logger.e(e)
                }
            }
        }
    }

    /** Runs [chore] at once, and to its end even if the screen goes. */
    private fun background(chore: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { chore() } }
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
    }
}
