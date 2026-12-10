package com.lichader.hipdanext

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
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

/**
 * The navigation bar's button for the page that shows scrolls its list back to the top, and a button for another page
 * opens that page where it was left. Neither asks the forum for anything.
 */
@RunWith(AndroidJUnit4::class)
// A short phone window, so that even the shorter lists scroll.
@Config(qualifiers = "w411dp-h480dp")
class BottomBarScrollTopTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    /** The paths the screen asked the forum for, in order. */
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return when {
                    "forumdisplay.php" in path -> page("threads/forumdisplay-real.html")
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    "pm.php?filter=privatepm" in path -> page("lists/messages-real.html")
                    "notice.php" in path -> page("lists/notices-synthetic.html")
                    "search.php?srchfrom=86400" in path -> page("lists/new-posts-p1-real.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        // Pictures and avatars load from nowhere: the tests count only the forum's pages.
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
    }

    /** A fixture as the forum sends it: the files are UTF-8, the forum's pages GBK. Its pictures load from nowhere. */
    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    /**
     * What the forum was asked for, apart from later pages. A list scrolled to its end asks for its next page, when the
     * scroll and the response come is not up to the test, and a tap on the bar never does.
     */
    private fun asked() = requested.toList().filterNot { LATER_PAGE.containsMatchIn(it) }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun toggle(label: String) = compose.onNode(hasText(label, substring = true) and isToggleable())

    private fun start(): ActivityScenario<MainScreenActivity> {
        val scenario = ActivityScenario.launch(MainScreenActivity::class.java)
        compose.waitUntil(10_000) { compose.waitForIdle(); requested.any { "forumdisplay.php" in it } }
        return scenario
    }

    /** How far the visible list is scrolled: its offset in pixels. */
    private fun scrolled(): Float =
        compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun items(): Int =
        compose.onNode(hasScrollToIndexAction()).fetchSemanticsNode().config[SemanticsProperties.CollectionInfo].rowCount

    /** Scrolls to the last row, once the list has rows enough to scroll. */
    private fun scrollDown(): Float {
        compose.waitUntil(10_000) { compose.waitForIdle(); items() >= 5 }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(items() - 1)
        compose.waitUntil(10_000) { compose.waitForIdle(); scrolled() > 0f }
        return scrolled()
    }

    /** Opens [label]'s page; the first time, [loaded] is text it shows when its list has loaded. */
    private fun open(label: String, loaded: String? = null) {
        tab(label).performClick()
        if (loaded != null) waitFor(loaded)
        compose.waitForIdle()
        tab(label).assertIsSelected()
    }

    private fun waitScrolled(to: Float) = compose.waitUntil(10_000) { compose.waitForIdle(); scrolled() == to }

    /** Taps the current page's button: its list goes to the top, and the forum is asked for nothing. */
    private fun assertTopOnRetap(label: String) {
        assertTrue(scrollDown() > 0f)
        val before = asked()
        tab(label).performClick()
        waitScrolled(0f)
        assertEquals("only scrolled", before, asked())
    }

    @Test
    fun theForumsButtonScrollsTheThreadsToTheTop() {
        start().use { assertTopOnRetap("论坛") }
    }

    @Test
    fun theNewPostsButtonScrollsToTheTop() {
        start().use {
            open("新帖", "今日新帖")
            assertTopOnRetap("新帖")
        }
    }

    @Test
    fun theFavoritesButtonScrollsToTheTop() {
        start().use {
            open("收藏", "全部 · 71")
            assertTopOnRetap("收藏")
        }
    }

    @Test
    fun theMessagesButtonScrollsTheShownTabToTheTop() {
        start().use {
            open("消息", "user_1")
            assertTopOnRetap("消息")
            toggle("信息提醒").performClick()
            waitFor("回复了您的帖子")
            assertTopOnRetap("消息")
        }
    }

    @Test
    fun theForumsOpenWhereTheyWereLeft() {
        start().use {
            val where = scrollDown()
            open("新帖", "今日新帖")
            open("论坛")
            waitScrolled(where)
        }
    }

    @Test
    fun newPostsOpensWhereItWasLeft() {
        start().use {
            open("新帖", "今日新帖")
            val where = scrollDown()
            open("收藏", "全部 · 71")
            open("新帖")
            waitScrolled(where)
        }
    }

    @Test
    fun favoritesOpensWhereItWasLeft() {
        start().use {
            open("收藏", "全部 · 71")
            val where = scrollDown()
            open("论坛")
            open("收藏")
            waitScrolled(where)
        }
    }

    @Test
    fun messagesOpensWhereItWasLeftOnTheShownTab() {
        start().use {
            open("消息", "user_1")
            toggle("信息提醒").performClick()
            waitFor("回复了您的帖子")
            val where = scrollDown()
            open("论坛")
            val before = asked()
            open("消息")
            assertEquals("the messages are not shown instead", 0, compose.onAllNodesWithText("user_1", substring = true).fetchSemanticsNodes().size)
            waitScrolled(where)
            assertEquals("nothing asked again", before, asked())
        }
    }

    @Test
    fun theScrollSurvivesARecreation() {
        start().use { scenario ->
            open("收藏", "全部 · 71")
            val where = scrollDown()
            scenario.recreate()
            compose.waitUntil(10_000) { compose.waitForIdle(); scrolled() == where }
        }
    }

    private companion object {
        val LATER_PAGE = Regex("[?&]page=([2-9]|\\d{2,})")
    }
}
