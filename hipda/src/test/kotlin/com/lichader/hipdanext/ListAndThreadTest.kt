package com.lichader.hipdanext

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadOpensBesideTheList() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()

            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            compose.onNode(hasText("主题 3") and SemanticsMatcher.expectValue(SemanticsProperties.Selected, true)).assertExists()
            compose.onNodeWithContentDescription("返回").assertDoesNotExist()
            // An unfolded foldable's width: a rail beside the list.
            compose.onNodeWithContentDescription("发帖").assertIsDisplayed()

            scenario.recreate()
            waitFor("内容 1")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("选择一个帖子").assertIsDisplayed()
        }
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun onATabletTheDrawerStaysOpenBesideTheListAndTheThread() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            compose.onNodeWithText("浏览记录").assertIsDisplayed()
            compose.onNodeWithText("主题 3").performClick()
            waitFor("内容 1")
        }
    }

    @Test
    fun onAPhoneTheThreadOpensOnItsOwn() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            compose.onNodeWithText("主题 3").performClick()
            scenario.onActivity {
                assertEquals(ThreadScreenActivity::class.java.name, shadowOf(it).nextStartedActivity.component?.className)
            }
        }
    }
}
