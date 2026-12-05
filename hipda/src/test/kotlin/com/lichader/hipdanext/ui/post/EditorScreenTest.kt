package com.lichader.hipdanext.ui.post

import android.app.Activity
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.smiley.SmileySpan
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
import org.robolectric.Shadows.shadowOf

/**
 * The post editor against a forum that serves the captured editor pages. It never posts: the forum here refuses
 * anything but reading an editor, and each test checks that nothing was sent.
 */
@RunWith(AndroidJUnit4::class)
class EditorScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val sent = CopyOnWriteArrayList<String>()
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (request.method != "GET") {
                    sent += path
                    return MockResponse().setResponseCode(403)
                }
                val fixture = when {
                    "post.php" !in path -> null
                    "action=newthread" in path -> "editor-new-thread.html"
                    "action=edit" in path -> "editor-edit.html"
                    "repquote=" in path -> "editor-quote.html"
                    "reppost=" in path -> "editor-reply-to-post.html"
                    "action=reply" in path -> "editor-reply.html"
                    else -> null
                } ?: return MockResponse().setResponseCode(404)
                // The files are UTF-8; the forum sends GBK.
                val page = File("../forum/src/test/resources/fixtures/post/$fixture").readText()
                return MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
                    .setBody(Buffer().write(page.toByteArray(Charset.forName("GBK"))))
            }
        }
        server.start()
        forumServer = settings.forumServer
        settings.setForumServer(server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        settings.setForumServer(forumServer)
        server.shutdown()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
        assertTrue("nothing is ever sent: $sent", sent.isEmpty())
    }

    private fun intent(mode: Int) = Intent(context, PostActivity::class.java)
        .putExtra(PostActivity.ARG_MODE_KEY, mode)
        .putExtra(PostActivity.ARG_FID_KEY, 2)
        .putExtra(PostActivity.ARG_TID_KEY, "3000001")
        .putExtra(PostActivity.ARG_PID_KEY, "4000001")
        .putExtra(PostActivity.ARG_FLOOR_KEY, 2)
        .putExtra(PostActivity.ARG_FLOOR_AUTHOR_KEY, "user_1")
        .putExtra(PostActivity.ARG_QUOTE_TEXT_KEY, "内容 2")
        .putExtra(PostActivity.ARG_PARENT_ID, "test")

    private fun launch(mode: Int): ActivityScenario<PostActivity> = ActivityScenario.launch<PostActivity>(intent(mode)).also {
        // The forum's editor has come.
        compose.waitUntil(5000) { !loading(it) }
    }

    private fun loading(scenario: ActivityScenario<PostActivity>): Boolean {
        var loading = true
        scenario.onActivity { loading = it.viewModelLoading() }
        return loading
    }

    private fun PostActivity.viewModel() = androidx.lifecycle.ViewModelProvider(this)[com.lichader.hipdanext.ui.PostViewModel::class.java]

    private fun PostActivity.viewModelLoading(): Boolean = viewModel().state.value.loading

    private fun textBox(activity: Activity): PostTextBox = find(activity.window.decorView)!!

    private fun find(view: View): PostTextBox? = when (view) {
        is PostTextBox -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun write(scenario: ActivityScenario<PostActivity>, text: String) {
        scenario.onActivity { textBox(it).setText(text) }
        compose.waitForIdle()
    }

    private val keyboard get() = shadowOf(context.getSystemService(InputMethodManager::class.java))

    @Test
    fun theForumsWaitHoldsSend() {
        PostHelper.markPosted()
        launch(PostHelper.MODE_REPLY_THREAD).use {
            compose.onNodeWithContentDescription("发表").assertIsNotEnabled().assert(hasText("秒", substring = true))
        }
    }

    @Test
    fun withoutAWaitSendIsReady() {
        launch(PostHelper.MODE_REPLY_THREAD).use {
            compose.onNodeWithContentDescription("发表").assertIsEnabled().assert(hasText("发表"))
            compose.onNodeWithText("回复帖子").assertIsDisplayed()
        }
    }

    @Test
    fun theSmileysTakeTheKeyboardsPlace() {
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.waitUntil(5000) { keyboard.isSoftInputVisible }

            compose.onNodeWithContentDescription("表情").performClick()
            compose.onNodeWithTag(EMOJI_PANEL_TAG).assertIsDisplayed()
            assertFalse("the keyboard goes", keyboard.isSoftInputVisible)

            compose.onNodeWithContentDescription(":)").performClick()
            scenario.onActivity { assertEquals(":)", textBox(it).text.toString()) }

            compose.onNodeWithContentDescription("键盘").performClick()
            compose.onNodeWithTag(EMOJI_PANEL_TAG).assertDoesNotExist()
            assertTrue("the keyboard comes back", keyboard.isSoftInputVisible)
        }
    }

    @Test
    fun theSmileysGoInAsTheirCodesWhichAreSent() {
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.onNodeWithContentDescription("表情").performClick()
            compose.onNodeWithContentDescription(":)").performClick()
            compose.onNodeWithContentDescription("表情 2").performClick()
            compose.onNodeWithContentDescription("{:2_41:}").performClick()
            compose.onNodeWithContentDescription("删除").performSemanticsAction(SemanticsActions.OnClick)
            compose.onNodeWithContentDescription("{:2_42:}").performClick()
            compose.waitForIdle()
            scenario.onActivity {
                // What PostSender sends: the codes; the backspace took the whole of the last one.
                assertEquals(":){:2_42:}", it.viewModel().content)
                // Drawn as the smileys.
                val text = textBox(it).text!!
                val drawn = text.getSpans(0, text.length, SmileySpan::class.java).map { span -> text.getSpanStart(span) to span.picture }.sortedBy { it.first }
                assertEquals(listOf(0 to R.drawable.default_smile, 2 to R.drawable.coolmonkey_02), drawn)
            }
        }
    }

    @Test
    fun leavingWithTextAsksFirst() {
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            write(scenario, "写了一半的回复")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("放弃发表？").assertIsDisplayed()
            scenario.onActivity { assertFalse(it.isFinishing) }

            compose.onNodeWithText("确定").performClick()
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue("nothing written: it just goes", it.isFinishing) }
        }
    }

    @Test
    fun recreationKeepsTheText() {
        launch(PostHelper.MODE_NEW_THREAD).use { scenario ->
            write(scenario, "新帖子的内容")
            scenario.recreate()
            compose.waitForIdle()
            scenario.onActivity { assertEquals("新帖子的内容", textBox(it).text.toString()) }
        }
    }

    @Test
    fun eachModeShowsWhatItWrites() {
        launch(PostHelper.MODE_NEW_THREAD).use {
            compose.onNodeWithText("发表 · Discovery").assertIsDisplayed()
            compose.onNodeWithText("主题").assertIsDisplayed()
            compose.onNodeWithText("分类：", substring = true).assertIsDisplayed()
        }
        launch(PostHelper.MODE_QUOTE_POST).use {
            compose.onNodeWithText("引用 2# user_1").assertIsDisplayed()
            compose.onNodeWithText("内容 2").assertIsDisplayed()
        }
        launch(PostHelper.MODE_EDIT_POST).use { scenario ->
            compose.onNodeWithText("编辑").assertIsDisplayed()
            scenario.onActivity { assertTrue("the post's own text", textBox(it).text.toString().isNotEmpty()) }
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("删除本帖").assertIsEnabled()
        }
    }

    @Test
    fun anEarlierDraftComesBack() {
        ContentDao(ContentDBHelper(context), settings).saveContentInBackground("earlier", "上次没发出去的草稿").get()
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("恢复输入内容").performClick()
            compose.waitUntil(5000) { compose.onAllNodes(hasText("上次没发出去的草稿")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("上次没发出去的草稿").performClick()
            compose.waitForIdle()
            scenario.onActivity { assertEquals("上次没发出去的草稿", textBox(it).text.toString()) }
        }
    }
}
