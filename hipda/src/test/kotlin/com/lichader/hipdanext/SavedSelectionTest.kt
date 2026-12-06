package com.lichader.hipdanext

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.net.URLDecoder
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
import org.robolectric.shadows.ShadowToast

/** 收藏's selection mode on a phone, against a forum serving the real favorites page. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SavedSelectionTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val gbk = Charset.forName("GBK")
    private lateinit var forumServer: String

    /** The forms posted to the favorites page, as the forum received them. */
    private val posts = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** What the forum answers a posted form with. */
    @Volatile
    private var postResponse: () -> MockResponse = { page("lists/favorites-real.html") }

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        val forum = page("threads/forumdisplay-real.html")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    "forumdisplay.php" in path -> forum
                    "my.php?item=favorites" in path && request.method == "POST" -> {
                        posts += URLDecoder.decode(request.body.readString(gbk), "GBK")
                        postResponse()
                    }
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
    }

    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(gbk)))
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNo(text: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun ActivityScenario<MainScreenActivity>.openFavorites() {
        waitFor("主题 3")
        tab("收藏").performClick()
        waitFor("收藏 71")
    }

    private fun pickTheFirstTwo() {
        compose.onNodeWithText("主题 1").performTouchInput { longClick() }
        waitFor("已选 1")
        compose.onNodeWithText("主题 2").performClick()
        waitFor("已选 2")
    }

    private fun confirmCancelling() {
        compose.onNodeWithText("取消收藏").performClick()
        compose.onNodeWithText("要取消已选的 2 个帖子的收藏吗？").assertExists()
        compose.onNodeWithText("确定").performClick()
    }

    @Test
    fun aLongPressStartsSelectionTapsPickAndBackLeavesWithoutOpeningOrAskingAnything() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            val requests = server.requestCount

            pickTheFirstTwo()
            scenario.onActivity { assertNull("a tap in selection mode opens nothing", shadowOf(it).nextStartedActivity) }
            compose.onNodeWithText("主题 2").performClick()
            waitFor("已选 1")
            compose.onNodeWithText("全选").performClick()
            waitFor("已选 71")

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForNo("已选")
            tab("收藏").assertIsSelected()
            compose.onNodeWithText("收藏 71").assertExists()
            assertEquals("selecting asks the forum for nothing", requests, server.requestCount)
            assertTrue(posts.isEmpty())
        }
    }

    @Test
    fun cancellingSeveralIsOneRequestWithEveryThreadAndTheRowsLeave() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            pickTheFirstTwo()
            ShadowToast.reset()

            confirmCancelling()

            waitForNo("主题 1")
            waitFor("收藏 69")
            compose.onNodeWithText("主题 2").assertDoesNotExist()
            waitForNo("已选")
            assertEquals(1, posts.size)
            val fields = posts.single().split("&")
            assertEquals(listOf("favsubmit=true", "delete[]=3101657", "delete[]=3415113"), fields.take(3))
            assertEquals("已取消收藏", ShadowToast.getTextOfLatestToast().toString())
        }
    }

    @Test
    fun aFailedCancelKeepsTheRowsAndTheSelectionAndSaysWhy() {
        postResponse = { MockResponse().setResponseCode(500) }
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            pickTheFirstTwo()
            ShadowToast.reset()

            confirmCancelling()

            compose.waitUntil(10_000) { compose.waitForIdle(); ShadowToast.getTextOfLatestToast() != null }
            assertTrue(ShadowToast.getTextOfLatestToast().toString().startsWith("移除失败"))
            assertEquals(1, posts.size)
            compose.onNodeWithText("主题 1").assertExists()
            compose.onNodeWithText("主题 2").assertExists()
            compose.onNodeWithText("已选 2").assertExists()
            compose.onNodeWithText("收藏 71").assertExists()
        }
    }
}
