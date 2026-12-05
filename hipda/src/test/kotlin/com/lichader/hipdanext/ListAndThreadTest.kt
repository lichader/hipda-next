package com.lichader.hipdanext

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import java.io.File
import java.nio.charset.Charset
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The main screen against a forum serving real, scrubbed pages: the threads are 主题 N, their posts 内容 N. */
@RunWith(AndroidJUnit4::class)
class ListAndThreadTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        val list = page("threads/forumdisplay-real.html")
        val thread = page("thread/thread-real.html")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    "forumdisplay.php" in path -> list
                    "viewthread.php" in path -> thread
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        forumServer = settings.forumServer
        settings.setForumServer(server.url("/").toString().trimEnd('/'))
        // Start-up resets the forum's address when it refreshes the image host, which it did just now.
        settings.setStringValue(HiSettingsHelper.PERF_IMAGE_HOST, server.url("/").toString().trimEnd('/'))
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, System.currentTimeMillis())
    }

    @After
    fun tearDown() {
        settings.setForumServer(forumServer)
        server.shutdown()
    }

    /** A fixture as the forum sends it: the files are UTF-8, the forum's pages GBK. */
    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText()
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** The navigation bar and 发帖 are at the bottom of the list, [width] wide, not across the window. */
    private fun assertInTheList(width: Dp) {
        val bar = compose.onNode(hasText("历史") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).assertIsDisplayed().getBoundsInRoot()
        val button = compose.onNodeWithContentDescription("发帖").assertIsDisplayed().getBoundsInRoot()
        assertTrue("the bar ends near the list's edge", bar.right <= width && bar.right > width - 40.dp)
        assertTrue("发帖 is in the list", button.right <= width)
        assertTrue("the thread's place is beside the list", compose.onNodeWithText("选择一个帖子").getBoundsInRoot().left >= width)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadOpensBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            // An unfolded foldable's width: the bar and 发帖 at the bottom of a list 328 dp wide.
            assertInTheList(328.dp)

            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            compose.onNode(hasText("主题 3") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
            compose.onNodeWithContentDescription("返回").assertDoesNotExist()
            // The list made wider stays so.
            compose.onNodeWithContentDescription("列表分隔条").performCustomAccessibilityActionWithLabel("加宽列表")

            scenario.recreate()
            waitFor("内容 1")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
            assertInTheList(368.dp)
        }
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onATabletTheListIsWiderAndTheForumsAreBehindTheMenu() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            assertInTheList(400.dp)
            // No drawer stays open beside the list.
            compose.onNodeWithText("浏览记录").assertDoesNotExist()
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            // Collapsed, the list stays so through recreation, and comes back.
            compose.onNodeWithContentDescription("收起列表").performClick()
            scenario.recreate()
            waitFor("内容 1")
            compose.onNodeWithContentDescription("发帖").assertDoesNotExist()
            compose.onNodeWithContentDescription("展开列表").performClick()
            compose.onNodeWithContentDescription("论坛列表").performClick()
            compose.onNodeWithText("设置").assertIsDisplayed()
        }
    }

    @Test
    // A phone's size, on which 主题 3 shows above the navigation bar that floats over the list.
    @Config(qualifiers = "w411dp-h891dp")
    fun onAPhoneTheThreadOpensOnItsOwn() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()
            compose.onNodeWithText("主题 3").performClick()
            scenario.onActivity {
                assertEquals(ThreadScreenActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }
        }
    }
}
