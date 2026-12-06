package com.lichader.hipdanext.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.utils.UIUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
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

    fun add(list: SavedThreads, tid: String?) = run(tid, "添加失败 : ") { repository.add(list, it) }

    fun remove(list: SavedThreads, tid: String?) = run(tid, "移除失败 : ") { repository.remove(list, it) }

    /**
     * Removes [tids] through the list page's form, from the list screen, in one request. [onDone] is told whether
     * the forum took them off.
     */
    fun delete(list: SavedThreads, tids: List<String>, onDone: (Boolean) -> Unit = {}) {
        if (tids.isEmpty()) {
            UIUtils.toast("参数错误")
            onDone(false)
            return
        }
        viewModelScope.launch {
            withContext(NonCancellable) {
                var done = false
                val message = try {
                    repository.delete(list, tids)
                    done = true
                    "已取消" + if (list == SavedThreads.FAVORITES) "收藏" else "关注"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "移除失败 : " + errors.format(e)
                }
                UIUtils.toast(message)
                onDone(done)
            }
        }
    }

    private fun run(tid: String?, failure: String, action: suspend (String) -> String) {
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
            }
        }
    }
}
