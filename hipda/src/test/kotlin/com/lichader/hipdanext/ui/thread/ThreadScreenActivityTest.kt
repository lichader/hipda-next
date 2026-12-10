package com.lichader.hipdanext.ui.thread

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The thread screen against a forum that serves a real, scrubbed thread page. */
@RunWith(AndroidJUnit4::class)
class ThreadScreenActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val server = MockWebServer()
    private lateinit var forumServer: String
    private var imageHost: String? = null
    private val asked = java.util.concurrent.CopyOnWriteArrayList<String>()

    /** The real page: the thread's only one, of 12 posts. */
    private val real = File("../forum/src/test/resources/fixtures/thread/thread-real.html").readText()

    /** The page the forum serves for each page number asked for. */
    private var pages: (Int) -> String = { real }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("viewthread.php") || request.path.orEmpty().contains("gotopost.php")) {
                    asked += request.path.orEmpty()
                    val page = Regex("page=(\\d+)").find(request.path.orEmpty())?.groupValues?.get(1)?.toInt() ?: 1
                    // The fixture is stored as UTF-8; the forum sends GBK, as the page says. Its pictures come from
                    // this server too, so no test asks the forum's image server for them.
                    val html = pages(page).replace(HiUtils.ImageHost, base)
                    MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
                        .setBody(Buffer().write(html.toByteArray(Charset.forName("GBK"))))
                } else {
                    MockResponse().setResponseCode(404)
                }
        }
        server.start()
        forumServer = settings.forumServer
        imageHost = settings.imageHost
        settings.forumServer = base
        // Avatars too.
        settings.imageHost = base
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        settings.imageHost = imageHost
        server.shutdown()
    }

    /** The test server's address, in place of the forum's. */
    private val base get() = server.url("/").toString().trimEnd('/')

    @Test
    fun theThreadShowsAndGoesIntoTheHistory() {
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).use {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("主题 1").fetchSemanticsNodes().isNotEmpty() }
            // The page is the thread's only, so its last: its 12 posts are the starter's and 11 replies.
            val deadline = System.currentTimeMillis() + 5_000
            while (entry.historyDao().seenReplies[TID] == null && System.currentTimeMillis() < deadline) Thread.sleep(50)
            assertEquals(11, entry.historyDao().seenReplies[TID])
        }
    }

    @Test
    fun aThreadOpenedFromALinkToAPostGoesIntoTheHistory() {
        // As a full-text search result opens it: the post, without its thread, which the page tells.
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, ThreadRequest("", "", pid = "74973478"))).use {
            // It opens at the post, below the title.
            compose.waitUntil(10_000) { compose.waitForIdle(); entry.historyDao().seenReplies[TID] != null }
            assertEquals(listOf("gotopost.php?pid=74973478"), asked.map { it.substringAfterLast('/') })
            assertEquals(11, entry.historyDao().seenReplies[TID])
        }
    }

    @Test
    fun theThreadOpensWhereTheReaderLeftItAndKeepsTheirPlace() {
        val history = entry.historyDao()
        history.saveHistoryInBackground(TID, "2", "主题 1", "", "", "")
        history.saveReadFloorInBackground(TID, 7).get(5, TimeUnit.SECONDS)
        val pageSize = settings.maxPostsInPage
        settings.maxPostsInPage = 5
        try {
            ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).use { scenario ->
                compose.waitUntil(10_000) { compose.onAllNodesWithText("#7").fetchSemanticsNodes().isNotEmpty() }
                assertEquals("floor 7 is on page 2 of 5 posts, and only it is asked for", listOf("page=2"), asked.map { it.substringAfter("&") })
                compose.onNodeWithText("#7").assertIsDisplayed()
                // Leaving the screen keeps the place.
                history.saveReadFloorInBackground(TID, 0).get(5, TimeUnit.SECONDS)
                scenario.moveToState(Lifecycle.State.CREATED)
            }
            val floor = history.getReadFloorInBackground(TID).get(5, TimeUnit.SECONDS)
            assertTrue("the floor at the top of the screen, $floor", floor in 1..7)
        } finally {
            settings.maxPostsInPage = pageSize
        }
    }

    /**
     * The real page as page [n] of three of 12 posts each: with the forum's page links, and with its posts' IDs and
     * floors moved to that page.
     */
    private fun pageOfThree(n: Int): String {
        val links = (1..3).joinToString("") { if (it == n) "<strong>$it</strong>" else "<a href=\"viewthread.php?tid=$LONG_TID&amp;page=$it\">$it</a>" }
        return real
            .replaceFirst("<div class=\"forumcontrol\">", "<div class=\"forumcontrol\"><div class=\"pages\">$links</div>")
            .replace(Regex("7497(\\d{4})")) { "${n}497${it.groupValues[1]}" }
            .replace(Regex("<em>(\\d+)</em><sup>#")) { "<em>${it.groupValues[1].toInt() + (n - 1) * 12}</em><sup>#" }
    }

    private fun askedPages() = asked.map { Regex("page=(\\d+)").find(it)?.groupValues?.get(1) }

    /** Waits for what the forum was asked to settle, then returns it. */
    private fun settledPages(): List<String?> {
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        return askedPages()
    }

    @Test
    fun theNextPageLoadsOnceAsTheReaderComesNearItAndOnlyWhileTheThreadShows() {
        pages = { pageOfThree(it) }
        val pageSize = settings.maxPostsInPage
        try {
            ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, LONG_TID, "", 0, "", false)).use { scenario ->
                compose.waitUntil(10_000) { compose.onAllNodesWithText("#1").fetchSemanticsNodes().isNotEmpty() }
                assertEquals("only the first page while the reader is at its start", listOf("1"), settledPages())

                // The end of page 1: page 2 loads after it, once.
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
                compose.waitUntil(10_000) { compose.onAllNodesWithText("第 2 页").fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
                assertEquals(listOf("1", "2"), settledPages())

                // Away from the screen, the reader at the end of page 2 loads nothing; back on it, page 3 loads. A
                // paused screen takes no touches, so the view model hears where the reader is as the list tells it.
                scenario.moveToState(Lifecycle.State.STARTED)
                scenario.onActivity { ViewModelProvider(it)[ThreadScreenViewModel::class.java].reading(24, 24) }
                Thread.sleep(300)
                scenario.onActivity {}
                assertEquals(listOf("1", "2"), askedPages())
                scenario.moveToState(Lifecycle.State.RESUMED)
                compose.waitUntil(10_000) { askedPages().size == 3 }
                assertEquals(listOf("1", "2", "3"), settledPages())

                // Page 3 is the thread's last: the replies seen go into the history. The test runs on the main thread,
                // which takes in the page and saves the history, so the main thread runs while the test waits, however
                // long the page takes.
                compose.waitUntil(10_000) {
                    compose.waitForIdle()
                    entry.historyDao().seenReplies[LONG_TID] == 35
                }
            }
        } finally {
            settings.maxPostsInPage = pageSize
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top

    private fun scrollToRow(index: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
        compose.waitForIdle()
    }

    /** Opens thread [TID], and waits until its first post shows. */
    private fun openThread(block: (ActivityScenario<ThreadScreenActivity>) -> Unit) {
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).use { scenario ->
            compose.waitUntil(10_000) { compose.onAllNodesWithText("#2").fetchSemanticsNodes().isNotEmpty() }
            block(scenario)
        }
    }

    private fun seenFloor(scenario: ActivityScenario<ThreadScreenActivity>): Int? {
        var seen: Int? = null
        scenario.onActivity { seen = ViewModelProvider(it)[ThreadScreenViewModel::class.java].state.value.seenFloor }
        return seen
    }

    /**
     * The rows are the title, then one post each for floors 1 to 12 (the posts are tall, so only some are on screen at
     * a time): the divider after floor 4 is the sixth row, and floor 5 the seventh.
     */
    private fun assertDividerBetweenFloors4And5() {
        scrollToRow(5)
        compose.onNodeWithText("以下未读").assertIsDisplayed()
        assertTrue("before floor 5", top("以下未读") < top("#5"))
        scrollToRow(4)
        compose.onNodeWithText("#4").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun reopeningAThreadMarksWhereTheUnreadPostsStart() {
        TestSetup.useForum(base)
        entry.historyDao().saveHistoryInBackground(TID, "2", "主题 1", "", "", "")
        entry.historyDao().saveReadFloorInBackground(TID, 2, 4).get(5, TimeUnit.SECONDS)
        openThread { scenario ->
            compose.waitUntil(10_000) { compose.waitForIdle(); seenFloor(scenario) != null }
            assertDividerBetweenFloors4And5()
            assertEquals("one page, no more requests", 1, asked.size)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theFirstTimeAThreadOpensNothingIsMarked() {
        TestSetup.useForum(base)
        openThread { scenario ->
            compose.waitForIdle()
            for (row in listOf(2, 5, 8, 12)) {
                scrollToRow(row)
                assertEquals(0, compose.onAllNodesWithText("以下未读").fetchSemanticsNodes().size)
            }
            assertEquals(null, seenFloor(scenario))
            assertEquals(1, asked.size)
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun nothingIsMarkedWhenNothingFollowsTheFurthestFloor() {
        TestSetup.useForum(base)
        entry.historyDao().saveHistoryInBackground(TID, "2", "主题 1", "", "", "")
        entry.historyDao().saveReadFloorInBackground(TID, 2, 12).get(5, TimeUnit.SECONDS)
        openThread { scenario ->
            compose.waitUntil(10_000) { compose.waitForIdle(); seenFloor(scenario) != null }
            for (row in listOf(2, 5, 8, 12)) {
                scrollToRow(row)
                assertEquals(0, compose.onAllNodesWithText("以下未读").fetchSemanticsNodes().size)
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theMarkStaysWhereItWasWhileTheReaderScrollsOn() {
        TestSetup.useForum(base)
        entry.historyDao().saveHistoryInBackground(TID, "2", "主题 1", "", "", "")
        entry.historyDao().saveReadFloorInBackground(TID, 2, 4).get(5, TimeUnit.SECONDS)
        openThread { scenario ->
            compose.waitUntil(10_000) { compose.waitForIdle(); seenFloor(scenario) != null }
            scrollToRow(12)
            assertEquals("the saved floor, not how far the reader is now", 4, seenFloor(scenario))
            assertDividerBetweenFloors4And5()
            assertEquals(1, asked.size)
        }
    }

    /** Opens thread [LONG_TID] (pages of 12 posts, read as 10 a page, which puts every floor asked for on the page its number gives) as the history left it, and returns the pages asked for once it shows [floor]. */
    private fun pagesAskedOpeningAt(readFloor: Int?, seenFloor: Int?, floor: Int): List<String?> {
        TestSetup.useForum(base)
        pages = { pageOfThree(it) }
        val history = entry.historyDao()
        if (seenFloor != null) {
            history.saveHistoryInBackground(LONG_TID, "2", "主题 1", "", "", "")
            history.saveReadFloorInBackground(LONG_TID, readFloor ?: 1, seenFloor).get(5, TimeUnit.SECONDS)
        }
        val pageSize = settings.maxPostsInPage
        settings.maxPostsInPage = 10
        try {
            ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, LONG_TID, "", 0, "", false)).use {
                waitForFloor(floor)
                return settledPages()
            }
        } finally {
            settings.maxPostsInPage = pageSize
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aThreadReadBeforeTheDividerOpensAtTheDividerWithOnePage() {
        // No saved top floor, the furthest floor is 14 (page 2).
        assertEquals(listOf("2"), pagesAskedOpeningAt(readFloor = null, seenFloor = 14, floor = 14))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aSavedFloorFarAboveTheDividerOpensAtTheDividerWithOnePage() {
        assertEquals(listOf("3"), pagesAskedOpeningAt(readFloor = 2, seenFloor = 26, floor = 26))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aSavedFloorNearTheDividerStillOpensThere() {
        assertEquals(listOf("2"), pagesAskedOpeningAt(readFloor = 14, seenFloor = 20, floor = 14))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aThreadWithoutHistoryOpensAtItsFirstPage() {
        assertEquals(listOf("1"), pagesAskedOpeningAt(readFloor = null, seenFloor = null, floor = 2))
    }

    private fun openLongThreadAt(page: Int, block: () -> Unit) {
        TestSetup.useForum(base)
        pages = { pageOfThree(it) }
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, LONG_TID, "", page, 0, null)).use {
            compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText("#${(page - 1) * 12 + 2}").fetchSemanticsNodes().isNotEmpty() }
            block()
        }
    }

    private fun waitForFloor(floor: Int) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText("#$floor").fetchSemanticsNodes().isNotEmpty() }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun earliestScrollsToTheFirstFloorWithoutARequestWhenPageOneIsLoaded() {
        openLongThreadAt(1) {
            // Read on into page 2, which loads after page 1.
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(12)
            compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText("第 2 页").fetchSemanticsNodes().isNotEmpty() }
            // A step down and back up, so the buttons are shown.
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(16)
            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(15)
            compose.waitForIdle()
            assertEquals(0, compose.onAllNodesWithText("#1").fetchSemanticsNodes().size)
            val before = asked.size

            compose.onNodeWithContentDescription("跳到第一楼").performClick()
            waitForFloor(1)
            compose.onNodeWithText("#1").assertIsDisplayed()
            assertEquals("no request", before, asked.size)
            assertEquals(listOf("1", "2"), askedPages())
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun earliestFromALaterPageLoadsPageOneOnceAndShowsItsFirstFloor() {
        openLongThreadAt(3) {
            assertEquals(listOf("3"), askedPages())
            compose.onNodeWithContentDescription("跳到第一楼").performClick()
            waitForFloor(1)
            compose.onNodeWithText("#1").assertIsDisplayed()
            assertEquals(listOf("3", "1"), settledPages())
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun latestIsUnchanged() {
        openLongThreadAt(1) {
            compose.onNodeWithContentDescription("跳到最新回复").performClick()
            waitForFloor(36)
            assertEquals(listOf("1", "3"), settledPages())
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theJumpSheetsEarliestAndLatestWork() {
        openLongThreadAt(3) {
            compose.onNodeWithContentDescription("第 3 页，第 25 楼，跳转").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText("最早").fetchSemanticsNodes().size == 2 }
            compose.onAllNodesWithText("最早").onLast().performClick()
            waitForFloor(1)
            assertEquals(listOf("3", "1"), settledPages())

            compose.onNodeWithContentDescription("第 1 页，第 1 楼，跳转").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText("最新").fetchSemanticsNodes().size == 2 }
            compose.onAllNodesWithText("最新").onLast().performClick()
            waitForFloor(36)
            assertEquals(listOf("3", "1", "3"), settledPages())
        }
    }

    private companion object {
        const val TID = "3478387"

        /** Another thread, of three pages, so the history of [TID] plays no part. */
        const val LONG_TID = "3478388"
    }
}
