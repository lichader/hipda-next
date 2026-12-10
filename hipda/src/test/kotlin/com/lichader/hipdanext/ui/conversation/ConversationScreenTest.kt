package com.lichader.hipdanext.ui.conversation

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.SmsActivity
import com.lichader.hipdanext.ui.post.ImageBlockSpan
import com.lichader.hipdanext.ui.post.PostTextBox
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A conversation against a forum that serves a written-by-hand conversation, answers other pages with nothing, and
 * refuses anything but reading. These tests never send a message: each one checks that only reading reached it.
 */
@RunWith(AndroidJUnit4::class)
class ConversationScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val sent = CopyOnWriteArrayList<String>()

    /** Whether the forum clears the conversation; else it refuses, as it does anything but reading. */
    @Volatile
    private var clears = false

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (clears && "action=del" in path) return conversation()
                if (request.method != "GET" || "action=" in path) {
                    sent += "${request.method} $path"
                    return MockResponse().setResponseCode(403)
                }
                if ("uid=200001" !in path) return MockResponse().setResponseCode(404)
                return conversation()
            }
        }
        server.start()
        // Avatars from nowhere, so only the conversation's pages reach the server.
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        settings.uid = "100001"
    }

    /** The conversation's page. The file is UTF-8; the forum sends GBK. */
    private fun conversation(): MockResponse {
        val page = File("../forum/src/test/resources/fixtures/messages/conversation-synthetic.html").readText()
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(page.toByteArray(Charset.forName("GBK"))))
    }

    @After
    fun tearDown() {
        server.shutdown()
        assertTrue("nothing but reading: $sent", sent.isEmpty())
    }

    private fun open(): ActivityScenario<SmsActivity> = ActivityScenario.launch<SmsActivity>(
        Intent(context, SmsActivity::class.java).putExtra(SmsActivity.ARG_UID, "200001").putExtra(SmsActivity.ARG_AUTHOR, "user_1"),
    ).also {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("消息 2").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun textBox(scenario: ActivityScenario<SmsActivity>): PostTextBox {
        var box: PostTextBox? = null
        scenario.onActivity { box = find(it.window.decorView) }
        return box!!
    }

    private fun find(view: View): PostTextBox? = when (view) {
        is PostTextBox -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    @Test
    fun theirMessagesAreOnTheLeftAndMineOnTheRight() {
        open().use {
            compose.onNodeWithText("user_1").assertIsDisplayed()
            val theirs = compose.onNodeWithText("消息 1", substring = true).assertIsDisplayed().getBoundsInRoot()
            val mine = compose.onNodeWithText("消息 2").assertIsDisplayed().getBoundsInRoot()
            assertTrue("theirs start further left", theirs.left < mine.left)
            assertTrue("mine end at the right", mine.right > theirs.right)
            // The message's HTML: its line break and its link.
            compose.onNodeWithText("第二行", substring = true).assertIsDisplayed()
        }
    }

    @Test
    fun aMessageCanBeCopied() {
        open().use {
            compose.onNodeWithText("消息 2").performTouchInput { longClick() }
            compose.onNodeWithText("复制内容").performClick()
            val clip = context.getSystemService(ClipboardManager::class.java).primaryClip!!
            assertEquals("消息 2", clip.getItemAt(0).text.toString())
        }
    }

    @Test
    fun sendWaitsForWords() {
        open().use { scenario ->
            compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
            scenario.onActivity { textBox(scenario).setText("还没发") }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("发送").assertIsEnabled()

            // What was written survives a rotation, and goes on at its end.
            scenario.recreate()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("消息 2").fetchSemanticsNodes().isNotEmpty() }
            assertEquals("还没发", textBox(scenario).text.toString())
            compose.onNodeWithContentDescription("表情").performClick()
            compose.onNodeWithContentDescription(":)").performClick()
            assertEquals("还没发:)", textBox(scenario).text.toString())
        }
    }

    @Test
    fun theSmileysTakeTheKeyboardsPlace() {
        open().use { scenario ->
            compose.onNodeWithContentDescription("表情").performClick()
            compose.onNodeWithTag(SMILEY_PANEL_TAG).assertIsDisplayed()
            compose.onNodeWithContentDescription(":)").performClick()
            assertEquals(":)", textBox(scenario).text.toString())
            compose.onNodeWithContentDescription("键盘").performClick()
            compose.onNodeWithTag(SMILEY_PANEL_TAG).assertDoesNotExist()
        }
    }

    @Test
    fun theSmileysStayOverARotationAndBackClosesThemFirst() {
        open().use { scenario ->
            compose.onNodeWithContentDescription("表情").performClick()
            scenario.recreate()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("消息 2").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithTag(SMILEY_PANEL_TAG).assertIsDisplayed()

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithTag(SMILEY_PANEL_TAG).assertDoesNotExist()
            scenario.onActivity { assertFalse("the conversation stays", it.isFinishing) }
        }
    }

    @Test
    fun aMessageNeverShowsAPostsImages() {
        open().use { scenario ->
            scenario.onActivity { textBox(scenario).setText("[attachimg]4000001[/attachimg]") }
            compose.waitForIdle()
            val text = textBox(scenario).text!!
            assertEquals(0, text.getSpans(0, text.length, ImageBlockSpan::class.java).size)
        }
    }

    @Test
    fun clearingAsksFirst() {
        open().use {
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("清空短消息").performClick()
            compose.onNodeWithText("清空短消息？").assertIsDisplayed()
            compose.onNodeWithText("取消").performClick()
            compose.onNodeWithText("清空短消息？").assertDoesNotExist()
        }
    }

    @Test
    fun clearingThatFailsSaysWhyAndTheScreenStays() {
        open().use { scenario ->
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("清空短消息").performClick()
            compose.onNodeWithText("清空").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("操作时发生错误", substring = true).fetchSemanticsNodes().isNotEmpty() }

            compose.onNodeWithText("清空短消息？").assertIsDisplayed()
            compose.onNodeWithText("清空").assertIsEnabled()
            scenario.onActivity { assertFalse("the screen stays", it.isFinishing) }
            compose.onNodeWithText("取消").performClick()
            compose.onNodeWithText("清空短消息？").assertDoesNotExist()
        }
        // The one request the forum refused.
        assertEquals(listOf("GET"), sent.map { it.substringBefore(' ') })
        assertTrue(sent.single(), "action=del" in sent.single())
        sent.clear()
    }

    @Test
    fun clearingThatIsDoneClosesTheScreen() {
        clears = true
        open().use { scenario ->
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("清空短消息").performClick()
            compose.onNodeWithText("清空").performClick()
            compose.waitUntil(5000) {
                var finishing = false
                scenario.onActivity { finishing = it.isFinishing }
                finishing
            }
        }
    }
}
