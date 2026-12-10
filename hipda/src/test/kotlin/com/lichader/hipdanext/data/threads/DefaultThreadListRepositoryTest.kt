package com.lichader.hipdanext.data.threads

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.data.history.FakeHistoryRepository
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.threads.ThreadListApi
import com.lichader.hipdanext.forum.threads.ThreadListPage
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.utils.HiUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultThreadListRepositoryTest {

    private val settings = SingletonEntryPoint.get().settings()
    private val notiHelper = SingletonEntryPoint.get().notiHelper()
    private val account = FakeAccount()
    private val api = FakeThreadListApi()
    private val history = FakeHistoryRepository()
    private val keywords = DefaultBlockedKeywords(ApplicationProvider.getApplicationContext(), settings)
    private val repository = DefaultThreadListRepository(ApplicationProvider.getApplicationContext(), api, settings, account, notiHelper, keywords, history)

    @Before
    fun setUp() {
        notiHelper.holdFetchNotify()
        settings.uid = "100001"
        settings.username = "test_user"
        settings.blacklists = mutableListOf()
        settings.isShowStickThreads = true
    }

    @Test
    fun blacklistedAuthorsAndHiddenStickyThreadsAreLeftOut() = runBlocking {
        api.threads = listOf(summary("1", "user_1", sticky = true), summary("2", "user_2"), summary("3", "user_3"))
        settings.blacklists = mutableListOf("user_2")
        settings.isShowStickThreads = false

        assertEquals(listOf("3"), repository.page(2, 1).threads.map { it.tid })
    }

    @Test
    fun threadsWithABlockedKeywordInTheTitleAreLeftOut() = runBlocking {
        api.threads = listOf(summary("1", "user_1", title = "海淘代购"), summary("2", "user_2", title = "iPhone 求购"), summary("3", "user_3"))
        keywords.add("代购")
        keywords.add("IPHONE")

        assertEquals(listOf("3"), repository.page(2, 1).threads.map { it.tid })
        assertEquals(listOf(1, 1), keywords.keywords().map { it.filteredToday })
    }

    @Test
    fun thePagesReplyCountsGoToTheHistory() = runBlocking {
        api.threads = listOf(summary("1", "user_1", replies = "12"), summary("2", "user_2", replies = "-"))

        repository.page(2, 1)
        assertEquals("only counts that are numbers", listOf(mapOf("1" to 12)), history.savedReplies)
    }

    @Test
    fun emojiShortcodesInTitlesAreConverted() = runBlocking {
        api.threads = listOf(summary("1", "user_1", title = "hi :smile:"))

        assertEquals("hi 😄", repository.page(2, 1).threads.single().title)
    }

    @Test
    fun theUidIsLearnedOnlyWhileUnknown() = runBlocking {
        api.header = PageHeader("100001", "Test_User", 0)
        assertFalse(repository.page(2, 1).learnedUid)
        assertEquals("test_user", settings.username)

        settings.uid = ""
        assertTrue(repository.page(2, 1).learnedUid)
        assertEquals("100001", settings.uid)
        assertEquals("Test_User", settings.username)
    }

    @Test
    fun aDifferentlyNamedAccountKeepsTheStoredUsername() = runBlocking {
        settings.uid = ""
        api.header = PageHeader("100002", "other_user", 0)

        assertTrue(repository.page(2, 1).learnedUid)
        assertEquals("test_user", settings.username)
    }

    @Test
    fun aPageFetchedAcrossAnAccountChangeIsDropped() {
        settings.uid = ""
        api.duringRequest = { account.generation.value++ }

        assertThrows(AccountChangedException::class.java) { runBlocking { repository.page(2, 1) } }
        assertEquals("", settings.uid)
    }

    @Test
    fun theTypeAskedForIsTheFilterAndNoneOrEmptyMeansAllTypes() = runBlocking {
        repository.page(HiUtils.FID_BS, 1, "5")
        assertEquals("5", api.lastTypeId)

        repository.page(HiUtils.FID_BS, 1, "")
        assertEquals(null, api.lastTypeId)

        repository.page(HiUtils.FID_BS, 1)
        assertEquals("no type asked for: no filter, Buy & Sell included", null, api.lastTypeId)
    }

    @Test
    fun theForumsTypesArePassedOn() = runBlocking {
        api.types = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"))
        assertEquals(api.types, repository.page(2, 1, "").types)
    }

    private fun summary(tid: String, author: String, sticky: Boolean = false, title: String = "T", replies: String = "0") = ThreadSummary(
        tid = tid, title = title, titleColor = null, type = null, isNew = false, sticky = sticky, poll = false,
        author = author, authorId = "200001", timeCreate = "2026-1-1", timeUpdate = null, replyCount = replies,
        viewCount = "0", lastPost = author, withPictures = false, maxPage = 1,
    )

    private class FakeThreadListApi : ThreadListApi {
        var threads = emptyList<ThreadSummary>()
        var header = PageHeader(null, null, 0)
        var duringRequest: () -> Unit = {}
        var lastTypeId: String? = null
        var types = emptyList<ThreadType>()
        override suspend fun page(forumId: Int, page: Int, typeId: String?, orderByPostTime: Boolean): ThreadListPage {
            lastTypeId = typeId
            duringRequest()
            return ThreadListPage(threads, header, types)
        }
    }

    private class FakeAccount : AccountRepository {
        override val generation = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = true
        override fun hasAccount() = true
        override fun hasStoredCredentials() = true
        override suspend fun login(manual: Boolean) = LoginOutcome.Success
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome = error("unused")
        override fun logout() {}
        override fun leave() {}
        override fun switchTo(username: String) = false
        override fun forget(username: String) {}
    }
}
