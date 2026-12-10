package com.lichader.hipdanext.data.lists

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.SearchBean
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.data.history.FakeHistoryRepository
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.ListPage
import com.lichader.hipdanext.forum.lists.ListsApi
import com.lichader.hipdanext.forum.lists.SavedThreads
import com.lichader.hipdanext.forum.lists.SearchQuery
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.ui.SimpleListTypes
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
class DefaultSimpleListRepositoryTest {

    private val entry = SingletonEntryPoint.get()
    private val notiHelper = entry.notiHelper()
    private val favorites = entry.favoritesCache()
    private val account = FakeAccount()
    private val api = FakeListsApi()
    private val keywords = DefaultBlockedKeywords(ApplicationProvider.getApplicationContext(), entry.settings())
    private val history = FakeHistoryRepository()
    private val repository = DefaultSimpleListRepository(
        ApplicationProvider.getApplicationContext(), api, account, notiHelper, favorites, keywords, history,
    )

    @Before
    fun setUp() {
        notiHelper.holdFetchNotify()
        favorites.clear()
    }

    @Test
    fun savedThreadsFillTheFavoritesCache() = runBlocking {
        api.items = listOf(ListItem(tid = "11"), ListItem(tid = "12"))

        repository.page(SimpleListTypes.TYPE_FAVORITES, 1, null)
        assertTrue(favorites.contains(SavedThreads.FAVORITES, "11"))
        assertFalse(favorites.contains(SavedThreads.ATTENTION, "11"))

        repository.page(SimpleListTypes.TYPE_ATTENTION, 1, null)
        assertTrue(favorites.contains(SavedThreads.ATTENTION, "12"))
        assertEquals(listOf(SavedThreads.FAVORITES, SavedThreads.ATTENTION), api.savedLists)
    }

    @Test
    fun savedThreadsReplyCountsGoToTheHistory() = runBlocking {
        api.items = listOf(ListItem(tid = "11", replies = 30), ListItem(tid = "12"))

        repository.page(SimpleListTypes.TYPE_FAVORITES, 1, null)
        api.items = listOf(ListItem(tid = "13", replies = 4))
        repository.page(SimpleListTypes.TYPE_ATTENTION, 1, null)
        repository.page(SimpleListTypes.TYPE_MYPOST, 1, null)

        assertEquals(listOf(mapOf("11" to 30), mapOf("13" to 4)), history.savedReplies)
    }

    @Test
    fun readingMessagesAndNoticesClearsTheirCounts() = runBlocking {
        api.items = listOf(ListItem(uid = "200001"))
        notiHelper.currentNotification.smsCount = 2
        notiHelper.currentNotification.threadCount = 3

        repository.page(SimpleListTypes.TYPE_SMS, 1, null)
        assertEquals(0, notiHelper.currentNotification.smsCount)
        assertEquals(3, notiHelper.currentNotification.threadCount)

        repository.page(SimpleListTypes.TYPE_THREAD_NOTIFY, 1, null)
        assertEquals(0, notiHelper.currentNotification.threadCount)
    }

    @Test
    fun newPostsAndSearchResultsLeaveOutTitlesWithABlockedKeyword() = runBlocking {
        keywords.add("代购")
        api.items = listOf(ListItem(tid = "1", title = "代购 AirPods"), ListItem(tid = "2", title = "求助"))

        assertEquals(listOf("2"), repository.page(SimpleListTypes.TYPE_NEW_POSTS, 1, null).items.map { it.tid })
        assertEquals(listOf("2"), repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, SearchBean()).items.map { it.tid })
        assertEquals("the user's own threads keep them", listOf("1", "2"), repository.page(SimpleListTypes.TYPE_MYPOST, 1, null).items.map { it.tid })
    }

    @Test
    fun aPageWhoseItemsWereAllLeftOutIsNotTheForumsEmptyPage() = runBlocking {
        keywords.add("代购")
        api.items = listOf(ListItem(tid = "1", title = "代购"))

        val result = repository.page(SimpleListTypes.TYPE_NEW_POSTS, 1, null)
        assertEquals(emptyList<ListItem>(), result.items)
        assertFalse(result.forumEmpty)

        api.items = emptyList()
        assertTrue(repository.page(SimpleListTypes.TYPE_NEW_POSTS, 1, null).forumEmpty)
    }

    @Test
    fun newPostsPassTheirSearchOn() = runBlocking {
        api.items = listOf(ListItem(tid = "1"))
        api.searchId = "257"

        val result = repository.page(SimpleListTypes.TYPE_NEW_POSTS, 2, "257")

        assertEquals("257" to 2, api.lastNewPosts)
        assertEquals("257", result.searchId)
    }

    @Test
    fun aPageFetchedAcrossAnAccountChangeIsDropped() {
        api.items = listOf(ListItem(tid = "11"))
        api.duringRequest = { account.generation.value++ }

        assertThrows(AccountChangedException::class.java) { runBlocking { repository.page(SimpleListTypes.TYPE_FAVORITES, 1, null) } }
        assertFalse(favorites.contains(SavedThreads.FAVORITES, "11"))
    }

    @Test
    fun searchesPassTheirTermsAndUserThreadsTheirUid() = runBlocking {
        val search = SearchBean().apply { query = "Android"; author = "user_1"; forum = "6"; isFulltext = true; uid = "200001" }

        repository.page(SimpleListTypes.TYPE_SEARCH, 2, null, search)
        repository.page(SimpleListTypes.TYPE_SEARCH_USER_THREADS, 2, "274", search)

        assertEquals(listOf(SearchQuery("Android", "user_1", "6", fullText = true)), api.searches)
        assertEquals(listOf(Triple("200001", "274", 2)), api.userThreads)
    }

    @Test
    fun anEmptySearchSoonAfterAnotherSaysHowLongToWait() = runBlocking {
        var now = 1_000_000L
        repository.clock = { now }
        val search = SearchBean().apply { query = "折叠屏" }
        api.items = listOf(ListItem(tid = "1"))
        assertEquals(0, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)

        now += 17_000
        api.items = emptyList()
        assertEquals("8 of 25 seconds left", 8, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)

        now += 2_500
        assertEquals("counted from the search just before, rounded up", 23, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)

        now += 25_000
        assertEquals("long enough after: nothing found", 0, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)

        // New posts search too; their following pages and the user's own lists don't.
        now += 60_000
        repository.page(SimpleListTypes.TYPE_NEW_POSTS, 1, null)
        now += 5_000
        assertEquals(20, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)
        now += 60_000
        repository.page(SimpleListTypes.TYPE_NEW_POSTS, 2, "257")
        repository.page(SimpleListTypes.TYPE_MYPOST, 1, null)
        now += 5_000
        assertEquals(0, repository.page(SimpleListTypes.TYPE_SEARCH, 1, null, search).searchWait)
        assertEquals("only a search's first page", 0, repository.page(SimpleListTypes.TYPE_SEARCH, 2, null, search).searchWait)
    }

    private class FakeListsApi : ListsApi {
        var items = emptyList<ListItem>()
        var searchId: String? = null
        var duringRequest: () -> Unit = {}
        val savedLists = mutableListOf<SavedThreads>()
        var lastNewPosts: Pair<String?, Int>? = null

        private fun page(): ListPage {
            duringRequest()
            return ListPage(items, 1, searchId, PageHeader("100001", "test_user", 0))
        }

        override suspend fun myReplies(page: Int) = page()
        override suspend fun myThreads(page: Int) = page()
        override suspend fun messages() = page()
        override suspend fun newMessages() = page()
        override suspend fun notices() = page()
        override suspend fun newPosts(searchId: String?, page: Int) = page().also { lastNewPosts = searchId to page }
        override suspend fun savedThreads(list: SavedThreads, page: Int) = page().also { savedLists += list }
        override suspend fun search(query: SearchQuery, page: Int) = page().also { searches += query }
        override suspend fun userThreads(uid: String, searchId: String?, page: Int) = page().also { userThreads += Triple(uid, searchId, page) }
        val searches = mutableListOf<SearchQuery>()
        val userThreads = mutableListOf<Triple<String, String?, Int>>()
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
