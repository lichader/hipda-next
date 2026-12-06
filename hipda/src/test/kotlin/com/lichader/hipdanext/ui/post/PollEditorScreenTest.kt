package com.lichader.hipdanext.ui.post

import android.content.Intent
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.PostViewModel
import java.io.File
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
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
import org.robolectric.annotation.GraphicsMode

/**
 * 发起投票 in the editor of a new thread, against a mock forum that serves the synthetic poll form and takes the one
 * poll post. Nothing here reaches the real forum.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PollEditorScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val posts = CopyOnWriteArrayList<Pair<String, String>>()
    private val gets = CopyOnWriteArrayList<String>()
    private lateinit var forumServer: String

    /** Whether the forum's poll form has poll fields. */
    private var pollsAllowed = true

    private fun page(path: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$path").readText()
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (request.method == "POST") {
                    posts += path to request.body.readString(Charset.forName("GBK"))
                    return MockResponse().setResponseCode(302).setHeader("Location", "/forum/viewthread.php?tid=3000001&extra=page%3D1")
                }
                gets += path
                return when {
                    "post.php?action=newthread" in path && "special=1" in path && pollsAllowed -> page("post/newthread-poll-real.html")
                    "post.php?action=newthread" in path -> page("post/editor-new-thread.html")
                    "viewthread.php" in path -> MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody("<html><body></body></html>")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        forumServer = settings.forumServer
        settings.forumServer = server.url("/").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    private fun launch(): ActivityScenario<PostActivity> {
        val intent = Intent(context, PostActivity::class.java)
            .putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
            .putExtra(PostActivity.ARG_FID_KEY, 2)
            .putExtra(PostActivity.ARG_PARENT_ID, "test")
        return ActivityScenario.launch<PostActivity>(intent).also { scenario -> compose.waitUntil(5000) { !state(scenario).loading } }
    }

    private fun state(scenario: ActivityScenario<PostActivity>) = with(scenario) {
        var state: com.lichader.hipdanext.ui.EditorState? = null
        onActivity { state = androidx.lifecycle.ViewModelProvider(it)[PostViewModel::class.java].state.value }
        state!!
    }

    private fun write(scenario: ActivityScenario<PostActivity>) {
        scenario.onActivity {
            val viewModel = androidx.lifecycle.ViewModelProvider(it)[PostViewModel::class.java]
            viewModel.setSubject("晚饭吃什么")
            viewModel.setContent("大家晚饭想吃什么呢")
        }
    }

    private fun fields(body: String): List<Pair<String, String>> = body.split("&").map {
        val (name, value) = it.split("=", limit = 2)
        URLDecoder.decode(name, "GBK") to URLDecoder.decode(value, "GBK")
    }

    @Test
    fun switchItOnWriteTheOptionsAndSendOnePollPost() {
        launch().use { scenario ->
            write(scenario)
            compose.onNodeWithTag(POLL_SWITCH_TAG).assertIsNotSelected()
            compose.onNodeWithTag(POLL_ADD_TAG).assertDoesNotExist()

            compose.onNodeWithTag(POLL_SWITCH_TAG).performClick()
            compose.waitUntil(5000) { state(scenario).pollFields != null && !state(scenario).loading }
            compose.onNodeWithTag(POLL_SWITCH_TAG).assertIsSelected()

            compose.onNodeWithTag(POLL_OPTION_TAG + 0).performScrollTo().performTextInput("面条")
            compose.onNodeWithTag(POLL_OPTION_TAG + 1).performScrollTo().performTextInput("米饭")
            compose.onNodeWithTag(POLL_ADD_TAG).performScrollTo().performClick()
            compose.onNodeWithTag(POLL_OPTION_TAG + 2).performScrollTo().performTextInput("饺子")
            compose.onNodeWithTag(POLL_MAX_CHOICES_TAG).assertDoesNotExist()
            compose.onNodeWithTag(POLL_MULTIPLE_TAG).performScrollTo().performClick()
            compose.onNodeWithTag(POLL_MAX_CHOICES_TAG).performScrollTo().performTextReplacement("2")
            compose.onNodeWithTag(POLL_LIMITED_TAG).performScrollTo().performClick()
            compose.onNodeWithTag(POLL_DAYS_TAG).performScrollTo().performTextInput("7")
            compose.onNodeWithText("投票后结果可见").performScrollTo().performClick()
            compose.onNodeWithText("公开投票参与人").performScrollTo().performClick()

            compose.onNodeWithContentDescription("发表").performClick()
            // The post goes from the application scope, whose work the main looper has to run.
            compose.waitUntil(5000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); posts.isNotEmpty() }

            val (path, body) = posts.single()
            assertEquals("/forum/post.php?action=newthread&fid=2&typeid=0&topicsubmit=yes", path)
            val sent = fields(body)
            assertEquals(
                listOf(
                    "special" to "1", "polls" to "yes", "polloption[]" to "面条", "polloption[]" to "米饭", "polloption[]" to "饺子",
                    "multiplepoll" to "1", "maxchoices" to "2", "expirationchecked" to "1", "expiration" to "7",
                    "visibilitypoll" to "1", "overt" to "1",
                ),
                sent.dropWhile { it.first != "special" },
            )
            assertTrue(("subject" to "晚饭吃什么") in sent)
            assertEquals("the poll form, once", 1, gets.count { "special=1" in it })
        }
    }

    @Test
    fun anOptionCanBeRemovedAndTheLimitsHold() {
        launch().use { scenario ->
            compose.onNodeWithTag(POLL_SWITCH_TAG).performClick()
            compose.waitUntil(5000) { state(scenario).pollFields != null && !state(scenario).loading }

            compose.onNodeWithContentDescription("删除选项 1").assertIsNotEnabled()
            repeat(18) { compose.onNodeWithTag(POLL_ADD_TAG).performScrollTo().performClick() }
            compose.onNodeWithTag(POLL_OPTION_TAG + 19).assertExists()
            compose.onNodeWithTag(POLL_ADD_TAG).assertIsNotEnabled()
            compose.onNodeWithContentDescription("删除选项 20").performScrollTo().performClick()
            compose.onNodeWithTag(POLL_OPTION_TAG + 19).assertDoesNotExist()
            assertEquals(19, state(scenario).poll!!.options.size)
        }
    }

    @Test
    fun aPollThatIsNotValidIsNotSent() {
        launch().use { scenario ->
            write(scenario)
            compose.onNodeWithTag(POLL_SWITCH_TAG).performClick()
            compose.waitUntil(5000) { state(scenario).pollFields != null && !state(scenario).loading }
            compose.onNodeWithTag(POLL_OPTION_TAG + 0).performScrollTo().performTextInput("面条")

            compose.onNodeWithContentDescription("发表").performClick()
            compose.waitForIdle()

            assertTrue(posts.isEmpty())
        }
    }

    @Test
    fun aForumWithoutPollsKeepsTheSwitchOff() {
        pollsAllowed = false
        launch().use { scenario ->
            compose.onNodeWithTag(POLL_SWITCH_TAG).performClick()
            compose.waitUntil(5000) { gets.any { "special=1" in it } && !state(scenario).loading }
            compose.waitForIdle()

            compose.onNodeWithTag(POLL_SWITCH_TAG).assertIsNotSelected()
            compose.onNodeWithTag(POLL_ADD_TAG).assertDoesNotExist()
            assertTrue(posts.isEmpty())
        }
    }
}
