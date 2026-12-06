package com.lichader.hipdanext

import android.content.Context
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
import java.util.Collections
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * The outbox on the main screen (TD-23), against a forum serving real pages: the notice of posts that did not go out or
 * may not have, its sheet, and that the forum hears of them only when the user taps 检查 or 重发, once a tap.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class MainScreenOutboxTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val gbk = Charset.forName("GBK")
    private lateinit var forumServer: String

    /** The requests about posts: sending one, or reading a thread or a forum's newest threads to look for one. */
    private val postRequests = Collections.synchronizedList(mutableListOf<String>())

    private fun reply(tid: String, content: String) =
        Draft(PostHelper.MODE_REPLY_THREAD, 2, tid, null, 1, 0, null, null, "", content, null, emptyList())

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        val forum = page("threads/forumdisplay-real.html")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (listOf("post.php", "redirect.php", "viewthread.php", "gotopost.php", "orderby=dateline").any { it in path }) postRequests += path
                return when {
                    "post.php" in path -> html("""<div class="alert_info"><p>您两次发表间隔少于 30 秒，请不要灌水！</p></div>""")
                    "redirect.php" in path -> page("thread/thread-real.html")
                    "forumdisplay.php" in path -> forum
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        settings.username = "user_3"
        settings.uid = "200003"

        // What the process before left: a post that may have gone, one that didn't, and one on its way as it ended.
        val before = OutboxDao(ContentDBHelper(context))
        val now = System.currentTimeMillis()
        val form = PostForm("a1b2c3d4", "内容 4")
        before.update(before.add("user_3", reply("3000001", "内容 4"), PostTarget.Reply("3000001"), form, now), OutboxState.UNKNOWN, "等待论坛回答超时")
        before.update(before.add("user_3", reply("3000002", "没发出的回复"), PostTarget.Reply("3000002"), form, now - 60_000), OutboxState.FAILED, "没有发出")
        before.add("user_3", reply("3000003", "发送中的回复"), PostTarget.Reply("3000003"), form, now - 120_000)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
    }

    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return html(text)
    }

    private fun html(text: String) = MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(gbk)))

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNo(text: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isEmpty() }

    private fun waitForToast(text: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); ShadowToast.getTextOfLatestToast()?.toString() == text }

    /** The main screen with its forum loaded, its outbox's notice shown, and the sheet opened from it. */
    private fun openOutbox() {
        waitFor("主题 3")
        waitFor("有 1 条帖子没有发出，2 条不确定是否发出")
        compose.onNodeWithText("查看").performClick()
        waitFor("发件箱")
    }

    @Test
    fun theNoticeAndTheSheetShowThePostsAndTheForumHearsNothing() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            openOutbox()

            compose.onNodeWithText("回复帖子 3000001", substring = true).assertExists()
            compose.onNodeWithText("内容 4").assertExists()
            compose.onNodeWithText("不确定是否发出：等待论坛回答超时").assertExists()
            compose.onNodeWithText("没发出的回复").assertExists()
            compose.onNodeWithText("没有发出").assertExists()
            compose.onNodeWithText("发送中的回复").assertExists()
            compose.onNodeWithText("不确定是否发出：发送时应用被关闭").assertExists()
            assertEquals("检查 for the two that may have gone", 2, compose.onAllNodesWithText("检查").fetchSemanticsNodes().size)
            compose.waitForIdle()
            assertEquals("no post sent and no thread read until the user asks", emptyList<String>(), postRequests.toList())
        }
    }

    @Test
    fun checkReadsTheThreadsLastPageOnceAndFindsThePost() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            openOutbox()
            ShadowToast.reset()

            compose.onAllNodesWithText("检查")[0].performClick()

            waitForToast("论坛上找到了这条帖子，它已经发出")
            waitForNo("内容 4")
            assertEquals(listOf("/forum/redirect.php?goto=lastpost&from=fastpost&tid=3000001"), postRequests.toList())
        }
    }

    @Test
    fun resendAsksFirstThenSendsOnce() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            openOutbox()
            ShadowToast.reset()

            compose.onAllNodesWithText("重发")[0].performClick()
            compose.onNodeWithText("上次可能已经发出。如果已经发出，重发会出现两条一样的帖子。建议先点“检查”。").assertExists()
            compose.onNodeWithText("取消").performClick()
            compose.waitForIdle()
            assertEquals(emptyList<String>(), postRequests.toList())

            compose.onAllNodesWithText("重发")[1].performClick()
            compose.onNodeWithText("如果上次其实已经发出，重发会出现两条一样的帖子。").assertExists()
            // The alert over the sheet, which is a dialog too: its button comes last.
            compose.onAllNodesWithText("重发").onLast().performClick()

            waitForToast("重发失败：您两次发表间隔少于 30 秒，请不要灌水！")
            assertEquals(listOf("/forum/post.php?action=reply&tid=3000002&replysubmit=yes"), postRequests.toList())
            compose.onNodeWithText("没有发出：您两次发表间隔少于 30 秒，请不要灌水！").assertExists()
        }
    }

    @Test
    fun editOpensTheEditorOnThePostAndDeleteAsksFirst() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            openOutbox()

            compose.onAllNodesWithText("删除")[1].performClick()
            compose.onNodeWithText("它将不再出现在发件箱里，没有改过的草稿也一起删除。").assertExists()
            compose.onAllNodesWithText("删除").onLast().performClick()
            waitForNo("没发出的回复")

            compose.onAllNodesWithText("编辑")[0].performClick()
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                var started = false
                scenario.onActivity { activity ->
                    shadowOf(activity).peekNextStartedActivity()?.let { started = true }
                }
                started
            }
            scenario.onActivity { activity ->
                val intent = shadowOf(activity).nextStartedActivity
                assertEquals(PostActivity::class.java.name, intent.component?.className)
                assertEquals(listOf(PostHelper.MODE_REPLY_THREAD, "3000001"), listOf(intent.getIntExtra(PostActivity.ARG_MODE_KEY, -1), intent.getStringExtra(PostActivity.ARG_TID_KEY)))
            }
            assertEquals(emptyList<String>(), postRequests.toList())
        }
    }
}
