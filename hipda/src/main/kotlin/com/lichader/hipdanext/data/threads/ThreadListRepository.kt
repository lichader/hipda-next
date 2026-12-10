package com.lichader.hipdanext.data.threads

import android.content.Context
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.data.history.HistoryRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.threads.ThreadListApi
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.service.NotiHelper
import com.vdurmont.emoji.EmojiParser
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

data class ThreadListResult(
    /** The page's threads after the user's filters, with emoji shortcodes in titles converted. */
    val threads: List<ThreadSummary>,
    /** True if the page told the app the account's uid for the first time. */
    val learnedUid: Boolean,
    /** The forum's thread types, 全部 first; empty if it has none. */
    val types: List<ThreadType> = emptyList(),
)

/**
 * Forums' thread lists. Main-safe; throws [ForumException] if the request fails, or
 * [AccountChangedException] if the account changed meanwhile.
 */
interface ThreadListRepository {

    /**
     * Page [page] of the forum's threads of type [typeId], or of all types if it is null or empty. */
    suspend fun page(forumId: Int, page: Int, typeId: String? = null): ThreadListResult
}

/** Applies what the old `HiParserThreadList` and `ThreadListJob` did around parsing. */
@Singleton
class DefaultThreadListRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: ThreadListApi,
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
    private val notiHelper: NotiHelper,
    private val keywords: BlockedKeywords,
    private val history: HistoryRepository,
) : ThreadListRepository {

    override suspend fun page(forumId: Int, page: Int, typeId: String?): ThreadListResult {
        val generation = account.generation.value
        val result = api.page(forumId, page, typeId?.ifEmpty { null }, settings.isSortByPostTime(forumId))
        if (account.generation.value != generation) throw AccountChangedException()

        notiHelper.fetchNotificationAsync(context, result.header.noticeCount)
        HiSettingsHelper.updateMobileNetworkStatus(context)
        val learnedUid = learnUid(result.header)
        // 浏览记录 shows the threads' latest counts.
        history.saveReplies(result.threads.mapNotNull { thread -> thread.replyCount.toIntOrNull()?.let { thread.tid to it } }.toMap())
        val threads = result.threads
            .filterNot { (it.sticky && !settings.isShowStickThreads) || settings.isInBlacklist(it.author) }
            .map { it.copy(title = EmojiParser.parseToUnicode(it.title)) }
            .let { threads -> keywords.filter(threads, { it.tid }, { it.title }) }
        return ThreadListResult(threads, learnedUid, result.types)
    }

    /** While the uid is unknown, take it from the page header, and the username's spelling with it. */
    private fun learnUid(header: PageHeader): Boolean {
        val uid = header.accountUid ?: return false
        if (!settings.uid.isNullOrEmpty()) return false
        val name = header.accountName.orEmpty()
        val stored = settings.username.orEmpty()
        if (stored != name && stored.equals(name, ignoreCase = true)) settings.username = name
        settings.uid = uid
        settings.saveCurrentProfile()
        return true
    }
}
