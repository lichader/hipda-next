package com.lichader.hipdanext.ui.post

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.DraftImage
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.testing.joinBlocking
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The thread's quick-reply bar on a phone, against a forum that serves a real thread page and the captured editors.
 * Posts go to this test server only, which counts every request.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class QuickReplyBarTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private lateinit var forumServer: String

    /** Each request, as its method and address without the server's. */
    private val requests = CopyOnWriteArrayList<String>()

    /** The body of each post. */
    private val posts = CopyOnWriteArrayList<String>()

    /** How the forum answers a post: by default it refuses it, as when posting too soon. */
    private var answer: () -> MockResponse = { html(REFUSED) }

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requests += "${request.method} $path"
                if (request.method == "POST") {
                    posts += request.body.readUtf8()
                    return answer()
                }
                return when {
                    "viewthread.php" in path || "redirect.php" in path -> page("thread/thread-real.html")
                    "post.php" in path && "repquote=" in path -> page("post/editor-quote.html")
                    "post.php" in path && "reppost=" in path -> page("post/editor-reply-to-post.html")
                    "post.php" in path && "action=reply" in path -> page("post/editor-reply.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        forumServer = settings.forumServer
        // Pictures and avatars load from nowhere.
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    /** A fixture as the forum sends it: the files are UTF-8, the forum's pages GBK. Its pictures load from nowhere. */
    private fun page(fixture: String): MockResponse = html(File("../forum/src/test/resources/fixtures/$fixture").readText())

    private fun html(text: String): MockResponse = MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
        .setBody(Buffer().write(text.replace(HiUtils.ImageHost, TestSetup.NOWHERE).toByteArray(Charset.forName("GBK"))))

    private fun openThread(block: (ActivityScenario<ThreadScreenActivity>) -> Unit) {
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).use { scenario ->
            compose.waitUntil(10_000) { compose.onAllNodesWithText("#2").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            block(scenario)
        }
    }

    /** Runs the main thread until [condition], for while no screen is there to wait on. */
    private fun mainLooperUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            assertTrue("still waiting; the requests: $requests", System.currentTimeMillis() < deadline)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }
    }

    private fun barShows() = compose.onAllNodesWithTag(QUICK_REPLY_TAG).fetchSemanticsNodes().isNotEmpty()

    private fun waitForBar() = compose.waitUntil(5000) { barShows() }

    /** The reply button: the bar for a reply to the thread. */
    private fun replyToThread() {
        compose.onNodeWithContentDescription("回复").performClick()
        waitForBar()
    }

    /** [action] (回复 or 引用) on floor [floor]'s actions. */
    private fun onFloor(floor: Int, action: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(floor)
        compose.onNodeWithText("#$floor").performTouchInput { longClick() }
        compose.waitUntil(5000) { compose.onAllNodesWithText(action).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(action).performClick()
        waitForBar()
    }

    private fun box(activity: Activity): PostTextBox? = find(activity.window.decorView)

    /** The editors whose view models the thread keeps. */
    private fun openings(scenario: ActivityScenario<ThreadScreenActivity>): Set<String> {
        var openings = emptySet<String>()
        scenario.onActivity { openings = ViewModelProvider(it)[EditorStores::class.java].openings.toSet() }
        return openings
    }

    private fun find(view: View): PostTextBox? = when (view) {
        is PostTextBox -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it)) }
        else -> null
    }

    private fun text(scenario: ActivityScenario<out Activity>): String? {
        var text: String? = null
        scenario.onActivity { text = box(it)?.text?.toString() }
        return text
    }

    private fun type(scenario: ActivityScenario<out Activity>, text: String) {
        scenario.onActivity { box(it)!!.setText(text) }
        compose.waitForIdle()
    }

    private fun keyboardShown(scenario: ActivityScenario<out Activity>): Boolean {
        var shown = false
        scenario.onActivity { shown = shadowOf(it.getSystemService(InputMethodManager::class.java)).isSoftInputVisible }
        return shown
    }

    /** The requests since [from], as their method and page (`GET post.php`). */
    private fun requestsSince(from: Int) = requests.drop(from).map { it.substringBefore(' ') + " " + it.substringBefore('?').substringAfterLast('/') }

    private fun noScreenStarted(scenario: ActivityScenario<ThreadScreenActivity>) =
        scenario.onActivity { assertNull("nothing opens on its own screen", shadowOf(it).nextStartedActivity) }

    @Test
    fun theReplyButtonOpensTheBarAboveTheKeyboardForAReplyToTheThread() {
        openThread { scenario ->
            val before = requests.size
            replyToThread()
            compose.onNodeWithText("回复楼主").assertIsDisplayed()
            assertEquals("no floor to cross out", 0, compose.onAllNodesWithContentDescription("改为回复楼主").fetchSemanticsNodes().size)
            compose.onNodeWithText("#1").assertIsDisplayed()
            compose.waitForIdle()
            assertTrue("the keyboard opens with it", keyboardShown(scenario))
            scenario.onActivity { assertTrue("the text has the focus", box(it)!!.hasFocus()) }
            noScreenStarted(scenario)
            assertEquals("opening asks the forum nothing", emptyList<String>(), requestsSince(before))
        }
    }

    @Test
    fun replyOnAFloorOpensTheBarWithTheFloorInItsChip() {
        openThread { scenario ->
            val before = requests.size
            onFloor(2, "回复")
            compose.onNodeWithText("回复 #2 · user_2").assertIsDisplayed()
            compose.onNodeWithContentDescription("改为回复楼主").assertIsDisplayed()
            noScreenStarted(scenario)
            assertEquals(emptyList<String>(), requestsSince(before))
        }
    }

    @Test
    fun quoteOnAFloorOpensTheBarWithTheQuoteInItsChip() {
        openThread { scenario ->
            val before = requests.size
            onFloor(2, "引用")
            compose.onNodeWithText("引用 #2 · user_2").assertIsDisplayed()
            noScreenStarted(scenario)
            assertEquals(emptyList<String>(), requestsSince(before))
        }
    }

    @Test
    fun crossingOutTheFloorRepliesToTheThreadWithTheSameText() {
        openThread { scenario ->
            onFloor(2, "回复")
            type(scenario, "本来想回复二楼的话")
            val floor = openings(scenario)
            compose.onNodeWithContentDescription("改为回复楼主").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("回复楼主").assertIsDisplayed()
            compose.onNodeWithText("回复 #2 · user_2").assertDoesNotExist()
            assertEquals("本来想回复二楼的话", text(scenario))
            val thread = openings(scenario)
            assertEquals("only the thread's reply is kept, not the floor's", 1, thread.size)
            assertTrue(floor.single() !in thread)

            // It is the thread's draft now, and no longer the floor's: the reply button goes on with it.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            assertEquals("the closed bar's view model is gone", emptySet<String>(), openings(scenario))
            compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("继续写草稿：回复楼主").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("继续写草稿：回复楼主").performClick()
            waitForBar()
            compose.waitUntil(5000) { text(scenario) == "本来想回复二楼的话" }
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            onFloor(2, "回复")
            compose.waitForIdle()
            Thread.sleep(200)
            compose.waitForIdle()
            assertEquals("", text(scenario))
        }
    }

    @Test
    fun sendIsOffUntilThereIsSomethingToSend() {
        openThread { scenario ->
            replyToThread()
            compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
            type(scenario, "   ")
            compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
            type(scenario, "有话要说")
            compose.onNodeWithContentDescription("发送").assertIsEnabled()
            type(scenario, "")
            compose.onNodeWithContentDescription("发送").assertIsNotEnabled()
        }
    }

    /** Sends what the bar has: the forum's editor lists an image the text doesn't show, which goes. */
    private fun sendFromTheBar() {
        compose.onNodeWithContentDescription("发送").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("丢弃图片").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("丢弃图片").performClick()
    }

    @Test
    fun theBarPostsExactlyWhatTheEditorPostsForTheSameFloorAndText() {
        val text = "楼上说得对，我也这么觉得 :)"
        // The editor, opened for floor 2 as the thread opened it before the bar.
        var editorIntent: Intent? = null
        openThread { scenario ->
            onFloor(2, "回复")
            compose.onNodeWithContentDescription("全屏编辑").performClick()
            compose.waitForIdle()
            scenario.onActivity { editorIntent = shadowOf(it).nextStartedActivity }
        }
        val intent = editorIntent!!.apply {
            removeExtra(PostActivity.ARG_TEXT_KEY)
            removeExtra(PostActivity.ARG_CONTINUED_KEY)
        }
        ActivityScenario.launch<PostActivity>(intent).use { editor ->
            compose.waitUntil(5000) { requests.any { "reppost=" in it } && text(editor) != null }
            compose.waitForIdle()
            type(editor, text)
            compose.onNodeWithContentDescription("发表").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("丢弃图片").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("丢弃图片").performClick()
            // The editor closes as it sends: the post goes on without a screen.
            mainLooperUntil { posts.size == 1 }
        }
        val editorPost = requests.last { it.startsWith("POST") }

        // The bar, for the same floor and text.
        openThread { scenario ->
            val before = requests.size
            onFloor(2, "回复")
            type(scenario, text)
            sendFromTheBar()
            mainLooperUntil { posts.size == 2 }
            compose.waitUntil(5000) { !barShows() }
            assertEquals("the editor's form, loaded as it sends, then the post", listOf("GET post.php", "POST post.php"), requestsSince(before).take(2))
        }
        assertEquals("the same address", editorPost, requests.last { it.startsWith("POST") })
        // Field for field, but for the time of posting, which the form always has.
        val form = { body: String -> body.replace(Regex("posttime=\\d+"), "posttime=") }
        assertTrue(posts.all { Regex("posttime=\\d+").containsMatchIn(it) })
        assertEquals("the same form", form(posts[0]), form(posts[1]))
        assertTrue("it quotes the floor as the editor does", "noticeauthor=" in posts[1])
    }

    @Test
    fun aSentReplyClosesTheBarAndTheThreadGoesToItsLatestPostWithNoOtherRequests() {
        answer = { MockResponse().setResponseCode(302).setHeader("Location", "/viewthread.php?tid=$TID&extra=&page=1") }
        openThread { scenario ->
            replyToThread()
            type(scenario, "这是一条快速回复")
            val before = requests.size
            sendFromTheBar()
            compose.waitUntil(5000) { !barShows() }
            assertFalse("the keyboard goes with it", keyboardShown(scenario))
            // The thread says how it went, and shows the new reply, as after the editor.
            compose.waitUntil(10_000) { compose.onAllNodesWithText("发表成功!").fetchSemanticsNodes().isNotEmpty() }
            compose.waitUntil(10_000) { requests.size - before >= 4 }
            compose.waitForIdle()
            Thread.sleep(300)
            compose.waitForIdle()
            assertEquals(
                "the form, the post (which the forum answers with the thread), and the thread's last page",
                listOf("GET post.php", "POST post.php", "GET viewthread.php", "GET redirect.php"),
                requestsSince(before),
            )
            assertEquals(1, posts.size)

            // The draft went with the post: the bar opens empty again, once the message makes way for the button.
            compose.waitUntil(10_000) { compose.onAllNodesWithText("发表成功!").fetchSemanticsNodes().isEmpty() }
            compose.onNodeWithContentDescription("回复").performClick()
            waitForBar()
            compose.waitForIdle()
            Thread.sleep(200)
            compose.waitForIdle()
            assertEquals("", text(scenario))
        }
    }

    @Test
    fun aReplyTheForumAnswersLoggedOutComesBackInTheBarWithTheLoginSheetAndIsNotSentAgain() {
        answer = { page("post/submit-logged-out-synthetic.html") }
        openThread { scenario ->
            replyToThread()
            type(scenario, "写到一半登录过期了")
            val before = requests.size
            sendFromTheBar()
            mainLooperUntil { posts.size == 1 }

            // The bar comes back with the reply, and the login sheet over it.
            compose.waitUntil(10_000) { compose.onAllNodesWithText("登录已过期").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("重新登录后回到刚才的回复。写的内容已经存成草稿，不会丢。").assertIsDisplayed()
            compose.onNodeWithText("登录并继续").assertIsDisplayed()
            assertTrue(barShows())
            compose.waitUntil(5000) { text(scenario) == "写到一半登录过期了" }
            noScreenStarted(scenario)
            assertEquals("the form and the post, and nothing since", listOf("GET post.php", "POST post.php"), requestsSince(before))
            assertEquals(1, posts.size)
        }
    }

    /** As user_3, whose post on the thread page says 内容 4. */
    private fun asUser3(block: () -> Unit) {
        val (username, uid) = settings.username to settings.uid
        settings.username = "user_3"
        settings.uid = "200003"
        try {
            block()
        } finally {
            settings.username = username
            settings.uid = uid
        }
    }

    /** Sends [text] from the bar, which the forum answers with a 502: the card shows, and nothing more is asked. */
    private fun sendIntoA502(scenario: ActivityScenario<ThreadScreenActivity>, text: String) {
        replyToThread()
        type(scenario, text)
        val before = requests.size
        sendFromTheBar()
        mainLooperUntil { posts.size == 1 }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("回复可能没有发出").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("论坛返回 502，回复可能已经发出，也可能没有。内容已经存到草稿，不会丢。").assertIsDisplayed()
        compose.onNodeWithText("点“重发”会先看一眼帖子最后一页：已经发出就不再发，没发出才重发。").assertIsDisplayed()
        compose.onNodeWithText("清除网络缓存后重发").assertIsDisplayed()
        compose.waitForIdle()
        Thread.sleep(300)
        compose.waitForIdle()
        assertEquals("the form and the post, and nothing by itself", listOf("GET post.php", "POST post.php"), requestsSince(before))
    }

    @Test
    fun aReplyAnswered502ThatHadGoneOutIsFoundAndNotSentAgain() = asUser3 {
        answer = { MockResponse().setResponseCode(502) }
        openThread { scenario ->
            sendIntoA502(scenario, "内容 4")
            val before = requests.size

            compose.onNodeWithText("重发").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("刚才的回复其实已经发出了，没有再发一次。草稿已经删除。").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("回复可能没有发出").assertDoesNotExist()
            compose.waitUntil(10_000) { requests.size - before >= 2 }
            compose.waitForIdle()
            assertEquals(
                "one look at the last page, then the thread shows it as after any post",
                listOf("GET redirect.php", "GET redirect.php"),
                requestsSince(before),
            )
            assertEquals("not sent again", 1, posts.size)
        }
    }

    @Test
    fun aReplyAnswered502ThatHadNotGoneOutIsLookedForOnceThenSentOnce() = asUser3 {
        var answers = 0
        answer = {
            if (answers++ == 0) MockResponse().setResponseCode(502)
            else MockResponse().setResponseCode(302).setHeader("Location", "/viewthread.php?tid=$TID&extra=&page=1")
        }
        openThread { scenario ->
            sendIntoA502(scenario, "这条回复还没有发出")
            val before = requests.size

            compose.onNodeWithText("重发").performClick()
            compose.waitUntil(10_000) { compose.onAllNodesWithText("发表成功!").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("回复可能没有发出").assertDoesNotExist()
            compose.waitUntil(10_000) { requests.size - before >= 4 }
            compose.waitForIdle()
            assertEquals(
                "one look, one post (which the forum answers with the thread), and the thread's last page",
                listOf("GET redirect.php", "POST post.php", "GET viewthread.php", "GET redirect.php"),
                requestsSince(before),
            )
            assertEquals(2, posts.size)
        }
    }

    @Test
    fun expandingCarriesTheFloorAndTextIntoTheEditor() {
        var started: Intent? = null
        openThread { scenario ->
            onFloor(2, "引用")
            type(scenario, "引用一下再多写几句")
            val before = requests.size
            compose.onNodeWithContentDescription("全屏编辑").performClick()
            compose.waitForIdle()
            assertFalse("the bar closes", barShows())
            scenario.onActivity { started = shadowOf(it).nextStartedActivity }
            assertEquals(emptyList<String>(), requestsSince(before))
        }
        val intent = started!!
        assertEquals(PostActivity::class.java.name, intent.component?.className)
        assertEquals(PostHelper.MODE_QUOTE_POST, intent.getIntExtra(PostActivity.ARG_MODE_KEY, -1))
        assertEquals(listOf(2, "user_2", "引用一下再多写几句"), listOf(
            intent.getIntExtra(PostActivity.ARG_FLOOR_KEY, -1),
            intent.getStringExtra(PostActivity.ARG_FLOOR_AUTHOR_KEY),
            intent.getStringExtra(PostActivity.ARG_TEXT_KEY),
        ))
        assertTrue(intent.getStringExtra(PostActivity.ARG_QUOTE_TEXT_KEY)!!.startsWith("内容 2"))
        assertFalse("the editor loads its own form", intent.getBooleanExtra(PostActivity.ARG_QUICK_KEY, false))

        ActivityScenario.launch<PostActivity>(intent).use { editor ->
            compose.waitUntil(5000) { compose.onAllNodesWithText("引用 2# user_2").fetchSemanticsNodes().isNotEmpty() }
            compose.waitForIdle()
            Thread.sleep(200)
            compose.waitForIdle()
            assertEquals("引用一下再多写几句", text(editor))
            assertEquals("it goes on from the bar, so there is nothing to tell", 0, compose.onAllNodesWithText("已恢复上次的草稿").fetchSemanticsNodes().size)
        }
        assertTrue("nothing is sent", posts.isEmpty())
    }

    @Test
    fun theDraftIsKeptWhenTheBarClosesAndComesBackWhenItOpens() {
        openThread { scenario ->
            onFloor(2, "回复")
            type(scenario, "还没写完的回复")
            // Back closes the bar, not the thread.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            assertFalse(barShows())
            scenario.onActivity { assertFalse("the thread stays", it.isFinishing) }

            onFloor(2, "回复")
            compose.waitUntil(5000) { text(scenario) == "还没写完的回复" }

            // A tap on the thread closes it too, and opens nothing.
            compose.onNodeWithText("#2").performClick()
            compose.waitForIdle()
            assertFalse(barShows())
            noScreenStarted(scenario)
            onFloor(2, "回复")
            compose.waitUntil(5000) { text(scenario) == "还没写完的回复" }
        }
        assertTrue("nothing is sent", posts.isEmpty())
    }

    @Test
    fun aThreadWithAnUnsentReplyToAFloorOpensWithItAndTheButtonGoesOnWithIt() {
        // Left last time: a reply to floor 2 with a picture.
        val thumb = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val text = "还没写完\n[attachimg]9000001[/attachimg]\n"
        ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings).saveDraftInBackground(
            Draft(
                PostHelper.MODE_REPLY_POST, 2, TID, "74973481", 1, 2, "user_2", "内容 2", "", text, null,
                listOf(DraftImage("9000001", DraftImage.encode(thumb))),
            ),
        ).joinBlocking()
        openThread { scenario ->
            val before = requests.size
            compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("继续写草稿：回复 #2").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("回复").assertDoesNotExist()
            compose.onNodeWithText("草稿").assertIsDisplayed()

            compose.onNodeWithContentDescription("继续写草稿：回复 #2").performClick()
            waitForBar()
            compose.onNodeWithText("回复 #2 · user_2").assertIsDisplayed()
            compose.waitUntil(5000) { text(scenario) == text }
            scenario.onActivity {
                val shown = box(it)!!.text!!
                assertEquals("the picture is back in the text, as 图片 1", 1, shown.getSpans(0, shown.length, ImageBlockSpan::class.java).single().number)
            }
            noScreenStarted(scenario)
            assertEquals("the draft is on the phone: nothing is asked of the forum", emptyList<String>(), requestsSince(before))
        }
        assertTrue("nothing is sent", posts.isEmpty())
    }

    @Test
    fun anUnsentReplyToTheThreadKeepsItsTitleAndForumAndTheButtonGoesOnWithIt() {
        openThread { scenario ->
            replyToThread()
            type(scenario, "写给楼主的")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("继续写草稿：回复楼主").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("草稿").assertDoesNotExist()

            val draft = runBlocking { ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings).latestReply(TID) }!!
            assertEquals(listOf("写给楼主的", "主题 1"), listOf(draft.content, draft.threadTitle))
            assertEquals(HiUtils.getForumByFid(draft.fid)?.name, draft.forumName)

            compose.onNodeWithContentDescription("继续写草稿：回复楼主").performClick()
            waitForBar()
            compose.onNodeWithText("回复楼主").assertIsDisplayed()
            compose.waitUntil(5000) { text(scenario) == "写给楼主的" }
        }
        assertTrue("nothing is sent", posts.isEmpty())
    }

    @Test
    fun theBarAndItsTextSurviveARotation() {
        openThread { scenario ->
            onFloor(2, "引用")
            type(scenario, "转过来再写")
            scenario.recreate()
            compose.waitUntil(10_000) { compose.waitForIdle(); barShows() }
            compose.onNodeWithText("引用 #2 · user_2").assertIsDisplayed()
            compose.waitUntil(5000) { text(scenario) == "转过来再写" }
            assertEquals("the same post, kept over the rotation", 1, openings(scenario).size)
        }
        assertTrue("nothing is sent", posts.isEmpty())
    }

    @Test
    fun theFloatingRowMakesWayWhileTheBarIsOpen() {
        openThread { scenario ->
            compose.onNodeWithContentDescription("跳到第一楼").assertIsDisplayed()
            replyToThread()
            compose.onNodeWithContentDescription("跳到第一楼").assertDoesNotExist()
            compose.onNodeWithContentDescription("跳到最新回复").assertDoesNotExist()
            compose.onNodeWithContentDescription("回复").assertDoesNotExist()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithContentDescription("回复").assertIsDisplayed()
            compose.onNodeWithContentDescription("跳到第一楼").assertIsDisplayed()
        }
    }

    @Test
    fun theSmileysTakeTheKeyboardsPlaceAndBackGivesItBack() {
        openThread { scenario ->
            replyToThread()
            compose.waitForIdle()
            compose.onNodeWithContentDescription("表情").performClick()
            compose.onNodeWithTag(QUICK_REPLY_SMILEYS_TAG).assertIsDisplayed()
            assertFalse(keyboardShown(scenario))

            // A smiley goes into the text.
            compose.onAllNodesWithContentDescription(":)").onFirst().performClick()
            assertEquals(":)", text(scenario))

            compose.onNodeWithContentDescription("键盘").performClick()
            compose.onNodeWithTag(QUICK_REPLY_SMILEYS_TAG).assertDoesNotExist()
            assertTrue(keyboardShown(scenario))

            // With the smileys open, Back closes them first, then the bar.
            compose.onNodeWithContentDescription("表情").performClick()
            compose.waitForIdle()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithTag(QUICK_REPLY_SMILEYS_TAG).assertDoesNotExist()
            assertTrue(barShows())
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            assertFalse(barShows())
        }
    }

    /** The screen as it is, for the pull request: under `build/screenshots/quick-reply/`. */
    private fun capture(name: String) {
        compose.waitForIdle()
        // Past the ripples of the taps before.
        compose.mainClock.advanceTimeBy(2000)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val file = File("build/screenshots/quick-reply/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue(file.length() > 0)
    }

    private fun screenshots(theme: String) {
        openThread { scenario ->
            onFloor(2, "回复")
            type(scenario, "楼上说得对 :)")
            capture("reply-to-floor-$theme")
            compose.onNodeWithContentDescription("改为回复楼主").performClick()
            compose.waitForIdle()
            type(scenario, "")
            capture("reply-to-thread-$theme")
            compose.onNodeWithContentDescription("表情").performClick()
            capture("smileys-$theme")
        }
    }

    @Test
    fun screenshotsInTheLightTheme() = screenshots("light")

    @Test
    @Config(qualifiers = "w411dp-h891dp-night")
    fun screenshotsInTheDarkTheme() = screenshots("dark")

    private companion object {
        const val TID = "3478387"

        /** The forum refusing a post, as it does one sent too soon after another (written by hand). */
        const val REFUSED = "<html><body><div class=\"alert_info\"><p>对不起，您两次发表间隔少于 30 秒，请不要灌水！</p></div></body></html>"
    }
}
