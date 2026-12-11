package com.lichader.hipdanext.ui.thread

import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.site.NetworkCache
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.thread.PollVotes
import com.lichader.hipdanext.data.thread.ReadingPosition
import com.lichader.hipdanext.data.thread.ReadingPositions
import com.lichader.hipdanext.data.thread.SavedThreadPage
import com.lichader.hipdanext.data.thread.ThreadDrafts
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.thread.Poll
import com.lichader.hipdanext.forum.thread.PollOption
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.forum.thread.Warnings
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.PageLoad
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.ScrollTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ThreadScreenViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeThreadRepository()
    private val updates = ThreadUpdates()
    private val positions = FakeReadingPositions()
    private val drafts = FakeThreadDrafts()
    private val networkCache = FakeNetworkCache()
    private val blacklist = FakeBlacklist()
    private val pollVotes = FakePollVotes()

    /** Whether the phone has a network. */
    private var connected = true

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** A view model whose screen is in front of the reader, unless [showing] says otherwise. */
    private fun viewModel(showing: Boolean = true) =
        ThreadScreenViewModel(repository, ForumErrorFormatter { connected }, updates, positions, drafts, blacklist, networkCache, pollVotes).also { it.showing(showing) }

    private val ThreadScreenViewModel.pages get() = state.value.pages.map { it.page }
    private val ThreadScreenViewModel.pids get() = state.value.posts.map { it.pid }

    private fun page(n: Int, authorId: String? = null) = "page 100 $n $authorId"

    @Test
    fun aThreadOpensAtItsFirstPage() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(1, state.page)
        assertEquals(3, state.lastPage)
        assertEquals(listOf("1-1", "1-2"), state.posts.map { it.pid })
        assertEquals("the page's title replaces the list's", "主题 100", state.title)
        assertEquals(ScrollTarget.Top, state.scrollTo)
        assertEquals(listOf("page 100 1 null"), repository.calls)
    }

    @Test
    fun aLinkToAPostWithoutItsThreadOpensThatPostOnce() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("", "", page = 1, atLastPost = false, pid = "2-1")
        advanceUntilIdle()
        assertEquals("the thread its page tells", "100", vm.state.value.tid)
        assertEquals(listOf("2-1", "2-2"), vm.pids)
        assertEquals(ScrollTarget.Post("2-1"), vm.state.value.scrollTo)

        // Recreated, the screen asks again for what it was opened for: nothing more is loaded.
        vm.open("", "", page = 1, atLastPost = false, pid = "2-1")
        advanceUntilIdle()
        assertEquals(listOf("post 2-1"), repository.calls)
    }

    @Test
    fun aThreadOpensWhereTheReaderLeftItWithOneRequest() = runTest(dispatcher) {
        positions.floors["100"] = 5
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals(3, vm.state.value.page)
        assertEquals(ScrollTarget.Floor(5), vm.state.value.scrollTo)
        assertEquals("the floor's page, and no other", listOf("page 100 3 null"), repository.calls)
    }

    private suspend fun TestScope.openedAt(left: Int?, seen: Int?): ThreadScreenViewModel {
        left?.let { positions.floors["100"] = it }
        seen?.let { positions.seen["100"] = it }
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun withoutASavedFloorAThreadWithAFurthestFloorOpensAtTheDivider() = runTest(dispatcher) {
        val vm = openedAt(left = null, seen = 5)
        assertEquals(ScrollTarget.Floor(5), vm.state.value.scrollTo)
        assertEquals("the divider's page, and no other", listOf("page 100 3 null"), repository.calls)
    }

    @Test
    fun aSavedFloorNearTheDividerStillWins() = runTest(dispatcher) {
        val vm = openedAt(left = 3, seen = 13)
        assertEquals(ScrollTarget.Floor(3), vm.state.value.scrollTo)
        assertEquals(listOf("page 100 2 null"), repository.calls)
    }

    @Test
    fun aSavedFloorFarAboveTheDividerOpensAtTheDivider() = runTest(dispatcher) {
        val vm = openedAt(left = 3, seen = 14)
        assertEquals(ScrollTarget.Floor(14), vm.state.value.scrollTo)
        assertEquals(listOf("page 100 7 null"), repository.calls)
    }

    @Test
    fun aThreadWithNoHistoryOpensAtTheTop() = runTest(dispatcher) {
        val vm = openedAt(left = null, seen = null)
        assertEquals(ScrollTarget.Top, vm.state.value.scrollTo)
        assertEquals(listOf("page 100 1 null"), repository.calls)
    }

    @Test
    fun aPageALastPostOrAPostAskedForWinsOverWhereTheReaderLeft() = runTest(dispatcher) {
        positions.floors["100"] = 5
        val asked = listOf(
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = 2, atLastPost = false) },
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = -1, atLastPost = true) },
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = 1, atLastPost = false, pid = "1-2") },
        )
        for (open in asked) {
            val vm = viewModel()
            open(vm)
            advanceUntilIdle()
        }

        assertEquals(listOf("page 100 2 null", "last 100", "post 1-2"), repository.calls)
        assertEquals("nothing read, nothing saved", emptyList<String>(), positions.saved)
    }

    @Test
    fun whereTheReaderIsIsSavedWhenTheyLeave() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.reading(1)
        vm.reading(2)
        vm.saveReadingPosition()
        vm.saveReadingPosition()
        assertEquals("once, the last floor", listOf("100 2"), positions.saved)

        vm.goTo(2)
        advanceUntilIdle()
        vm.reading(3)
        vm.reading(9) // Not loaded.
        vm.open("200", "另一个", page = 1, atLastPost = false)
        assertEquals("opening another thread keeps this one's place", listOf("100 2", "100 3"), positions.saved)
    }

    @Test
    fun theFurthestFloorOnScreenOnlyGrowsAndIsSavedWithThePlace() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.reading(1, lastInView = 2)
        vm.goTo(2)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        vm.reading(2, lastInView = 3) // Back up: the furthest stays.
        vm.saveReadingPosition()

        assertEquals(listOf("100 2"), positions.saved)
        assertEquals(listOf("100 4"), positions.savedSeen)
    }

    @Test
    fun theFurthestFloorOfAnEarlierVisitIsReadOnceAndStaysWhileTheReaderScrolls() = runTest(dispatcher) {
        positions.seen["100"] = 3
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals(3, vm.state.value.seenFloor)

        vm.reading(1, lastInView = 6)
        vm.saveReadingPosition()
        positions.seen["100"] = 6 // What was saved just now.
        vm.goTo(2)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        assertEquals("fixed for the visit", 3, vm.state.value.seenFloor)
    }

    @Test
    fun theFurthestFloorIsReadWhicheverWayTheThreadOpens() = runTest(dispatcher) {
        positions.seen["100"] = 3
        val asked = listOf(
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = 2, atLastPost = false) },
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = -1, atLastPost = true) },
            { vm: ThreadScreenViewModel -> vm.open("100", "标题", page = 1, atLastPost = false, pid = "1-2") },
            { vm: ThreadScreenViewModel -> vm.open("", "", page = 1, atLastPost = false, pid = "1-2") }, // A link without its thread.
        )
        for (open in asked) {
            val vm = viewModel()
            open(vm)
            advanceUntilIdle()
            assertEquals(3, vm.state.value.seenFloor)
        }
    }

    @Test
    fun aThreadNotOpenedBeforeHasNoFurthestFloor() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertNull(vm.state.value.seenFloor)
    }

    @Test
    fun anyLoadedPostIsWhereTheReaderIs() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()
        vm.loadPrevious()
        advanceUntilIdle()

        vm.reading(4, lastInView = 6)
        assertEquals("the top post's page is the page shown", 2, vm.state.value.page)
        vm.saveReadingPosition()
        assertEquals(listOf("100 4"), positions.saved)
    }

    @Test
    fun onlyTheAuthorsPostsDontMoveTheSavedPlace() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.toggleAuthorOnly()
        advanceUntilIdle()
        vm.reading(2)
        vm.saveReadingPosition()

        assertEquals(emptyList<String>(), positions.saved)
    }

    @Test
    fun aLongPressOpensTheLastPageAtItsLastPost() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = -1, atLastPost = true)
        advanceUntilIdle()

        assertEquals(3, vm.state.value.page)
        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)
        vm.scrolled()
        assertNull(vm.state.value.scrollTo)
    }

    @Test
    fun pagesOutsideTheThreadAreNotAskedFor() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.goTo(0)
        vm.goTo(4)
        vm.goTo(2)
        advanceUntilIdle()

        assertEquals(listOf("page 100 1 null", "page 100 2 null"), repository.calls)
        assertEquals(2, vm.state.value.page)
    }

    @Test
    fun aRotationDoesNotLoadAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals(1, repository.calls.size)
    }

    @Test
    fun onlyTheStartersPostsThenEveryonesAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        vm.toggleAuthorOnly()
        advanceUntilIdle()
        assertEquals("200001", vm.state.value.authorOnly)
        assertEquals(1, vm.state.value.page)

        vm.toggleAuthorOnly()
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        assertEquals(listOf("page 100 2 null", "author 100", "page 100 1 200001", "page 100 1 null"), repository.calls)
    }

    @Test
    fun onlyAnotherAuthorsPostsWithOneRequestThenEveryonesAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        vm.showOnly("300", "mosquito")
        advanceUntilIdle()
        assertEquals("300", vm.state.value.authorOnly)
        assertEquals("mosquito", vm.state.value.authorOnlyName)
        assertEquals(1, vm.state.value.page)

        vm.showOnly("300", "mosquito") // Already shown: nothing more is asked.
        advanceUntilIdle()
        // The same switch as 只看楼主 shows everyone's again.
        vm.toggleAuthorOnly()
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        assertEquals(listOf("page 100 2 null", "page 100 1 300", "page 100 1 null"), repository.calls)

        vm.toggleAuthorOnly()
        advanceUntilIdle()
        assertEquals("200001", vm.state.value.authorOnly)
        assertNull("只看楼主 names no one", vm.state.value.authorOnlyName)
    }

    @Test
    fun whoseThePagesAreChangesOnlyOnceTheirPageIsIn() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()

        // Failed, everyone's posts stay, and say so.
        repository.error = ForumException.Parse("x")
        vm.toggleAuthorOnly()
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        vm.showOnly("300", "mosquito")
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        assertNull(vm.state.value.authorOnlyName)

        repository.error = null
        vm.showOnly("300", "mosquito")
        advanceUntilIdle()
        assertEquals("300", vm.state.value.authorOnly)

        // Failed, the author's posts stay, and say so.
        repository.error = ForumException.Parse("x")
        vm.toggleAuthorOnly()
        advanceUntilIdle()
        vm.openLatest()
        advanceUntilIdle()
        vm.goToFloor(5)
        advanceUntilIdle()
        assertEquals("300", vm.state.value.authorOnly)
        assertEquals("mosquito", vm.state.value.authorOnlyName)

        repository.error = null
        vm.goToFloor(5)
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        assertEquals("page 100 3 null", repository.calls.last())
    }

    @Test
    fun aJumpToAPageOnItsWayBringsTheLatestTargetIntoView() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        vm.goTo(3)
        runCurrent()
        vm.goToLatest() // The same page, still on its way.
        runCurrent()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)
        assertEquals("one request for the page", listOf("page 100 1 null", "page 100 3 null"), repository.calls)
    }

    @Test
    fun aPageBeforeTheLoadedOnesThatIsntThereFailsAndIsNotAskedAgainByItself() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()

        // Posts were deleted meanwhile: the forum answers page 2 with its last page, now page 1.
        repository.lastPage = 1
        vm.loadPrevious()
        advanceUntilIdle()
        assertTrue(vm.state.value.previous is PageLoad.Failed)

        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals(listOf("page 100 3 null", "page 100 2 null"), repository.calls)
    }

    @Test
    fun aLinkToAPostWithoutItsThreadIsAskedAgainOnRetry() = runTest(dispatcher) {
        repository.error = ForumException.Parse("x")
        val vm = viewModel()
        vm.open("", "", page = 1, atLastPost = false, pid = "2-1")
        advanceUntilIdle()
        assertEquals("页面加载失败", vm.state.value.error)

        repository.error = null
        vm.refresh()
        advanceUntilIdle()
        assertEquals(listOf("post 2-1", "post 2-1"), repository.calls)
        assertEquals("100", vm.state.value.tid)
        assertEquals(ScrollTarget.Post("2-1"), vm.state.value.scrollTo)
    }

    @Test
    fun blockingAnAuthorPutsThemOnTheBlacklistAndCanBeTakenBack() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        val notices = mutableListOf<ThreadScreenViewModel.Notice>()
        val collecting = launch { vm.notices.collect { notices += it } }

        vm.block("user_1")
        advanceUntilIdle()
        assertEquals(setOf("user_1"), vm.state.value.blocked)
        assertEquals(listOf(ThreadScreenViewModel.Notice.Blocked("user_1")), notices)

        vm.unblock("user_1")
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.state.value.blocked)
        assertEquals("one request each, and no page loads again", listOf("add user_1", "remove user_1"), blacklist.calls)
        assertEquals(listOf("page 100 1 null"), repository.calls)
        assertEquals("taking it back says nothing more", 1, notices.size)
        collecting.cancel()
    }

    @Test
    fun aFailedBlockIsAMessageAndBlocksNoOne() = runTest(dispatcher) {
        blacklist.error = ForumException.Server("不能屏蔽")
        val vm = viewModel()
        val notices = mutableListOf<ThreadScreenViewModel.Notice>()
        val collecting = launch { vm.notices.collect { notices += it } }
        vm.block("user_1")
        advanceUntilIdle()
        assertEquals(emptySet<String>(), vm.state.value.blocked)
        assertTrue(notices.single() is ThreadScreenViewModel.Notice.Message)
        collecting.cancel()
    }

    @Test
    fun aThreadOpensWithTheBlacklist() = runTest(dispatcher) {
        blacklist.usernames += "user_1"
        val vm = viewModel() // Shows before the thread opens, as the screen does.
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals(setOf("user_1"), vm.state.value.blocked)
    }

    @Test
    fun theBlacklistIsReadAgainWhenTheScreenShows() = runTest(dispatcher) {
        val vm = viewModel()
        blacklist.usernames += "user_1" // Changed on another screen.
        assertEquals(emptySet<String>(), vm.state.value.blocked)
        vm.showing(false)
        vm.showing(true)
        assertEquals(setOf("user_1"), vm.state.value.blocked)
        assertEquals(emptyList<String>(), blacklist.calls)

        blacklist.foldPosts = false // Set on the blacklist page.
        vm.showing(false)
        vm.showing(true)
        assertEquals(false, vm.state.value.foldBlocked)
    }

    @Test
    fun openedAtAPostOnlyThatPostsPageLoads() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false, pid = "2-1")
        advanceUntilIdle()
        assertEquals(listOf("post 2-1"), repository.calls)
        assertEquals(2, vm.state.value.page)
        assertEquals(ScrollTarget.Post("2-1"), vm.state.value.scrollTo)
    }

    @Test
    fun aPostOnThePageScrollsAndAnotherLoadsItsPage() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.openPost("1-2", "100")
        assertEquals(ScrollTarget.Post("1-2"), vm.state.value.scrollTo)
        assertEquals(1, repository.calls.size)

        vm.openPost("2-1", "100")
        advanceUntilIdle()
        assertEquals(2, vm.state.value.page)
        assertEquals(ScrollTarget.Post("2-1"), vm.state.value.scrollTo)
        assertEquals("post 2-1", repository.calls.last())
    }

    @Test
    fun aQuotedFloorThatIsLoadedShowsWithoutARequest() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.peek("1-1", "100", from = "1-2")
        advanceUntilIdle()
        val peek = vm.state.value.peek!!
        assertEquals("1-1", peek.post?.pid)
        assertEquals(1, peek.page)
        assertEquals("the post and the quote it was tapped in", "1-2" to "1-1", peek.from to peek.fromQuote)
        assertEquals("nothing more is asked", listOf("page 100 1 null"), repository.calls)
        assertNull("the reader isn't moved", vm.state.value.scrollTo)
    }

    @Test
    fun aQuotedFloorThatIsNotLoadedMakesOnePageRequest() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.peek("3-1", "100", from = "1-2")
        assertTrue(vm.state.value.peek!!.loading)
        vm.peek("3-1", "100", from = "1-2") // A second tap while it loads.
        advanceUntilIdle()
        assertEquals("3-1", vm.state.value.peek?.post?.pid)
        assertEquals(3, vm.state.value.peek?.page)
        assertEquals("only the page that holds it, once", listOf("page 100 1 null", "post 3-1"), repository.calls)
        assertEquals("the loaded pages stay", listOf(1), vm.pages)
        assertNull(vm.state.value.scrollTo)

        // Further up, to a post on the page just loaded: no request, and the quote first tapped stays marked.
        vm.peek("3-2", "100")
        advanceUntilIdle()
        assertEquals("3-2", vm.state.value.peek?.post?.pid)
        assertEquals("1-2" to "3-1", vm.state.value.peek!!.from to vm.state.value.peek!!.fromQuote)
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun closingAQuotedFloorLeavesTheReaderWhereTheyWere() = runTest(dispatcher) {
        val vm = viewModel(showing = false) // No page loads beside, so only the quoted floor could change the state.
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()
        vm.reading(4)
        val before = vm.state.value

        vm.peek("1-1", "100", from = "2-2")
        advanceUntilIdle()
        vm.closePeek()
        assertEquals("the same pages, page and place", before, vm.state.value)
    }

    @Test
    fun aQuotedFloorStillLoadingIsDroppedWhenClosed() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        repository.gate = CompletableDeferred()

        vm.peek("3-1", "100", from = "1-2")
        runCurrent()
        vm.closePeek()
        repository.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.peek)
        assertEquals(listOf(1), vm.pages)
    }

    @Test
    fun jumpingToALoadedQuotedFloorScrollsToIt() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.peek("1-1", "100", from = "1-2")
        vm.jumpToPeek()
        assertNull(vm.state.value.peek)
        assertEquals(ScrollTarget.Post("1-1"), vm.state.value.scrollTo)
        assertEquals(1, repository.calls.size)
    }

    @Test
    fun jumpingToAQuotedFloorOnAnotherPageShowsItsPageWithoutAskingAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()

        vm.peek("1-2", "100", from = "3-1")
        advanceUntilIdle()
        vm.jumpToPeek()
        advanceUntilIdle()
        assertNull(vm.state.value.peek)
        assertEquals(listOf(1), vm.pages)
        assertEquals(1, vm.state.value.page)
        assertEquals(ScrollTarget.Post("1-2"), vm.state.value.scrollTo)
        assertEquals("the page loaded for the quote is used", listOf("page 100 3 null", "post 1-2"), repository.calls)
    }

    @Test
    fun aQuotedFloorThatFailsLoadsAgainOnlyWhenAsked() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        repository.error = ForumException.Timeout(java.io.IOException())

        vm.peek("2-1", "100", from = "1-1")
        advanceUntilIdle()
        assertEquals("请求超时", vm.state.value.peek?.error)
        assertEquals(2, repository.calls.size)

        repository.error = null
        vm.retryPeek()
        advanceUntilIdle()
        assertEquals("2-1", vm.state.value.peek?.post?.pid)
        assertEquals(3, repository.calls.size)
    }

    @Test
    fun aQuotedFloorNoLongerOnItsPageSaysSo() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        repository.pages[2] = listOf("2-2" to 4)

        vm.peek("2-1", "100", from = "1-1")
        advanceUntilIdle()
        val peek = vm.state.value.peek!!
        assertTrue(peek.missing)
        vm.retryPeek()
        advanceUntilIdle()
        assertEquals("asking again won't help", 2, repository.calls.size)
    }

    @Test
    fun theLastPageTellsTheListTheReplyCount() = runTest(dispatcher) {
        val announced = mutableListOf<Int>()
        val vm = viewModel()
        val collector = launch { updates.events.collect { announced += it.replyCount } }
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()
        collector.cancel()

        assertEquals("the last floor is 3-2's, floor 6: 5 replies", listOf(5), announced)
    }

    @Test
    fun failuresAndAnEndedSession() = runTest(dispatcher) {
        val vm = viewModel()
        repository.error = ForumException.Parse("bad page")
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals("页面加载失败", vm.state.value.error)

        repository.error = ForumException.NotLoggedIn()
        vm.refresh()
        advanceUntilIdle()
        assertTrue(vm.state.value.loggedOut)
    }

    @Test
    fun warningsAreShownAndClosed() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.showWarnings("300")
        advanceUntilIdle()
        assertEquals(ThreadScreenViewModel.WarningsText("警告", "一次\n\n\n说明"), vm.state.value.warnings)
        vm.closeWarnings()
        assertNull(vm.state.value.warnings)
    }

    @Test
    fun warningsOfTheThreadShownBeforeDontShowOverTheNextOne() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        vm.showWarnings("300")
        runCurrent()

        // Beside the thread list, another thread opens meanwhile.
        vm.open("200", "另一个", page = 2, atLastPost = false)
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.state.value.warnings)
    }

    @Test
    fun theNextPageLoadsTwoThirdsOfTheWayThroughTheLastPage() = runTest(dispatcher) {
        repository.perPage = 6
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.reading(1, lastInView = 4)
        advanceUntilIdle()
        assertEquals("four of six posts is not yet two-thirds", listOf(page(1)), repository.calls)

        vm.reading(2, lastInView = 5)
        advanceUntilIdle()
        assertEquals(listOf(page(1), page(2)), repository.calls)
        assertEquals(listOf(1, 2), vm.pages)
        assertEquals((1..12).toList(), vm.state.value.posts.map { it.floor })
        assertEquals("the reader is still on page 1", 1, vm.state.value.page)
        assertNull("and stays where they are", vm.state.value.scrollTo)
        assertEquals(PageLoad.Idle, vm.state.value.next)
    }

    @Test
    fun notMoreThanOnePageAheadOfTheReader() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.reading(1, lastInView = 2)
        advanceUntilIdle()

        // From page 1 the reader sees the end of page 2, which is loaded: page 3 waits for them to be on page 2.
        vm.reading(1, lastInView = 4)
        advanceUntilIdle()
        assertEquals(listOf(page(1), page(2)), repository.calls)

        vm.reading(3, lastInView = 4)
        advanceUntilIdle()
        assertEquals(listOf(page(1), page(2), page(3)), repository.calls)

        // Page 3 is the thread's last.
        vm.reading(5, lastInView = 6)
        advanceUntilIdle()
        assertEquals(3, repository.calls.size)
        assertEquals(listOf(1, 2, 3), vm.pages)
    }

    @Test
    fun thePageBeforeLoadsWhenTheReaderScrollsUpToTheTop() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals(listOf(page(3), page(2)), repository.calls)
        assertEquals(listOf("2-1", "2-2", "3-1", "3-2"), vm.pids)
        assertEquals("the reader is still on page 3", 3, vm.state.value.page)
        assertNull("and stays where they are", vm.state.value.scrollTo)

        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals("not two pages behind the reader", 2, repository.calls.size)

        vm.reading(3)
        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), vm.pages)

        vm.reading(1)
        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals("page 1 is the first", 3, repository.calls.size)
    }

    @Test
    fun aPostTheLoadedPagesShowAlreadyIsNotAddedAgain() = runTest(dispatcher) {
        // A post deleted meanwhile moved 3-1 to page 2.
        repository.pages[2] = listOf("2-2" to 3, "3-1" to 4)
        val vm = viewModel()
        vm.open("100", "标题", page = 3, atLastPost = false)
        advanceUntilIdle()
        vm.loadPrevious()
        advanceUntilIdle()

        assertEquals(listOf("2-2", "3-1", "3-2"), vm.pids)
    }

    @Test
    fun aPageIsAskedForOnceAtATime() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate

        repeat(3) {
            vm.reading(3, lastInView = 4)
            vm.loadPrevious()
            vm.refresh()
            runCurrent()
        }
        assertEquals("each page once while it loads", listOf(page(2), page(3), page(1), page(2)), repository.calls)
        assertEquals(PageLoad.Loading, vm.state.value.next)
        assertEquals(PageLoad.Loading, vm.state.value.previous)

        gate.complete(Unit)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        vm.reading(5, lastInView = 6)
        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals("and never once loaded", 4, repository.calls.size)
        assertEquals(listOf(1, 2, 3), vm.pages)
    }

    @Test
    fun aPageLoadedOrLoadingIsNotAskedForAgain() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        vm.reading(1, lastInView = 2)
        runCurrent()

        vm.goTo(1)
        assertEquals("a loaded page comes into view", ScrollTarget.Page(1), vm.state.value.scrollTo)
        vm.scrolled()
        vm.goTo(2)
        vm.goTo(2)
        runCurrent()
        assertEquals(listOf(page(1), page(2)), repository.calls)
        assertNull("a loading page comes into view once it is in", vm.state.value.scrollTo)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(ScrollTarget.Page(2), vm.state.value.scrollTo)
        assertEquals(listOf(1, 2), vm.pages)
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun aFailedPageLoadsAgainOnlyWhenTheReaderAsks() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        repository.failing += listOf(1, 3)

        vm.reading(3, lastInView = 4)
        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals(PageLoad.Failed("页面加载失败"), vm.state.value.next)
        assertEquals(PageLoad.Failed("页面加载失败"), vm.state.value.previous)
        assertNull("the rows say so, not a message", vm.state.value.error)

        vm.reading(4, lastInView = 4)
        vm.reading(3, lastInView = 4)
        vm.loadPrevious()
        vm.showing(false)
        vm.showing(true)
        advanceUntilIdle()
        assertEquals("not by itself", listOf(page(2), page(3), page(1)), repository.calls)

        repository.failing.clear()
        vm.retryNext()
        vm.retryPrevious()
        advanceUntilIdle()
        assertEquals(listOf(page(2), page(3), page(1), page(3), page(1)), repository.calls)
        assertEquals(listOf(1, 2, 3), vm.pages)
        assertEquals(PageLoad.Idle, vm.state.value.next)
        assertEquals(PageLoad.Idle, vm.state.value.previous)
    }

    @Test
    fun nothingLoadsBesideTheLoadedPagesWhileTheScreenIsAway() = runTest(dispatcher) {
        val vm = viewModel(showing = false)
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        vm.loadPrevious()
        advanceUntilIdle()
        assertEquals(listOf(page(2)), repository.calls)

        vm.showing(true)
        advanceUntilIdle()
        assertEquals("the reader is near the next page when the screen is back", listOf(page(2), page(3)), repository.calls)
    }

    @Test
    fun jumpsReplaceTheLoadedPages() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.reading(1, lastInView = 2)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), vm.pages)

        vm.goTo(3)
        advanceUntilIdle()
        assertEquals(listOf(3), vm.pages)
        assertEquals(ScrollTarget.Top, vm.state.value.scrollTo)

        vm.openPost("1-1", "100")
        advanceUntilIdle()
        assertEquals(listOf(1), vm.pages)

        vm.toggleAuthorOnly()
        advanceUntilIdle()
        // 只看楼主 pages go on as the reader scrolls too.
        vm.reading(1, lastInView = 2)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), vm.pages)
        assertEquals(page(2, "200001"), repository.calls.last())

        vm.openLatest()
        advanceUntilIdle()
        assertEquals(listOf(3), vm.pages)
        assertNull(vm.state.value.authorOnly)
        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)
    }

    @Test
    fun aJumpLeavesWhatWasLoadingBesideThePages() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        vm.reading(3, lastInView = 4)
        runCurrent()

        vm.toggleAuthorOnly()
        runCurrent()
        vm.refresh()
        vm.reading(3, lastInView = 4)
        runCurrent()
        assertEquals(
            "the pages on their way out are not loaded again",
            listOf(page(2), page(3), "author 100", page(1, "200001")),
            repository.calls,
        )

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(1), vm.pages)
        assertEquals(listOf("1-1", "1-2"), vm.pids)
        assertEquals(PageLoad.Idle, vm.state.value.next)
    }

    @Test
    fun refreshLoadsTheLastLoadedPageAgainInPlace() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        advanceUntilIdle()
        vm.scrolled()
        vm.reading(3)

        repository.pages[3] = listOf("3-1" to 5, "3-2" to 6, "3-3" to 7)
        vm.refresh()
        advanceUntilIdle()
        assertEquals(page(3), repository.calls.last())
        assertEquals("a new reply at the end", listOf("2-1", "2-2", "3-1", "3-2", "3-3"), vm.pids)
        assertEquals("the reader stays where they are", 2, vm.state.value.page)
        assertNull(vm.state.value.scrollTo)
    }

    /** The thread opened at its last page, 3, which holds floor 5 alone, as at [time]. */
    @Test
    fun withoutANetworkASavedPageOpensWithoutAsking() = runTest(dispatcher) {
        repository.saved[3] = 500
        positions.floors["100"] = 5
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals(emptyList<String>(), repository.calls)
        assertEquals(listOf("3-1", "3-2"), vm.pids)
        assertEquals(ScrollTarget.Floor(5), vm.state.value.scrollTo)
        assertEquals("loaded when it was saved", 500L, vm.state.value.offline)
        assertEquals("its last page says when it was saved", ThreadScreenViewModel.Check(500, 0), vm.state.value.checked)
        assertNull(vm.state.value.down)
    }

    @Test
    fun withoutANetworkAPageNeverSavedSaysSoWithoutAsking() = runTest(dispatcher) {
        repository.saved[1] = 500
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 2, atLastPost = false)
        advanceUntilIdle()

        assertEquals(emptyList<String>(), repository.calls)
        assertTrue(vm.state.value.posts.isEmpty())
        assertEquals(ForumErrorFormatter.NO_NETWORK, vm.state.value.down)

        // 重试 still without a network asks nothing either.
        vm.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<String>(), repository.calls)
        assertEquals(ForumErrorFormatter.NO_NETWORK, vm.state.value.down)
    }

    @Test
    fun withoutANetworkTheLastPostAndALinkedPostOpenFromTheDevice() = runTest(dispatcher) {
        repository.saved[1] = 500
        repository.saved[2] = 600
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 0, atLastPost = true)
        advanceUntilIdle()
        assertEquals("the latest page kept", listOf(2), vm.pages)
        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)

        vm.openPost("1-2", "100")
        advanceUntilIdle()
        assertEquals(listOf(1), vm.pages)
        assertEquals(ScrollTarget.Post("1-2"), vm.state.value.scrollTo)
        assertEquals(500L, vm.state.value.offline)
        assertEquals(emptyList<String>(), repository.calls)
    }

    @Test
    fun withoutANetworkThePageAfterComesFromTheDeviceOrSaysThereIsNone() = runTest(dispatcher) {
        repository.saved[1] = 600
        repository.saved[2] = 500
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()

        vm.reading(1, lastInView = 2)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), vm.pages)
        assertEquals("the older of the two", 500L, vm.state.value.offline)

        vm.reading(3, lastInView = 4)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), vm.pages)
        assertEquals(PageLoad.Failed("没有网络"), vm.state.value.next)
        assertEquals(emptyList<String>(), repository.calls)
    }

    @Test
    fun withoutANetworkAJumpToAPageNeverSavedLeavesThePagesShown() = runTest(dispatcher) {
        repository.saved[1] = 500
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.goTo(3)
        advanceUntilIdle()
        assertEquals(listOf(1), vm.pages)
        assertEquals("没有网络", vm.state.value.error)
        assertEquals(500L, vm.state.value.offline)
        assertEquals(emptyList<String>(), repository.calls)
    }

    @Test
    fun whenTheNetworkGoesAReloadOrACheckAsksNothingAndSaysWhenThePagesLoaded() = runTest(dispatcher) {
        val vm = openedAtTheEnd(time = 1_000)
        connected = false
        vm.clock = { 2_000 }

        vm.refresh()
        advanceUntilIdle()
        assertEquals(1_000L, vm.state.value.offline)
        assertFalse(vm.state.value.loading)

        vm.checkNew()
        advanceUntilIdle()
        assertEquals(ThreadScreenViewModel.Check(2_000, 0, failed = true, offline = true), vm.state.value.checked)
        assertFalse(vm.state.value.checking)
        assertEquals("only the first page", listOf("last 100"), repository.calls)
    }

    @Test
    fun withTheNetworkBackRetryLoadsThePageTheReaderIsOnInPlace() = runTest(dispatcher) {
        repository.saved[1] = 500
        repository.saved[2] = 500
        connected = false
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.scrolled()
        vm.reading(1, lastInView = 2)
        advanceUntilIdle()
        vm.reading(3, lastInView = 4)
        advanceUntilIdle()

        connected = true
        vm.refresh()
        advanceUntilIdle()
        assertEquals("one request, for the page the reader is on", listOf(page(2)), repository.calls)
        assertEquals(listOf(2), vm.pages)
        assertEquals(ScrollTarget.Floor(3), vm.state.value.scrollTo)
        assertNull(vm.state.value.offline)
    }

    private suspend fun TestScope.openedAtTheEnd(time: Long = 1_000): ThreadScreenViewModel {
        repository.pages[3] = listOf("3-1" to 5)
        val vm = viewModel()
        vm.clock = { time }
        vm.open("100", "标题", page = 0, atLastPost = true)
        advanceUntilIdle()
        vm.scrolled()
        vm.reading(5)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun atTheEndNothingIsAskedOfTheForumWithoutATap() = runTest(dispatcher) {
        val vm = openedAtTheEnd()
        assertTrue(vm.state.value.atEnd)
        assertEquals(ThreadScreenViewModel.Check(1_000, 0), vm.state.value.checked)

        vm.showing(false)
        vm.showing(true)
        vm.reading(5)
        advanceTimeBy(60 * 60 * 1000L)
        advanceUntilIdle()
        assertEquals("no polling and no check by itself", listOf("last 100"), repository.calls)
    }

    @Test
    fun checkingForNewRepliesLoadsTheLastPageOnceAndAddsWhatIsNew() = runTest(dispatcher) {
        val vm = openedAtTheEnd()
        repository.pages[3] = listOf("3-1" to 5, "3-2" to 6)
        vm.clock = { 2_000 }

        vm.checkNew()
        assertTrue(vm.state.value.checking)
        vm.checkNew() // A second tap while the first is on its way.
        advanceUntilIdle()
        assertEquals("one request for one check", listOf("last 100", page(3)), repository.calls)
        assertEquals(listOf("3-1", "3-2"), vm.pids)
        assertEquals(ThreadScreenViewModel.Check(2_000, 1), vm.state.value.checked)
        assertFalse(vm.state.value.checking)
        assertFalse("the reader isn't moved", vm.state.value.loading)
        assertNull(vm.state.value.scrollTo)

        vm.clock = { 3_000 }
        vm.checkNew()
        advanceUntilIdle()
        // Page 3 is full now, so the next check asks for the page after it; the forum has none yet.
        assertEquals(listOf("last 100", page(3), page(4)), repository.calls)
        assertEquals(listOf(3), vm.pages)
        assertEquals("nothing new", ThreadScreenViewModel.Check(3_000, 0), vm.state.value.checked)
    }

    @Test
    fun aFullLastPageIsCheckedByThePageAfterIt() = runTest(dispatcher) {
        val vm = viewModel()
        vm.clock = { 1_000 }
        vm.open("100", "标题", page = 0, atLastPost = true)
        advanceUntilIdle()
        vm.scrolled()

        // Floors 5 and 6 fill page 3: no new page yet, and the forum answers with page 3.
        vm.checkNew()
        advanceUntilIdle()
        assertEquals(listOf("last 100", page(4)), repository.calls)
        assertEquals(listOf(3), vm.pages)
        assertTrue(vm.state.value.atEnd)
        assertEquals(ThreadScreenViewModel.Check(1_000, 0), vm.state.value.checked)

        repository.lastPage = 4
        vm.checkNew()
        advanceUntilIdle()
        assertEquals(listOf("last 100", page(4), page(4)), repository.calls)
        assertEquals(listOf(3, 4), vm.pages)
        assertEquals(listOf("3-1", "3-2", "4-1", "4-2"), vm.pids)
        assertEquals(ThreadScreenViewModel.Check(1_000, 2), vm.state.value.checked)
    }

    @Test
    fun aCheckByThePageAfterAFullOneStaysAtTheEndOfTheThread() = runTest(dispatcher) {
        val vm = viewModel()
        vm.clock = { 1_000 }
        vm.open("100", "标题", page = 0, atLastPost = true)
        advanceUntilIdle()
        vm.scrolled()

        repository.error = ForumException.Http(502, "Bad Gateway")
        vm.checkNew()
        assertTrue(vm.state.value.checking)
        assertTrue("no loading row in its place", vm.state.value.atEnd)
        advanceUntilIdle()
        assertFalse(vm.state.value.checking)
        assertEquals(PageLoad.Idle, vm.state.value.next)
        assertEquals(ThreadScreenViewModel.Check(1_000, 0, failed = true), vm.state.value.checked)
        assertEquals("no retry by itself", listOf("last 100", page(4)), repository.calls)
    }

    @Test
    fun beforeTheEndThereIsNothingToCheck() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertFalse(vm.state.value.atEnd)
        vm.checkNew()
        advanceUntilIdle()
        assertEquals(listOf(page(1)), repository.calls)
    }

    @Test
    fun aFailedCheckSaysWhyAndWaitsForTheNextTap() = runTest(dispatcher) {
        val vm = openedAtTheEnd()
        repository.error = ForumException.Http(502, "Bad Gateway")
        vm.clock = { 2_000 }
        vm.checkNew()
        advanceUntilIdle()
        assertEquals(listOf("last 100", page(3)), repository.calls)
        assertFalse(vm.state.value.checking)
        assertEquals("the end of the thread says so", ThreadScreenViewModel.Check(2_000, 0, failed = true), vm.state.value.checked)
        assertNull("no message besides", vm.state.value.error)
        assertEquals("the posts stay", listOf("3-1"), vm.pids)
        advanceTimeBy(60 * 60 * 1000L)
        advanceUntilIdle()
        assertEquals("no retry by itself", 2, repository.calls.size)

        repository.error = null
        vm.checkNew()
        advanceUntilIdle()
        assertEquals(3, repository.calls.size)
    }

    @Test
    fun aVoteOrAnEditLoadsItsPageAgainInPlace() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.reading(1, lastInView = 2)
        advanceUntilIdle()
        vm.scrolled()

        vm.reload(1)
        advanceUntilIdle()
        assertEquals(listOf(page(1), page(2), page(1)), repository.calls)
        assertEquals(listOf(1, 2), vm.pages)
        assertNull(vm.state.value.scrollTo)
        assertEquals(1, vm.state.value.pageOf("1-2"))
        assertEquals(2, vm.state.value.pageOf("2-1"))

        vm.reload(3)
        advanceUntilIdle()
        assertEquals("a page not loaded replaces them", listOf(3), vm.pages)
    }

    @Test
    fun aFloorLoadedOrOnALoadedPageOnlyComesIntoView() = runTest(dispatcher) {
        // Floor 2 was deleted meanwhile.
        repository.pages[1] = listOf("1-1" to 1, "1-3" to 3)
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.goToFloor(3)
        assertEquals(ScrollTarget.Floor(3), vm.state.value.scrollTo)
        vm.goToFloor(2)
        assertEquals("the last floor before it", ScrollTarget.Floor(2), vm.state.value.scrollTo)
        advanceUntilIdle()
        assertEquals(listOf(page(1)), repository.calls)
    }

    @Test
    fun aFloorNotLoadedLoadsOnlyItsPage() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.goToFloor(5)
        advanceUntilIdle()
        assertEquals("floor 5 is on page 3 of two posts each", listOf(page(1), page(3)), repository.calls)
        assertEquals(listOf(3), vm.pages)
        assertEquals(ScrollTarget.Floor(5), vm.state.value.scrollTo)

        vm.goToFloor(99)
        advanceUntilIdle()
        assertEquals("past the end, the last page, which is loaded", 2, repository.calls.size)
        assertEquals(ScrollTarget.Floor(99), vm.state.value.scrollTo)
    }

    @Test
    fun aFloorNotLoadedInAuthorOnlyShowsAmongEveryonesPosts() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        vm.toggleAuthorOnly()
        advanceUntilIdle()

        vm.goToFloor(4)
        advanceUntilIdle()
        assertNull(vm.state.value.authorOnly)
        assertEquals(page(2), repository.calls.last())
        assertEquals(ScrollTarget.Floor(4), vm.state.value.scrollTo)
    }

    @Test
    fun theLatestPostLoadsItsPageOnlyIfItIsNotLoaded() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.goToLatest()
        advanceUntilIdle()
        assertEquals(listOf(page(1), page(3)), repository.calls)
        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)
        vm.scrolled()

        vm.loadPrevious()
        advanceUntilIdle()
        vm.goToLatest()
        advanceUntilIdle()
        assertEquals("loaded, it only comes into view", listOf(page(1), page(3), page(2)), repository.calls)
        assertEquals(ScrollTarget.LastPost, vm.state.value.scrollTo)
    }

    @Test
    fun aFloorOnThePageLoadingBesideComesIntoViewOnceItIsIn() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        vm.reading(1, lastInView = 2)
        runCurrent()

        vm.goToFloor(4)
        runCurrent()
        assertEquals(listOf(page(1), page(2)), repository.calls)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(ScrollTarget.Floor(4), vm.state.value.scrollTo)
        assertEquals(listOf(1, 2), vm.pages)
    }

    /** Saved floors, on pages of two posts as in [FakeThreadRepository]. */
    /** The newest unsent reply of each thread. */
    private class FakeThreadDrafts : ThreadDrafts {
        val latest = mutableMapOf<String, Draft>()

        override suspend fun latestReply(tid: String) = latest[tid]

        override suspend fun draft(key: String) = latest.values.firstOrNull { it.key == key }
    }

    /** The votes cast in this app, by thread. */
    private class FakePollVotes : PollVotes {
        val saved = mutableMapOf<String, List<Int>>()

        override suspend fun choices(tid: String) = saved[tid].orEmpty()

        override suspend fun save(tid: String, positions: List<Int>) {
            saved[tid] = positions
        }
    }

    private val poll = Poll(
        formhash = "a1b2c3d4", multiple = true, maxAnswer = 2, voters = 3, timeLeft = null, ended = false,
        options = listOf(PollOption("11", "甲"), PollOption("12", "乙"), PollOption("13", "丙")),
    )

    @Test
    fun aVoteCastHereIsKeptByTheOptionsPlaces() = runTest(dispatcher) {
        repository.poll = poll
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals(emptyList<Int>(), vm.state.value.pollVote)
        val opening = repository.calls.toList()

        vm.voted("100", listOf("11", "13"))
        advanceUntilIdle()
        assertEquals(listOf(0, 2), vm.state.value.pollVote)
        assertEquals(mapOf("100" to listOf(0, 2)), pollVotes.saved)

        // The next time the thread opens, the choice is read from the device: no other request.
        repository.calls.clear()
        val again = viewModel()
        again.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals(listOf(0, 2), again.state.value.pollVote)
        assertEquals(opening, repository.calls)
    }

    @Test
    fun aVoteInAnotherThreadIsNotKept() = runTest(dispatcher) {
        repository.poll = poll
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        vm.voted("200", listOf("11"))
        advanceUntilIdle()
        assertEquals(emptyList<Int>(), vm.state.value.pollVote)
        assertTrue(pollVotes.saved.isEmpty())
    }

    private fun draft(mode: Int, pid: String? = null, floor: Int = 0) =
        Draft(mode, 2, "100", pid, 1, floor, "user_$floor".takeIf { pid != null }, null, "", "没写完", null, emptyList())

    @Test
    fun anUnsentReplyToAFloorIsShownWithTheThreadAndMarksThatFloor() = runTest(dispatcher) {
        drafts.latest["100"] = draft(PostHelper.MODE_REPLY_POST, pid = "1-2", floor = 2)
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals("没写完", vm.state.value.draft?.content)
        assertEquals("1-2", vm.state.value.draftPid)
        assertEquals("only the page is asked of the forum", listOf("page 100 1 null"), repository.calls)
    }

    @Test
    fun anUnsentReplyToTheThreadMarksNoFloor() = runTest(dispatcher) {
        drafts.latest["100"] = draft(PostHelper.MODE_REPLY_THREAD)
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals(PostHelper.MODE_REPLY_THREAD, vm.state.value.draft?.mode)
        assertNull(vm.state.value.draftPid)
    }

    @Test
    fun theUnsentReplyIsReadAgainWhenAsked() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertNull(vm.state.value.draft)

        drafts.latest["100"] = draft(PostHelper.MODE_QUOTE_POST, pid = "1-1", floor = 1)
        vm.loadDraft()
        advanceUntilIdle()
        assertEquals("1-1", vm.state.value.draftPid)

        // Sent: the forum took it, and its draft went.
        drafts.latest.clear()
        vm.loadDraft()
        advanceUntilIdle()
        assertNull(vm.state.value.draft)
    }

    @Test
    fun anotherThreadsUnsentReplyIsNotShown() = runTest(dispatcher) {
        drafts.latest["100"] = draft(PostHelper.MODE_REPLY_THREAD)
        val vm = viewModel()
        vm.open("200", "另一帖", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertNull(vm.state.value.draft)
    }

    @Test
    fun aForumThatCantBeOpenedSaysWhyAndRetryingAsksAgainForWhatFailed() = runTest(dispatcher) {
        repository.error = ForumException.Http(502, "Bad Gateway")
        val vm = viewModel()
        vm.open("100", "标题", page = 0, atLastPost = true)
        advanceUntilIdle()
        assertEquals("论坛服务器返回 502，通常过一会儿就好。", vm.state.value.down)
        assertEquals(listOf("last 100"), repository.calls)

        // Nothing asked by itself, however long the page shows.
        vm.showing(false)
        vm.showing(true)
        advanceTimeBy(60 * 60 * 1000L)
        advanceUntilIdle()
        assertEquals(listOf("last 100"), repository.calls)

        repository.error = null
        vm.refresh()
        advanceUntilIdle()
        assertEquals("the last page again, once", listOf("last 100", "last 100"), repository.calls)
        assertNull(vm.state.value.down)
        assertNull(vm.state.value.error)
        assertEquals(listOf(3), vm.pages)
    }

    @Test
    fun otherFailuresAreNotAForumThatIsDown() = runTest(dispatcher) {
        repository.error = ForumException.Parse("x")
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals("页面加载失败", vm.state.value.error)
        assertNull(vm.state.value.down)
    }

    @Test
    fun clearingTheNetworkCacheThenRetryingIsOneRequest() = runTest(dispatcher) {
        repository.error = ForumException.Network(java.net.ConnectException())
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()
        assertEquals("连不上论坛服务器，请检查网络连接。", vm.state.value.down)

        repository.error = null
        vm.clearCacheAndRetry()
        vm.clearCacheAndRetry() // A second tap while the first is on its way.
        advanceUntilIdle()
        assertEquals(1, networkCache.clears)
        assertEquals(listOf(page(1), page(1)), repository.calls)
        assertEquals(listOf(1), vm.pages)
        assertNull(vm.state.value.down)
    }

    private class FakeNetworkCache : NetworkCache {
        var clears = 0

        override suspend fun clear() {
            clears++
        }
    }

    private class FakeBlacklist : BlacklistRepository {
        val usernames = mutableSetOf<String>()
        val calls = mutableListOf<String>()
        var error: Exception? = null

        override fun isBlacklisted(username: String) = username in usernames

        override fun usernames(): Set<String> = usernames.toSet()

        override var foldPosts = true

        override suspend fun sync(): List<String> = throw UnsupportedOperationException()

        override suspend fun add(username: String) {
            error?.let { throw it }
            calls += "add $username"
            usernames += username
        }

        override suspend fun remove(username: String) {
            error?.let { throw it }
            calls += "remove $username"
            usernames -= username
        }
    }

    private class FakeReadingPositions : ReadingPositions {
        val floors = mutableMapOf<String, Int>()
        val saved = mutableListOf<String>()

        /** The furthest floors known and saved, as "tid floor". */
        val seen = mutableMapOf<String, Int>()
        val savedSeen = mutableListOf<String>()

        override suspend fun lastRead(tid: String) = floors[tid]?.let { ReadingPosition((it - 1) / 2 + 1, it) }

        override suspend fun furthestSeen(tid: String) = seen[tid]

        override fun save(tid: String, floor: Int, seenFloor: Int) {
            saved += "$tid $floor"
            savedSeen += "$tid $seenFloor"
        }

        override fun pageOf(floor: Int) = (floor - 1) / 2 + 1
    }

    /**
     * Thread 100 in forum 2: three pages of two posts each ([perPage]), floors 1 to 6, started by user 200001. Post
     * `n-i` is the i-th post of page n, unless [pages] says otherwise.
     */
    private class FakeThreadRepository : ThreadRepository {
        val calls = mutableListOf<String>()
        var error: Exception? = null
        var perPage = 2
        var lastPage = 3

        /** Pages whose posts (pid to floor) aren't the usual ones. */
        val pages = mutableMapOf<Int, List<Pair<String, Int>>>()

        /** Pages that fail to load. */
        val failing = mutableSetOf<Int>()

        /** While not complete, pages are on their way. */
        var gate: CompletableDeferred<Unit>? = null

        /** The poll on floor 1, if any. */
        var poll: Poll? = null

        private fun page(n: Int) = ThreadPage(
            tid = "100", fid = 2, title = "主题 100", page = n, lastPage = lastPage,
            posts = (pages[n] ?: (1..perPage).map { i -> "$n-$i" to (n - 1) * perPage + i }).map { (pid, floor) -> post(pid, floor) },
            postsPerPage = perPage, header = PageHeader(null, null, 0),
        )

        private fun post(pid: String, floor: Int) = Post(
            pid = pid, floor = floor, time = "发表于 2026-12-4 08:29", uid = "200001", author = "user_1",
            warned = false, status = null, signature = null, poll = poll.takeIf { floor == 1 }, parts = emptyList(),
        )

        override suspend fun page(tid: String, page: Int, authorId: String?): ThreadPage {
            calls += "page $tid $page $authorId"
            gate?.await()
            error?.let { throw it }
            if (page in failing) throw ForumException.Parse("bad page")
            // Past its last page, the forum gives the last one.
            return page(minOf(page, lastPage))
        }

        override suspend fun lastPage(tid: String): ThreadPage {
            calls += "last $tid"
            error?.let { throw it }
            return page(lastPage)
        }

        override suspend fun pageOfPost(pid: String, tid: String?): ThreadPage {
            calls += "post $pid"
            gate?.await()
            error?.let { throw it }
            return page(pid.substringBefore('-').toInt())
        }

        override suspend fun authorId(tid: String): String {
            calls += "author $tid"
            return "200001"
        }

        override suspend fun read(html: String, tid: String?): ThreadPage = throw UnsupportedOperationException()

        override suspend fun warnings(tid: String, uid: String): Warnings {
            gate?.await()
            return Warnings("警告", listOf("一次"), "说明")
        }

        /** Pages kept on the device, of everyone's posts, and when they were saved. */
        val saved = mutableMapOf<Int, Long>()

        override suspend fun savedPage(tid: String, page: Int, authorId: String?) =
            saved[page]?.takeIf { authorId == null }?.let { SavedThreadPage(page(page), it) }

        override suspend fun savedLastPage(tid: String) = saved.keys.maxOrNull()?.let { SavedThreadPage(page(it), saved.getValue(it)) }

        override suspend fun savedPageOfPost(pid: String, tid: String?) =
            pid.substringBefore('-').toInt().let { n -> saved[n]?.let { SavedThreadPage(page(n), it) } }
    }
}
