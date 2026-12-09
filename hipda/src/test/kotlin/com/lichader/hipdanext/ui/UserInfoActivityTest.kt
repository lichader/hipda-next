package com.lichader.hipdanext.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.utils.HiUtils
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList

/** 用户信息 against a forum that serves a real, scrubbed profile page. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class UserInfoActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()

    // The fixture is stored as UTF-8; the forum sends GBK, as the page says. Its avatar goes nowhere: no test asks the
    // forum's image server for it.
    private val page = File("../forum/src/test/resources/fixtures/user/profile-online-real.html").readText()
        .replace(HiUtils.ImageHost, TestSetup.NOWHERE)

    // The user's threads: 40 on one page, the first titled 主题 1.
    private val threads = File("../forum/src/test/resources/fixtures/lists/user-threads-real.html").readText()
        .replace(HiUtils.ImageHost, TestSetup.NOWHERE)

    // The forum's answer for a user who never posted a thread.
    private val noThreads = File("../forum/src/test/resources/fixtures/lists/user-threads-empty-real.html").readText()

    /** What the forum answers for the user's threads; changed by a test. */
    @Volatile private var threadsAnswer: String? = threads

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                val body = when {
                    request.path.orEmpty().contains("space.php") -> page
                    request.path.orEmpty().contains("search.php") -> threadsAnswer ?: return MockResponse().setResponseCode(500)
                    else -> return MockResponse().setResponseCode(404)
                }
                return MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
                    .setBody(Buffer().write(body.toByteArray(Charset.forName("GBK"))))
            }
        }
        server.start()
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun intent(uid: String = "100002") = Intent(context, UserInfoActivity::class.java)
        .putExtra(UserInfoActivity.ARG_UID, uid)
        .putExtra(UserInfoActivity.ARG_USERNAME, "给定的名字")

    private fun waitForProfile() = compose.waitUntil(10_000) {
        compose.waitForIdle()
        compose.onAllNodesWithText("UID: 100002").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithText("user_1").fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun theProfileLoadsWithOneRequestAndSurvivesRecreation() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            // The name from the intent shows only until the profile loads, which the test server may already have
            // answered by now, so it isn't checked here.
            waitForProfile()
            compose.onNodeWithText("目前在线").assertIsDisplayed()
            compose.onNodeWithText("注册日期").assertIsDisplayed()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            compose.onNodeWithText("100").assertIsDisplayed()
            assertEquals("one page load per open", listOf("/forum/space.php?uid=100002"), asked.toList())

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("user_1").assertIsDisplayed()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            assertEquals("recreation does not load it again", 1, asked.size)
        }
    }

    @Test
    fun sendingAMessageOpensTheConversation() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use {
            waitForProfile()
            compose.onNodeWithText("发短消息").performClick()
            val started = shadowOf(context).nextStartedActivity
            assertEquals(SmsActivity::class.java.name, started.component?.className)
            assertEquals("100002", started.getStringExtra(SmsActivity.ARG_UID))
            assertEquals("user_1", started.getStringExtra(SmsActivity.ARG_AUTHOR))
        }
    }

    private fun waitForThreads() = compose.waitUntil(10_000) {
        compose.waitForIdle()
        compose.onAllNodesWithText("主题 1").fetchSemanticsNodes().isNotEmpty()
    }

    private fun threadRequests() = asked.count { it.contains("search.php") }

    // As after every list, the app checks for new messages, unless it did in the last 30 seconds; not counted here.
    private fun pages() = asked.filterNot { it.contains("pm.php?filter=newpm") }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowTheThreadsLoadOnceWithTheProfile() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            waitForProfile()
            waitForThreads()
            compose.onNodeWithText("他的帖子").assertIsDisplayed()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            assertEquals("the profile and the threads' first page, $asked", 2, pages().size)
            assertEquals(1, threadRequests())

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("主题 1").assertIsDisplayed()
            assertEquals("rotating loads nothing again", 2, pages().size)
        }
    }

    @Test
    fun foldingAndUnfoldingKeepsWhatIsLoaded() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            waitForProfile()
            assertEquals("a phone loads the threads only when asked", 0, threadRequests())

            RuntimeEnvironment.setQualifiers("w1000dp-h800dp")
            scenario.recreate()
            waitForThreads()
            assertEquals(1, threadRequests())

            RuntimeEnvironment.setQualifiers("w411dp-h891dp")
            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            compose.onNodeWithText("看他的帖子").performClick()
            compose.onNodeWithText("主题 1").assertIsDisplayed()

            RuntimeEnvironment.setQualifiers("w1000dp-h800dp")
            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("主题 1").assertIsDisplayed()
            assertEquals("the threads loaded once, the profile once", 1, threadRequests())
            assertEquals(2, pages().size)
        }
    }

    @Test
    fun onAPhoneTheThreadsLoadOnceWhenAsked() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use {
            waitForProfile()
            compose.onNodeWithText("看他的帖子").performClick()
            waitForThreads()
            compose.onNodeWithText("显示信息").performClick()
            compose.onNodeWithText("看他的帖子").performClick()
            compose.onNodeWithText("主题 1").assertIsDisplayed()
            assertEquals(1, threadRequests())
        }
    }

    private fun waitForText(text: String) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowAUserWithoutThreadsIsNotAFailure() {
        threadsAnswer = noThreads
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            waitForProfile()
            waitForText("还没有发过帖子")
            compose.onNodeWithText("加载失败").assertDoesNotExist()
            compose.onNodeWithText("重试").assertDoesNotExist()
            assertEquals(1, threadRequests())

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("还没有发过帖子").assertIsDisplayed()
            assertEquals("an empty answer is kept", 1, threadRequests())
        }
    }

    @Test
    fun onAPhoneAUserWithoutThreadsIsNotAFailure() {
        threadsAnswer = noThreads
        ActivityScenario.launch<UserInfoActivity>(intent()).use {
            waitForProfile()
            compose.onNodeWithText("看他的帖子").performClick()
            waitForText("还没有发过帖子")
            compose.onNodeWithText("加载失败").assertDoesNotExist()
            compose.onNodeWithText("显示信息").performClick()
            compose.onNodeWithText("看他的帖子").performClick()
            compose.onNodeWithText("还没有发过帖子").assertIsDisplayed()
            assertEquals("showing them again asks for nothing", 1, threadRequests())
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowAFailureWaitsForRetryWhichAsksOnce() {
        threadsAnswer = null
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            waitForProfile()
            waitForText("重试")
            compose.onNodeWithText("加载失败").assertIsDisplayed()
            compose.onNodeWithText("还没有发过帖子").assertDoesNotExist()
            assertEquals(1, threadRequests())

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("重试").assertIsDisplayed()
            assertEquals("no request on its own", 1, threadRequests())

            threadsAnswer = threads
            compose.onNodeWithText("重试").performClick()
            waitForThreads()
            assertEquals("one tap, one request", 2, threadRequests())
        }
    }

    @Test
    fun onAPhoneAFailureWaitsForRetryWhichAsksOnce() {
        threadsAnswer = null
        ActivityScenario.launch<UserInfoActivity>(intent()).use {
            waitForProfile()
            compose.onNodeWithText("看他的帖子").performClick()
            waitForText("重试")
            compose.onNodeWithText("加载失败").assertIsDisplayed()
            compose.onNodeWithText("显示信息").performClick()
            compose.onNodeWithText("看他的帖子").performClick()
            compose.onNodeWithText("重试").assertIsDisplayed()
            assertEquals("showing them again doesn't retry by itself", 1, threadRequests())

            threadsAnswer = threads
            compose.onNodeWithText("重试").performClick()
            waitForThreads()
            assertEquals("one tap, one request", 2, threadRequests())
        }
    }
}
