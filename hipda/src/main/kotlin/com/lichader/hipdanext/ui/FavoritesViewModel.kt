package com.lichader.hipdanext.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.data.favorites.SavedChange
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 收藏 and 关注 for the thread and the lists: whether a thread is in them, and adding or removing it. As before, each
 * result is a toast, and a request goes on, its toast too, even if the screen goes.
 */
@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val repository: FavoritesRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    fun isSaved(list: SavedThreads, tid: String?): Boolean = repository.isSaved(list, tid)

    /** Adds thread [tid] to [list]; [onDone] hears when the forum answered, or failed to. */
    fun add(list: SavedThreads, tid: String?, onDone: () -> Unit = {}) = run(tid, "添加失败 : ", onDone) { repository.add(list, it) }

    /** Removes thread [tid] from [list]; [onDone] hears when the forum answered, or failed to. */
    fun remove(list: SavedThreads, tid: String?, onDone: () -> Unit = {}) = run(tid, "移除失败 : ", onDone) { repository.remove(list, it) }

    /** Each change the forum confirmed. */
    val changes: SharedFlow<SavedChange> get() = repository.changes

    /**
     * Turns 有新回复时提醒, the forum's attention, [on] or off for thread [tid]. On also adds the thread to the favorites
     * if the device doesn't know it there: one more request, only then. Off leaves the favorites alone.
     */
    fun setReminder(tid: String, on: Boolean) {
        if (!on) return remove(SavedThreads.ATTENTION, tid)
        add(SavedThreads.ATTENTION, tid)
        if (!isSaved(SavedThreads.FAVORITES, tid)) add(SavedThreads.FAVORITES, tid)
    }

    /**
     * 取消收藏 of thread [tid] through the favorites page's form, as the list did; with [reminder] on, the reminder goes
     * too, so the thread leaves 有提醒 as well.
     */
    fun unsave(tid: String, reminder: Boolean) {
        delete(SavedThreads.FAVORITES, listOf(tid))
        if (reminder) remove(SavedThreads.ATTENTION, tid)
    }

    /** Removes [tids] through the list page's form, from the list screen, in one request. */
    fun delete(list: SavedThreads, tids: List<String>) {
        if (tids.isEmpty()) {
            UIUtils.toast("参数错误")
            return
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                val message = try {
                    repository.delete(list, tids)
                    "已取消" + if (list == SavedThreads.FAVORITES) "收藏" else "关注"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "移除失败 : " + errors.format(e)
                }
                UIUtils.toast(message)
            }
        }
    }

    private fun run(tid: String?, failure: String, onDone: () -> Unit, action: suspend (String) -> String) {
        if (tid.isNullOrEmpty()) {
            UIUtils.toast("参数错误")
            return
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                val message = try {
                    action(tid)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    failure + errors.format(e)
                }
                UIUtils.toast(message)
                onDone()
            }
        }
    }
}
