package com.lichader.hipdanext.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.SearchBean
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.data.favorites.SavedChange
import com.lichader.hipdanext.data.lists.SimpleListRepository
import com.lichader.hipdanext.data.lists.SimpleListResult
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.SavedThreads
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import com.lichader.hipdanext.ui.SimpleListViewModel.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException

// Robolectric, because SearchBean uses TextUtils.
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SimpleListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeSimpleListRepository()
    private val favorites = FakeFavorites()
    private val events = mutableListOf<Event>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.createViewModel(type: Int = SimpleListTypes.TYPE_MYREPLY): SimpleListViewModel {
        val viewModel = SimpleListViewModel(repository, favorites, ForumErrorFormatter { true })
        viewModel.init(type)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return viewModel
    }

    private fun SimpleListViewModel.tids() = state.value.items.map { it.tid }

    @Test
    fun pagesAppendUntilTheLastPage() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1", "2"), 2 to listOf("3"))
        repository.maxPage = 2
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()
        assertTrue(viewModel.loadMore())
        advanceUntilIdle()

        assertEquals(listOf("1", "2", "3"), viewModel.tids())
        assertFalse(viewModel.loadMore())
        assertEquals(listOf(Event.Loaded(empty = false), Event.Loaded(empty = false)), events)
    }

    @Test
    fun aThreadThatMovedOnToTheNextPageShowsOnce() = runTest(dispatcher) {
        // A thread saved meanwhile pushed "2" from the end of page 1 to the start of page 2.
        repository.pages = mapOf(1 to listOf("1", "2"), 2 to listOf("2", "3"))
        repository.maxPage = 2
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)

        viewModel.start()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("1", "2", "3"), viewModel.tids())
    }

    @Test
    fun repliesInTheSameThreadAreAllKept() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"), 2 to listOf("1"))
        repository.pids = mapOf(1 to "11", 2 to "12")
        repository.maxPage = 2
        val viewModel = createViewModel(SimpleListTypes.TYPE_MYREPLY)

        viewModel.start()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf("11", "12"), viewModel.state.value.items.map { it.pid })
    }

    @Test
    fun theListIsCompleteOnceItsLastPageIsLoaded() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1", "2"), 2 to listOf("3"))
        repository.maxPage = 2
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)

        viewModel.start()
        advanceUntilIdle()
        assertFalse(viewModel.state.value.complete)
        viewModel.loadMore()
        advanceUntilIdle()
        assertTrue(viewModel.state.value.complete)
        favorites.changes.tryEmit(SavedChange(SavedThreads.FAVORITES, "2", added = false))
        advanceUntilIdle()
        assertTrue("a row taken off keeps it whole", viewModel.state.value.complete)
    }

    @Test
    fun aPageWhoseThreadsKeywordsAllLeftOutDoesNotEndTheList() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"), 3 to listOf("3"))
        repository.leftOut = setOf(2)
        repository.maxPage = 3
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH)

        viewModel.start()
        advanceUntilIdle()
        assertTrue(viewModel.loadMore())
        advanceUntilIdle()
        assertFalse(viewModel.state.value.complete)
        assertTrue(viewModel.loadMore())
        advanceUntilIdle()

        assertEquals(listOf("1", "3"), viewModel.tids())
        assertTrue(viewModel.state.value.complete)
    }

    @Test
    fun anEmptyFirstPageEmptiesTheList() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.pages = emptyMap()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(emptyList<String>(), viewModel.tids())
        assertEquals(Event.Loaded(empty = true), events.last())
    }

    @Test
    fun aFailedPageKeepsTheListAndIsAskedForAgain() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"), 2 to listOf("2"))
        repository.maxPage = 2
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = ForumException.Network(UnknownHostException())
        viewModel.loadMore()
        advanceUntilIdle()
        repository.error = null
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 2), repository.requested.map { it.second })
        assertEquals(Event.Failed("请检查网络连接."), events[1])
        assertEquals(listOf("1", "2"), viewModel.tids())
    }

    @Test
    fun anExpiredSessionEmptiesTheList() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = ForumException.NotLoggedIn()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(SimpleListViewModel.UiState(error = "请重新登录"), viewModel.state.value)
        assertEquals(Event.NotLoggedIn, events.last())
    }

    @Test
    fun aFailureIsInTheStateUntilTheNextLoadStarts() = runTest(dispatcher) {
        repository.error = ForumException.Network(UnknownHostException())
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH_USER_THREADS)
        viewModel.setSearch(SearchBean().apply { uid = "100002" })
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(SimpleListViewModel.UiState(error = "请检查网络连接."), viewModel.state.value)

        repository.error = null
        repository.pages = mapOf(1 to listOf("1"))
        viewModel.refresh()
        assertEquals(SimpleListViewModel.UiState(loading = true), viewModel.state.value)
        advanceUntilIdle()
        assertEquals(listOf("1"), viewModel.tids())
        assertEquals(null, viewModel.state.value.error)
    }

    @Test
    fun aUserWithoutThreadsIsACompleteEmptyListNotAFailure() = runTest(dispatcher) {
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH_USER_THREADS)
        viewModel.setSearch(SearchBean().apply { uid = "100002" })
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(SimpleListViewModel.UiState(complete = true), viewModel.state.value)
        assertEquals(listOf(Event.Loaded(empty = true)), events)
    }

    @Test
    fun newPostsUseTheSearchOfTheFirstPage() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"), 2 to listOf("2"))
        repository.maxPage = 2
        repository.searchId = "257"
        val viewModel = createViewModel(SimpleListTypes.TYPE_NEW_POSTS)

        viewModel.start()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf(Triple(SimpleListTypes.TYPE_NEW_POSTS, 1, null), Triple(SimpleListTypes.TYPE_NEW_POSTS, 2, "257")),
            repository.requested.map { Triple(it.first, it.second, it.third) })
    }

    @Test
    fun refreshingNewPostsStartsANewSearch() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"), 2 to listOf("2"))
        repository.maxPage = 2
        repository.searchId = "257"
        val viewModel = createViewModel(SimpleListTypes.TYPE_NEW_POSTS)
        viewModel.start()
        advanceUntilIdle()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf<String?>(null, null), repository.requested.map { it.third })
    }

    @Test
    fun switchingFromFavoritesToAttentionReloads() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)
        viewModel.start()
        advanceUntilIdle()

        viewModel.switchType(SimpleListTypes.TYPE_ATTENTION)
        viewModel.init(SimpleListTypes.TYPE_FAVORITES)
        advanceUntilIdle()

        assertEquals(SimpleListTypes.TYPE_ATTENTION, viewModel.type)
        assertEquals(SimpleListTypes.TYPE_ATTENTION, repository.requested.last().first)
    }

    @Test
    fun aRemovedFavoriteLeavesTheList() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1", "2"))
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)
        viewModel.start()
        advanceUntilIdle()

        favorites.changes.tryEmit(SavedChange(SavedThreads.FAVORITES, "1", added = false))
        advanceUntilIdle()
        assertEquals(listOf("2"), viewModel.tids())

        // A thread that isn't there, and the other list's change, change nothing and ask for nothing.
        favorites.changes.tryEmit(SavedChange(SavedThreads.FAVORITES, "9", added = false))
        favorites.changes.tryEmit(SavedChange(SavedThreads.ATTENTION, "2", added = false))
        advanceUntilIdle()
        assertEquals(listOf("2"), viewModel.tids())
        assertEquals(1, repository.requested.size)
    }

    @Test
    fun anAddedFavoriteLoadsPageOneOnceWhenTheListIsNextStarted() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1", "2"))
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)
        viewModel.start()
        advanceUntilIdle()

        favorites.changes.tryEmit(SavedChange(SavedThreads.FAVORITES, "3", added = true))
        advanceUntilIdle()
        assertEquals("no request on its own", 1, repository.requested.size)
        assertTrue(viewModel.reloadNeeded.first())

        repository.pages = mapOf(1 to listOf("3", "1", "2"))
        viewModel.start()
        advanceUntilIdle()
        assertEquals(listOf("3", "1", "2"), viewModel.tids())
        assertEquals(2, repository.requested.size)
        assertFalse(viewModel.reloadNeeded.first())

        viewModel.start()
        advanceUntilIdle()
        assertEquals("loaded once", 2, repository.requested.size)
    }

    @Test
    fun anAddedFavoriteAlreadyInTheListOrInTheOtherListDoesNotMakeItStale() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        val viewModel = createViewModel(SimpleListTypes.TYPE_FAVORITES)
        viewModel.start()
        advanceUntilIdle()

        favorites.changes.tryEmit(SavedChange(SavedThreads.FAVORITES, "1", added = true))
        favorites.changes.tryEmit(SavedChange(SavedThreads.ATTENTION, "5", added = true))
        advanceUntilIdle()
        viewModel.start()
        advanceUntilIdle()

        assertEquals(1, repository.requested.size)
    }

    @Test
    fun aSearchIsPassedOnAndKeptAcrossRefreshes() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH)
        val search = SearchBean().apply { query = "Android" }

        viewModel.setSearch(search)
        search.query = "changed afterwards"
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.clear()
        assertEquals(emptyList<String>(), viewModel.tids())
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("Android", "Android"), repository.searches)
        assertEquals("Android", viewModel.search?.query)
    }

    @Test
    fun anEmptySearchTooSoonCountsDownAndIsSentAgainOnlyWhenAsked() = runTest(dispatcher) {
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH)
        viewModel.setSearch(SearchBean().apply { query = "折叠屏" })
        repository.searchWait = 3

        viewModel.refresh()
        runCurrent()
        assertEquals(3, viewModel.state.value.searchWait)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, viewModel.state.value.searchWait)
        advanceUntilIdle()
        assertEquals(0, viewModel.state.value.searchWait)
        assertEquals("no search is sent on its own", 1, repository.searches.size)

        repository.searchWait = 0
        repository.pages = mapOf(1 to listOf("1"))
        viewModel.refresh()
        assertEquals("a new search hides the wait", null, viewModel.state.value.searchWait)
        advanceUntilIdle()
        assertEquals(listOf("1"), viewModel.tids())
        assertEquals(null, viewModel.state.value.searchWait)
    }

    @Test
    fun aNewSearchStopsTheCountdown() = runTest(dispatcher) {
        val viewModel = createViewModel(SimpleListTypes.TYPE_SEARCH)
        viewModel.setSearch(SearchBean().apply { query = "折叠屏" })
        repository.searchWait = 10
        viewModel.refresh()
        runCurrent()

        repository.searchWait = 0
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(null, viewModel.state.value.searchWait)
    }

    private class FakeFavorites : FavoritesRepository {
        override val changes = MutableSharedFlow<SavedChange>(extraBufferCapacity = 16)
        override fun isSaved(list: SavedThreads, tid: String?) = false
        override suspend fun add(list: SavedThreads, tid: String) = ""
        override suspend fun remove(list: SavedThreads, tid: String) = ""
        override suspend fun delete(list: SavedThreads, tids: List<String>) = Unit
    }

    private fun SimpleListViewModel.newTids() = state.value.items.filter { it.isNew }.map { it.tid }

    @Test
    fun markingAllReadClearsTheNewMarksWithoutARequest() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1", "2", "3"))
        repository.new = setOf("1", "3")
        val viewModel = createViewModel(SimpleListTypes.TYPE_THREAD_NOTIFY)
        viewModel.start()
        advanceUntilIdle()
        assertEquals(listOf("1", "3"), viewModel.newTids())

        viewModel.markAllRead(reload = false)
        advanceUntilIdle()

        assertEquals(listOf("1", "2", "3"), viewModel.tids())
        assertEquals(emptyList<String>(), viewModel.newTids())
        assertEquals(1, repository.requested.size)
    }

    @Test
    fun markingAllReadWithNewOnesSinceLoadsOnceAndShowsThemRead() = runTest(dispatcher) {
        repository.pages = mapOf(1 to listOf("1"))
        repository.new = setOf("1")
        val viewModel = createViewModel(SimpleListTypes.TYPE_THREAD_NOTIFY)
        viewModel.start()
        advanceUntilIdle()
        repository.pages = mapOf(1 to listOf("4", "1"))
        repository.new = setOf("4", "1")

        viewModel.markAllRead(reload = true)
        advanceUntilIdle()

        assertEquals(listOf("4", "1"), viewModel.tids())
        assertEquals(emptyList<String>(), viewModel.newTids())
        assertEquals(2, repository.requested.size)
        // A later load shows what the forum says again.
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("4", "1"), viewModel.newTids())
    }

    private class FakeSimpleListRepository : SimpleListRepository {
        var pages = emptyMap<Int, List<String>>()
        var maxPage = 1
        /** Pages that had threads, all left out by the user's keywords. */
        var leftOut = emptySet<Int>()
        var searchId: String? = null
        var error: Exception? = null
        var searchWait = 0
        /** The items the forum marks new. */
        var new = emptySet<String>()
        /** Each page's items' post ID, if they have one. */
        var pids = emptyMap<Int, String>()
        val requested = mutableListOf<Triple<Int, Int, String?>>()
        val searches = mutableListOf<String?>()

        override suspend fun page(type: Int, page: Int, searchId: String?, search: SearchBean?): SimpleListResult {
            requested += Triple(type, page, searchId)
            searches += search?.query
            error?.let { throw it }
            val items = pages[page].orEmpty().map { ListItem(tid = it, pid = pids[page], isNew = it in new) }
            return SimpleListResult(items, maxPage, this.searchId, forumEmpty = items.isEmpty() && page !in leftOut, searchWait = searchWait)
        }
    }
}
