package com.lichader.hipdanext.ui

import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.site.NetworkCache
import com.lichader.hipdanext.data.threads.ThreadListCache
import com.lichader.hipdanext.data.threads.ThreadListRepository
import com.lichader.hipdanext.data.threads.ThreadListResult
import com.lichader.hipdanext.data.threads.SavedThreads
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import com.lichader.hipdanext.ui.ThreadListViewModel.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadListViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeThreadListRepository()
    private val saved = FakeThreadListCache()
    private val networkCache = FakeNetworkCache()
    private val events = mutableListOf<Event>()
    private var connected = true

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.createViewModel(): ThreadListViewModel {
        val viewModel = ThreadListViewModel(repository, ForumErrorFormatter { connected }, saved, networkCache)
        viewModel.clock = { NOW }
        viewModel.setForum(2)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return viewModel
    }

    private fun ThreadListViewModel.tids() = state.value.threads.map { it.tid }

    @Test
    fun laterPagesAppendWithoutDuplicatesAndRefreshStartsOver() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.pages[2] = (9..20).map(Int::toString)
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals((1..20).map(Int::toString), viewModel.tids())

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals((1..10).map(Int::toString), viewModel.tids())
        assertEquals(listOf(Event.Loaded(1), Event.Loaded(2), Event.Loaded(1)), events)
        assertFalse(viewModel.isLoading)
    }

    @Test
    fun aChosenTypeIsAskedForAndTheFirstPagesTypesAreKept() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.pages[2] = (11..20).map(Int::toString)
        repository.types[1] = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"))
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()
        assertEquals("no type yet", listOf<String?>(null), repository.requestedTypes)

        viewModel.setType("9")
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(null, "9", "9"), repository.requestedTypes)
        assertEquals("later pages don't replace them", repository.types[1], viewModel.state.value.types)
    }

    @Test
    fun aTypeTheForumNoLongerOffersFallsBackToAllTypesAndIsForgotten() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.types[1] = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"))
        val viewModel = createViewModel()
        viewModel.setType("77")

        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf<String?>("77", ""), repository.requestedTypes)
        assertEquals(listOf(Event.StaleType, Event.Loaded(1)), events)
        assertEquals(10, viewModel.tids().size)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals("later loads stay on all types", listOf<String?>("77", "", ""), repository.requestedTypes)
    }

    @Test
    fun shortListsLoadFollowingPagesUpToPageSix() = runTest(dispatcher) {
        repository.pages[1] = emptyList()
        for (page in 2..7) repository.pages[page] = listOf(page.toString())
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 3, 4, 5, 6), repository.requested)
        assertEquals(Event.FirstPageEmpty, events[1])
        assertFalse(viewModel.isLoading)
    }

    @Test
    fun aShortListStopsAtThePageThatAddsNoThreads() = runTest(dispatcher) {
        // A small forum: every page past the first brings the same few threads again.
        for (page in 1..7) repository.pages[page] = (1..5).map(Int::toString)
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.requested)
        assertEquals((1..5).map(Int::toString), viewModel.tids())
        assertFalse(viewModel.isLoading)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals("the end of the list asks nothing more", listOf(1, 2), repository.requested)

        // New threads came meanwhile.
        repository.pages[1] = (1..10).map(Int::toString)
        viewModel.refresh()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals("until page 1 loads again", listOf(1, 2, 1, 2), repository.requested)
    }

    @Test
    fun anEmptyListStopsAtTheSecondPage() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf(1, 2), repository.requested)
        assertEquals(Event.FirstPageEmpty, events[1])
        assertFalse(viewModel.isLoading)
    }

    @Test
    fun aFailedPageKeepsTheListAndIsAskedForAgain() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = ForumException.Network(UnknownHostException())
        viewModel.loadMore()
        advanceUntilIdle()
        repository.error = null
        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(listOf(1, 2, 2), repository.requested)
        assertEquals(Event.Failed("请检查网络连接."), events[1])
        assertEquals(10, viewModel.tids().size)
    }

    @Test
    fun anUnparsablePageSaysSo() = runTest(dispatcher) {
        repository.error = ForumException.Parse("no rows")
        createViewModel().start()
        advanceUntilIdle()

        assertEquals(listOf(Event.Failed("页面加载失败")), events)
    }

    @Test
    fun anExpiredSessionClearsTheList() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = ForumException.NotLoggedIn()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(ThreadListViewModel.UiState(), viewModel.state.value)
        assertEquals(Event.NotLoggedIn, events.last())
    }

    @Test
    fun anUpdatedThreadShowsItsNewTitleAndReplies() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        viewModel.updateThread("3", "new title", 7)

        val thread = viewModel.state.value.threads[2]
        assertEquals("new title" to "7", thread.title to thread.replyCount)

        // A page whose title wasn't found keeps the one shown.
        viewModel.updateThread("3", null, 8)
        assertEquals("new title" to "8", viewModel.state.value.threads[2].let { it.title to it.replyCount })
    }

    @Test
    fun theListShowsWhatWasSavedWhileItsFirstPageLoads() = runTest(dispatcher) {
        saved.lists[2 to null] = listOf(summary("1"), summary("2"))
        repository.pages[1] = (1..10).map(Int::toString)
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        val viewModel = createViewModel()

        viewModel.start()
        runCurrent()
        assertEquals(listOf("1", "2"), viewModel.tids())
        assertTrue(viewModel.state.value.refreshingSaved)
        assertEquals("and the first page is asked for, once", listOf(1), repository.requested)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals((1..10).map(Int::toString), viewModel.tids())
        assertFalse(viewModel.state.value.refreshingSaved)
        assertEquals("the new first page is saved", (1..10).map(Int::toString), saved.lists[2 to null]!!.map { it.tid })
    }

    @Test
    fun aFailedLoadKeepsTheSavedRows() = runTest(dispatcher) {
        saved.lists[2 to null] = listOf(summary("1"))
        repository.error = UnknownHostException()
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        assertEquals(listOf("1"), viewModel.tids())
        assertFalse(viewModel.state.value.refreshingSaved)
        assertFalse(viewModel.isLoading)
        assertTrue(events.single() is Event.Failed)
    }

    @Test
    fun onlyAnEmptyListUsesTheSavedRowsAndOnlyTheFirstPageIsSaved() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.pages[2] = (11..20).map(Int::toString)
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals("read once, when the list was empty", 1, saved.reads)
        assertEquals(listOf(1, 1), saved.saves)
    }

    @Test
    fun aForumThatCantBeOpenedSaysWhyInPlaceOfTheListAndAsksNothingByItself() = runTest(dispatcher) {
        saved.lists[2 to null] = listOf(summary("1"))
        repository.error = ForumException.Http(502, "Bad Gateway")
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()
        assertEquals("论坛服务器返回 502，通常过一会儿就好。", viewModel.state.value.down)
        assertEquals("the page, not the saved rows", emptyList<String>(), viewModel.tids())
        assertFalse(viewModel.isLoading)
        assertEquals("no message besides the page", emptyList<Event>(), events)

        // Recreated, or scrolled: nothing is asked for until the user does.
        viewModel.start()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1), repository.requested)
    }

    @Test
    fun retryingIsOneRequest() = runTest(dispatcher) {
        repository.error = ForumException.Timeout(java.net.SocketTimeoutException())
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()
        assertEquals("论坛服务器没有及时回应，通常过一会儿就好。", viewModel.state.value.down)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals("failing again, it asks no more", listOf(1, 1), repository.requested)

        repository.error = null
        repository.pages[1] = (1..10).map(Int::toString)
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf(1, 1, 1), repository.requested)
        assertEquals(null, viewModel.state.value.down)
        assertEquals(10, viewModel.tids().size)
    }

    @Test
    fun clearingTheNetworkCacheThenRetryingIsOneRequest() = runTest(dispatcher) {
        repository.error = ForumException.Http(502, "Bad Gateway")
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = null
        repository.pages[1] = (1..10).map(Int::toString)
        viewModel.clearCacheAndRetry()
        viewModel.clearCacheAndRetry() // A second tap while the first is on its way.
        advanceUntilIdle()
        assertEquals(1, networkCache.clears)
        assertEquals(listOf(1, 1), repository.requested)
        assertEquals(null, viewModel.state.value.down)
        assertEquals(10, viewModel.tids().size)
    }

    @Test
    fun aLaterPageFailingKeepsTheListWithAMessage() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        repository.error = ForumException.Http(502, "Bad Gateway")
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(null, viewModel.state.value.down)
        assertEquals(10, viewModel.tids().size)
        assertEquals(Event.Failed("错误代码 (502)"), events.last())
    }

    @Test
    fun withoutNetworkTheSavedPageShowsWithItsTimeAndNothingIsAsked() = runTest(dispatcher) {
        saved.lists[2 to null] = listOf(summary("1"), summary("2"))
        saved.types[2 to null] = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"))
        connected = false
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(listOf("1", "2"), viewModel.tids())
        assertEquals(SAVED_AT, state.offline)
        assertEquals("the saved types show too", saved.types[2 to null], state.types)
        assertEquals(null, state.down)
        assertFalse(state.loading || state.refreshingSaved)
        assertEquals(emptyList<Int>(), repository.requested)
        assertEquals(listOf(Event.Offline), events)
    }

    @Test
    fun withoutNetworkAndNothingSavedThePageSaysSoAndNothingIsAsked() = runTest(dispatcher) {
        connected = false
        val viewModel = createViewModel()

        viewModel.start()
        advanceUntilIdle()

        assertEquals(ForumErrorFormatter.NO_NETWORK, viewModel.state.value.down)
        assertEquals(null, viewModel.state.value.offline)
        assertEquals(emptyList<Int>(), repository.requested)

        // 清除网络缓存后重试 without a network clears nothing and asks nothing either.
        viewModel.clearCacheAndRetry()
        advanceUntilIdle()
        assertEquals(0, networkCache.clears)
        assertEquals(emptyList<Int>(), repository.requested)
    }

    @Test
    fun withoutNetworkTheLoadedListStaysAndRetryingAsksOnceWhenItIsBack() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.pages[2] = (11..20).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        connected = false
        viewModel.refresh()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals((1..10).map(Int::toString), viewModel.tids())
        assertEquals("loaded when the first page came", NOW, viewModel.state.value.offline)
        assertEquals("nothing asked without a network", listOf(1), repository.requested)

        connected = true
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        viewModel.refresh()
        runCurrent()
        assertEquals("the banner gives way to the refresh indicator", null, viewModel.state.value.offline)
        assertTrue(viewModel.state.value.refreshingSaved)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(1, 1), repository.requested)
        assertFalse(viewModel.state.value.refreshingSaved)
    }

    @Test
    fun theNetworkGoingWhileAPageLoadsKeepsTheListWithTheBanner() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()
        events.clear()

        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        repository.error = ForumException.Network(UnknownHostException())
        viewModel.refresh()
        runCurrent()
        connected = false
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(10, viewModel.tids().size)
        assertEquals(NOW, viewModel.state.value.offline)
        assertEquals(null, viewModel.state.value.down)
        assertEquals(listOf(Event.Offline), events)
    }

    @Test
    fun anotherTypeWithoutNetworkShowsItsSavedPageOrSaysThereIsNone() = runTest(dispatcher) {
        repository.pages[1] = (1..10).map(Int::toString)
        repository.types[1] = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"), ThreadType("7", "汽车"))
        saved.lists[2 to "9"] = listOf(summary("90"))
        val viewModel = createViewModel()
        viewModel.start()
        advanceUntilIdle()

        connected = false
        viewModel.setType("9")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("90"), viewModel.tids())
        assertEquals(SAVED_AT, viewModel.state.value.offline)
        assertEquals("the forum's types stay", repository.types[1], viewModel.state.value.types)

        viewModel.setType("7")
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), viewModel.tids())
        assertEquals(ForumErrorFormatter.NO_NETWORK, viewModel.state.value.down)
        assertEquals(listOf(1), repository.requested)
    }

    private class FakeNetworkCache : NetworkCache {
        var clears = 0

        override suspend fun clear() {
            clears++
        }
    }

    private class FakeThreadListCache : ThreadListCache {
        val lists = mutableMapOf<Pair<Int, String?>, List<ThreadSummary>>()
        val types = mutableMapOf<Pair<Int, String?>, List<ThreadType>>()
        var reads = 0
        val saves = mutableListOf<Int>()

        override suspend fun read(forumId: Int, typeId: String?): SavedThreads? {
            reads++
            return lists[forumId to typeId]?.let { SavedThreads(it, types[forumId to typeId].orEmpty(), SAVED_AT) }
        }

        override suspend fun save(forumId: Int, typeId: String?, threads: List<ThreadSummary>, types: List<ThreadType>) {
            saves += 1
            lists[forumId to typeId] = threads
            this.types[forumId to typeId] = types
        }
    }

    private class FakeThreadListRepository : ThreadListRepository {
        val pages = mutableMapOf<Int, List<String>>()
        val requested = mutableListOf<Int>()
        val requestedTypes = mutableListOf<String?>()
        val types = mutableMapOf<Int, List<ThreadType>>()
        var error: Exception? = null
        /** Holds each answer until it completes, when set. */
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun page(forumId: Int, page: Int, typeId: String?): ThreadListResult {
            requested += page
            requestedTypes += typeId
            gate?.await()
            error?.let { throw it }
            return ThreadListResult(pages[page].orEmpty().map(::summary), learnedUid = false, types = types[page].orEmpty())
        }
    }
}

private const val NOW = 1_765_000_000_000
private const val SAVED_AT = 1_764_000_000_000

private fun summary(tid: String) = ThreadSummary(
    tid = tid, title = "T", titleColor = null, type = null, isNew = false, sticky = false, poll = false,
    author = "user_1", authorId = "200001", timeCreate = "2026-1-1", timeUpdate = null, replyCount = "0",
    viewCount = "0", lastPost = "user_1", withPictures = false, maxPage = 1,
)
