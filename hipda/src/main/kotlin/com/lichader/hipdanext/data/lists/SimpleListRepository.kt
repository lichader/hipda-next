package com.lichader.hipdanext.data.lists

import android.content.Context
import com.lichader.hipdanext.bean.SearchBean
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.data.favorites.FavoritesCache
import com.lichader.hipdanext.data.history.HistoryRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.ListsApi
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.lists.SearchQuery
import com.lichader.hipdanext.ui.SimpleListTypes
import com.lichader.hipdanext.service.NotiHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class SimpleListResult(
    val items: List<ListItem>,
    val maxPage: Int,
    /** New posts' search, for the following pages. */
    val searchId: String?,
    /** The forum's page had nothing, before the user's blocked keywords left any out. */
    val forumEmpty: Boolean = items.isEmpty(),
)

/**
 * The simple lists: the account's posts, replies, messages, notices, new posts, saved threads and
 * searches. Main-safe; throws [ForumException] if a request fails, or [AccountChangedException] if
 * the account changed meanwhile.
 */
interface SimpleListRepository {

    /**
     * Page [page] of the list of [type], one of [SimpleListTypes].
     *
     * @param searchId the search of page 1's result, for new posts and a user's threads; null to start one
     * @param search the search's terms for `TYPE_SEARCH`, or the user's uid for `TYPE_SEARCH_USER_THREADS`
     */
    suspend fun page(type: Int, page: Int, searchId: String?, search: SearchBean? = null): SimpleListResult
}

/** Does what the old `SimpleListJob`, `HiParser` and `SimpleListFragment` did around parsing. */
@Singleton
class DefaultSimpleListRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ListsApi,
    private val account: AccountRepository,
    private val notiHelper: NotiHelper,
    private val favoritesCache: FavoritesCache,
    private val keywords: BlockedKeywords,
    private val history: HistoryRepository,
) : SimpleListRepository {

    override suspend fun page(type: Int, page: Int, searchId: String?, search: SearchBean?): SimpleListResult {
        val generation = account.generation.value
        val result = when (type) {
            SimpleListTypes.TYPE_MYREPLY -> api.myReplies(page)
            SimpleListTypes.TYPE_MYPOST -> api.myThreads(page)
            SimpleListTypes.TYPE_SMS -> api.messages()
            SimpleListTypes.TYPE_THREAD_NOTIFY -> api.notices()
            SimpleListTypes.TYPE_NEW_POSTS -> api.newPosts(searchId, page)
            SimpleListTypes.TYPE_FAVORITES -> api.savedThreads(SavedThreads.FAVORITES, page)
            SimpleListTypes.TYPE_ATTENTION -> api.savedThreads(SavedThreads.ATTENTION, page)
            SimpleListTypes.TYPE_SEARCH -> requireNotNull(search) { "A search needs its terms" }.let {
                api.search(SearchQuery(it.query, it.author, it.forum, it.isFulltext), page)
            }
            SimpleListTypes.TYPE_SEARCH_USER_THREADS ->
                api.userThreads(requireNotNull(search) { "A user's threads need the uid" }.uid, searchId, page)
            else -> throw IllegalArgumentException("Not a simple list type: $type")
        }
        if (account.generation.value != generation) throw AccountChangedException()

        notiHelper.fetchNotificationAsync(context, result.header.noticeCount)
        if (result.items.isNotEmpty()) {
            when (type) {
                SimpleListTypes.TYPE_FAVORITES -> {
                    favoritesCache.addAll(SavedThreads.FAVORITES, tids(result.items))
                    history.saveReplies(replies(result.items))
                }
                SimpleListTypes.TYPE_ATTENTION -> {
                    favoritesCache.addAll(SavedThreads.ATTENTION, tids(result.items))
                    history.saveReplies(replies(result.items))
                }
                SimpleListTypes.TYPE_SMS -> notiHelper.currentNotification.clearSmsCount()
                SimpleListTypes.TYPE_THREAD_NOTIFY -> notiHelper.currentNotification.threadCount = 0
            }
        }
        val items = when (type) {
            SimpleListTypes.TYPE_NEW_POSTS, SimpleListTypes.TYPE_SEARCH -> keywords.filter(result.items, { it.tid }, { it.title })
            else -> result.items
        }
        return SimpleListResult(items, result.maxPage, result.searchId, forumEmpty = result.items.isEmpty())
    }

    private fun tids(items: List<ListItem>): Set<String> = items.mapNotNullTo(HashSet()) { it.tid }

    /** The threads' reply counts, by thread ID, for 浏览记录. */
    private fun replies(items: List<ListItem>): Map<String, Int> =
        items.mapNotNull { item -> item.tid?.let { tid -> item.replies?.let { tid to it } } }.toMap()
}
