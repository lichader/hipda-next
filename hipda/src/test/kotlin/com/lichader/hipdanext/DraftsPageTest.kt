package com.lichader.hipdanext

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.OutboxState
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.testing.joinBlocking
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.drafts.DraftsActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.post.PostTextBox
import com.lichader.hipdanext.ui.thread.ThreadRequest
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 草稿 (TD-23), against a forum serving real pages: 我的, badged with the posts that did not go out or may not have,
 * opens it; it lists them and the drafts, and the forum hears of them only when the user taps 检查 or 重发, once a
 * tap. A draft opens where it goes on, and comes back after it is deleted with 撤销.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class DraftsPageTest {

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
                    "redirect.php" in path || "viewthread.php" in path -> page("thread/thread-real.html")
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
        val before = OutboxDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()))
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

    /** The screen [scenario] started last: its activity's class name, and the intent. */
    private fun <A : Activity> started(scenario: ActivityScenario<A>): Intent {
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            var started = false
            scenario.onActivity { activity -> started = shadowOf(activity).peekNextStartedActivity() != null }
            started
        }
        lateinit var intent: Intent
        scenario.onActivity { activity -> intent = shadowOf(activity).nextStartedActivity }
        return intent
    }

    private fun textBox(view: View): PostTextBox? = when (view) {
        is PostTextBox -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { textBox(view.getChildAt(it)) }
        else -> null
    }

    /** The drafts' page, with the posts read. */
    private fun openDrafts() = ActivityScenario.launch(DraftsActivity::class.java).also { waitFor("没有发出 · 3") }

    @Test
    fun meBadgedWithThePostsNotSentOpensTheDraftsPage() {
        // Logged in means the forum's auth cookie is held; the app's cookie store is private to its HTTP helper.
        val helper = SingletonEntryPoint.get().okHttpHelper()
        val store = helper.javaClass.getDeclaredField("mCookiestore").apply { isAccessible = true }.get(helper) as java.net.CookieStore
        store.add(java.net.URI.create(server.url("/").toString()), java.net.HttpCookie("cdb_auth", "test").apply { path = "/" })
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            val me = compose.onNode(hasText("我的") and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))
            compose.waitUntil(10_000) { me.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription) == "3 条没有发出" }
            // The badge tells of them: no notice at the bottom of the screen.
            assertEquals(0, compose.onAllNodesWithText("条帖子没有发出", substring = true).fetchSemanticsNodes().size)
            me.performClick()
            compose.onNodeWithText("3 条没有发出", substring = true).assertExists()
            compose.onNodeWithText("草稿").performClick()
            assertEquals(DraftsActivity::class.java.name, started(scenario).component?.className)
            assertEquals(emptyList<String>(), postRequests.toList())
        }
    }

    @Test
    fun thePageShowsThePostsAndTheForumHearsNothing() {
        openDrafts().use {
            compose.onNodeWithText("内容 4").assertExists()
            compose.onNodeWithText("没发出的回复").assertExists()
            compose.onNodeWithText("发送中的回复").assertExists()
            assertEquals("not sent, and the two that may have gone", 1, compose.onAllNodesWithText("没有发出").fetchSemanticsNodes().size)
            assertEquals("检查 for the two that may have gone", 2, compose.onAllNodesWithText("检查").fetchSemanticsNodes().size)
            compose.waitForIdle()
            assertEquals("no post sent and no thread read until the user asks", emptyList<String>(), postRequests.toList())
        }
    }

    @Test
    fun checkReadsTheThreadsLastPageOnceAndFindsThePost() {
        openDrafts().use {
            compose.onAllNodesWithText("检查")[0].performClick()

            waitFor("论坛上找到了这条帖子，它已经发出")
            waitForNo("内容 4")
            assertEquals(listOf("/forum/redirect.php?goto=lastpost&from=fastpost&tid=3000001"), postRequests.toList())
        }
    }

    @Test
    fun resendAsksFirstThenSendsOnce() {
        openDrafts().use {
            compose.onAllNodesWithText("重发")[0].performClick()
            compose.onNodeWithText("上次可能已经发出。如果已经发出，重发会出现两条一样的帖子。建议先点“检查”。").assertExists()
            compose.onNodeWithText("取消").performClick()
            compose.waitForIdle()
            assertEquals(emptyList<String>(), postRequests.toList())

            compose.onAllNodesWithText("重发")[1].performClick()
            compose.onNodeWithText("如果上次其实已经发出，重发会出现两条一样的帖子。").assertExists()
            compose.onAllNodesWithText("重发").onLast().performClick()

            waitFor("重发失败：您两次发表间隔少于 30 秒，请不要灌水！")
            assertEquals(listOf("/forum/post.php?action=reply&tid=3000002&replysubmit=yes"), postRequests.toList())
        }
    }

    @Test
    fun editGoesOnInTheThreadAndDeleteAsksFirst() {
        openDrafts().use { scenario ->
            compose.onAllNodesWithText("删除")[1].performClick()
            compose.onNodeWithText("它将不再出现在没有发出的帖子里，没有改过的草稿也一起删除。").assertExists()
            compose.onAllNodesWithText("删除").onLast().performClick()
            waitForNo("没发出的回复")

            compose.onAllNodesWithText("编辑")[0].performClick()
            val intent = started(scenario)
            assertEquals(ThreadScreenActivity::class.java.name, intent.component?.className)
            assertEquals(listOf("3000001", "reply:3000001"), listOf(intent.getStringExtra("tid"), intent.getStringExtra("draft")))
            assertEquals(emptyList<String>(), postRequests.toList())
        }
    }

    @Test
    fun aDraftOpensInItsThreadOrForANewThreadInTheEditor() {
        val drafts = ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings)
        drafts.saveDraftInBackground(
            Draft(PostHelper.MODE_QUOTE_POST, 2, "3000005", "4000009", -1, 9, "user_9", "内容 9", "", "引用的回复", null, emptyList(), threadTitle = "主题 5"),
        ).joinBlocking()
        drafts.saveDraftInBackground(Draft(PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "新帖的主题", "新帖的内容", null, emptyList())).joinBlocking()
        openDrafts().use { scenario ->
            waitFor("草稿 · 2")
            // Below the posts not sent.
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("主题 5"))
            compose.onNodeWithText("主题 5").performClick()
            val thread = started(scenario)
            assertEquals(ThreadScreenActivity::class.java.name, thread.component?.className)
            assertEquals(
                "at the post it quotes",
                listOf("3000005", "4000009", "quote:4000009"),
                listOf(thread.getStringExtra("tid"), thread.getStringExtra("pid"), thread.getStringExtra("draft")),
            )

            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("新帖的主题"))
            compose.onNodeWithText("新帖的主题").performClick()
            val editor = started(scenario)
            assertEquals(PostActivity::class.java.name, editor.component?.className)
            assertEquals(listOf(PostHelper.MODE_NEW_THREAD, 6), listOf(editor.getIntExtra(PostActivity.ARG_MODE_KEY, -1), editor.getIntExtra(PostActivity.ARG_FID_KEY, -1)))

            compose.onAllNodesWithContentDescription("删除草稿")[0].performClick()
            waitFor("已删除 1 条草稿")
            waitFor("草稿 · 1")
            compose.onNodeWithText("撤销").performClick()
            waitFor("草稿 · 2")
            assertEquals(emptyList<String>(), postRequests.toList())
        }
    }

    @Test
    fun theThreadOpensAtTheDraftsPageAndGoesOnWithIt() {
        ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings).saveDraftInBackground(
            Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 2, 0, null, null, "", "没写完的回复", null, emptyList()),
        ).joinBlocking()
        val request = ThreadRequest("3000001", "主题", 2, page = 2, draft = "reply:3000001")
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, request)).use { scenario ->
            // The quick-reply bar, with the draft in its text box.
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                var text: String? = null
                scenario.onActivity { text = textBox(it.window.decorView)?.text?.toString() }
                text == "没写完的回复"
            }
            compose.waitForIdle()
            assertEquals("only the draft's page", 1, postRequests.size)
            assertTrue(postRequests.single(), postRequests.single().contains("viewthread.php?tid=3000001") && postRequests.single().contains("page=2"))
        }
    }
}
