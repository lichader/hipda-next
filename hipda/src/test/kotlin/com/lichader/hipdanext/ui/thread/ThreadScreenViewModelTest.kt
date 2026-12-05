package com.lichader.hipdanext.ui.thread

import com.lichader.hipdanext.data.thread.ReadingPosition
import com.lichader.hipdanext.data.thread.ReadingPositions
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.forum.thread.Warnings
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.ui.thread.ThreadScreenViewModel.ScrollTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = ThreadScreenViewModel(repository, ForumErrorFormatter { true }, updates, positions)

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
    fun aThreadOpensWhereTheReaderLeftItWithOneRequest() = runTest(dispatcher) {
        positions.floors["100"] = 5
        val vm = viewModel()
        vm.open("100", "标题", page = 1, atLastPost = false)
        advanceUntilIdle()

        assertEquals(3, vm.state.value.page)
        assertEquals(ScrollTarget.Floor(5), vm.state.value.scrollTo)
        assertEquals("the floor's page, and no other", listOf("page 100 3 null"), repository.calls)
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
        vm.reading(9) // Not on the page.
        vm.open("200", "另一个", page = 1, atLastPost = false)
        assertEquals("opening another thread keeps this one's place", listOf("100 2", "100 3"), positions.saved)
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
        assertEquals(ScrollTarget.Top, vm.state.value.scrollTo)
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
    fun theLastPageTellsTheListTheReplyCount() = runTest(dispatcher) {
        val announced = mutableListOf<Int>()
        val vm = viewModel()
        val collector = launch { updates.events.collect { announced += it.mReplyCount } }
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

    /** Saved floors, on pages of two posts as in [FakeThreadRepository]. */
    private class FakeReadingPositions : ReadingPositions {
        val floors = mutableMapOf<String, Int>()
        val saved = mutableListOf<String>()

        override suspend fun lastRead(tid: String) = floors[tid]?.let { ReadingPosition((it - 1) / 2 + 1, it) }

        override fun save(tid: String, floor: Int) {
            saved += "$tid $floor"
        }
    }

    /** Thread 100 in forum 2: three pages of two posts each, floors 1 to 6, started by user 200001. */
    private class FakeThreadRepository : ThreadRepository {
        val calls = mutableListOf<String>()
        var error: Exception? = null

        private fun page(n: Int) = ThreadPage(
            tid = "100", fid = 2, title = "主题 100", page = n, lastPage = 3,
            posts = (1..2).map { i -> post("$n-$i", floor = (n - 1) * 2 + i) },
            postsPerPage = 2, header = PageHeader(null, null, 0),
        )

        private fun post(pid: String, floor: Int) = Post(
            pid = pid, floor = floor, time = "发表于 2026-12-4 08:29", uid = "200001", author = "user_1",
            warned = false, status = null, signature = null, poll = null, parts = emptyList(),
        )

        override suspend fun page(tid: String, page: Int, authorId: String?): ThreadPage {
            calls += "page $tid $page $authorId"
            error?.let { throw it }
            return page(page)
        }

        override suspend fun lastPage(tid: String): ThreadPage {
            calls += "last $tid"
            error?.let { throw it }
            return page(3)
        }

        override suspend fun pageOfPost(pid: String, tid: String?): ThreadPage {
            calls += "post $pid"
            return page(pid.substringBefore('-').toInt())
        }

        override suspend fun authorId(tid: String): String {
            calls += "author $tid"
            return "200001"
        }

        override suspend fun read(html: String, tid: String?): ThreadPage = throw UnsupportedOperationException()

        override suspend fun warnings(tid: String, uid: String): Warnings = Warnings("警告", listOf("一次"), "说明")
    }
}
