package com.lichader.hipdanext.ui.post

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.ui.test.onAllNodesWithText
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
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.DraftImage
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.testing.joinBlocking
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * The post editor against a forum that serves the captured editor pages. It never posts: the forum here refuses
 * anything but reading an editor, and each test checks that nothing was sent.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorScreenTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val sent = CopyOnWriteArrayList<String>()

    /** The image uploads asked of the forum, which refuses each. */
    private val uploads = CopyOnWriteArrayList<String>()
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if ("operation=upload" in path) {
                    uploads += path
                    return MockResponse().setResponseCode(502)
                }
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
        settings.forumServer = server.url("/").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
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

    private fun uploading(scenario: ActivityScenario<PostActivity>): Boolean {
        var uploading = true
        scenario.onActivity { uploading = it.viewModel().state.value.upload != null }
        return uploading
    }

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

    private fun text(scenario: ActivityScenario<PostActivity>): String {
        var text = ""
        scenario.onActivity { text = textBox(it).text.toString() }
        return text
    }

    /** Waits until the text box holds [expected], as the editor fills it from its draft. */
    private fun waitForText(scenario: ActivityScenario<PostActivity>, expected: String) {
        compose.waitUntil(5000) {
            compose.waitForIdle()
            text(scenario) == expected
        }
    }

    /** Saves [draft] in the app's drafts, as an earlier editor did. */
    private fun saveDraft(draft: Draft) {
        ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings).saveDraftInBackground(draft).joinBlocking()
    }

    /** The text of the draft of [key] in the app's drafts, null if there is none. */
    private fun storedDraft(key: String): String? = ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), settings).readDraft(key)?.content

    /** Waits until the editor, as it went, saved [expected] as the draft of [key], or deleted it if null. */
    private fun waitForDraft(key: String, expected: String?) {
        compose.waitUntil(5000) { storedDraft(key) == expected }
    }

    /** A reply to thread [tid], the thread [intent] replies to unless another is given. */
    private fun reply(content: String, tid: String = "3000001", images: List<DraftImage> = emptyList()) =
        Draft(PostHelper.MODE_REPLY_THREAD, 2, tid, null, 0, 0, null, null, "", content, null, images)

    @Test
    fun anEditorReopenedAfterTheSessionExpiredShowsTheLoginSheetOverThePost() {
        saveDraft(reply("写到一半登录过期了"))
        val intent = intent(PostHelper.MODE_REPLY_THREAD).putExtras(PostActivity.afterSessionExpired(Bundle()))
        ActivityScenario.launch<PostActivity>(intent).use { scenario ->
            compose.waitUntil(5000) { compose.onAllNodesWithText("登录已过期").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("重新登录后回到刚才的回复。写的内容已经存成草稿，不会丢。").assertIsDisplayed()
            compose.onNodeWithText("登录并继续").assertIsNotEnabled()
            waitForText(scenario, "写到一半登录过期了")
            assertEquals("nothing is asked of the forum before the login", 0, server.requestCount)
        }
    }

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
    fun leavingKeepsWhatWasWrittenWithoutAsking() {
        val key = reply("").key
        // Back.
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            write(scenario, "写了一半的回复")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("保存草稿？").assertDoesNotExist()
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        waitForDraft(key, "写了一半的回复")
        // The top bar's 返回.
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, "写了一半的回复")
            write(scenario, "写了一半的回复，又写了一句")
            compose.onNodeWithContentDescription("返回").performClick()
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        waitForDraft(key, "写了一半的回复，又写了一句")
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, "写了一半的回复，又写了一句")
            compose.onNodeWithText("已恢复上次的草稿").assertIsDisplayed()
        }
    }

    @Test
    fun leavingWithNothingWrittenKeepsNoDraft() {
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue("nothing written: it just goes", it.isFinishing) }
        }
        assertNull("and none is kept", storedDraft(reply("").key))
    }

    @Test
    fun clearingADraftsTextBeforeLeavingDeletesIt() {
        saveDraft(reply("不想发了"))
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, "不想发了")
            write(scenario, "")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        waitForDraft(reply("").key, null)
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.waitForIdle()
            assertEquals("", text(scenario))
            compose.onNodeWithText("已恢复上次的草稿").assertDoesNotExist()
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
    fun aDraftKeptOnLeavingComesBackWhenTheEditorOpensAgain() {
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            write(scenario, "写了一半的回复")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue(it.isFinishing) }
        }
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, "写了一半的回复")
            compose.onNodeWithText("已恢复上次的草稿").assertIsDisplayed()

            // 清空 starts afresh, and the draft is gone.
            compose.onNodeWithText("清空").performClick()
            waitForText(scenario, "")
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            scenario.onActivity { assertTrue("nothing to keep: it just goes", it.isFinishing) }
        }
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.waitForIdle()
            assertEquals("", text(scenario))
            compose.onNodeWithText("已恢复上次的草稿").assertDoesNotExist()
        }
    }

    @Test
    fun aDraftComesBackOnlyForItsPost() {
        saveDraft(reply("回复这一帖的草稿"))
        launch(PostHelper.MODE_QUOTE_POST).use { scenario ->
            compose.waitForIdle()
            assertEquals("", text(scenario))
            compose.onNodeWithText("已恢复上次的草稿").assertDoesNotExist()
        }
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario -> waitForText(scenario, "回复这一帖的草稿") }
    }

    @Test
    fun aRestoredDraftsImagesShowAsTheyDidWhenUploaded() {
        val thumb = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val text = "看图\n[attachimg]9000001[/attachimg]\n"
        saveDraft(reply(text, images = listOf(DraftImage("9000001", DraftImage.encode(thumb)))))
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, text)
            // The thumbnail and the block in the text both say 图片 1; the text keeps the code.
            compose.onNodeWithContentDescription("图片 1").assertIsDisplayed()
            fun block(scenario: ActivityScenario<PostActivity>) = scenario.onActivity {
                val shown = textBox(it).text!!
                val block = shown.getSpans(0, shown.length, ImageBlockSpan::class.java).single()
                assertEquals(listOf(3, 33, 1), listOf(shown.getSpanStart(block), shown.getSpanEnd(block), block.number))
            }
            block(scenario)
            // A rotation or a dark mode switch keeps it.
            scenario.recreate()
            waitForText(scenario, text)
            block(scenario)
        }
    }

    @Test
    fun recreationKeepsARestoredDraft() {
        saveDraft(reply("上次的回复"))
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            waitForText(scenario, "上次的回复")
            scenario.recreate()
            waitForText(scenario, "上次的回复")
        }
    }

    @Test
    fun anEarlierDraftComesBack() {
        saveDraft(reply("上次没发出去的草稿", tid = "3000009"))
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            compose.onNodeWithContentDescription("更多").performClick()
            compose.onNodeWithText("恢复输入内容").performClick()
            compose.waitUntil(5000) { compose.onAllNodes(hasText("上次没发出去的草稿")).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("上次没发出去的草稿").performClick()
            compose.waitForIdle()
            scenario.onActivity { assertEquals("上次没发出去的草稿", textBox(it).text.toString()) }
        }
    }

    @Test
    fun anImageThatFailedToUploadIsSentAgainOnlyWhenTapped() {
        val image = File.createTempFile("photo", ".png").apply {
            Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
                .compress(Bitmap.CompressFormat.PNG, 100, outputStream())
            deleteOnExit()
        }
        launch(PostHelper.MODE_REPLY_THREAD).use { scenario ->
            scenario.onActivity { it.viewModel().uploadImages(listOf(Uri.fromFile(image))) }
            compose.waitUntil(10000) { compose.onAllNodesWithText("失败 · 重试").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("压缩").assertIsDisplayed()
            compose.onNodeWithText("原图").assertIsDisplayed()
            compose.waitForIdle()
            assertEquals("no upload goes again by itself", 1, uploads.size)

            compose.onNodeWithText("原图").performClick()
            assertTrue(settings.isUploadOriginal)
            compose.onNodeWithContentDescription("图片上传失败，点一下重试").performClick()
            compose.waitUntil(10000) { uploads.size == 2 }
            scenario.onActivity { assertTrue(it.viewModel().state.value.originalImages) }
            compose.waitUntil(10000) { !uploading(scenario) }
            compose.onNodeWithText("失败 · 重试").assertIsDisplayed()
            assertEquals(2, uploads.size)
        }
        settings.isUploadOriginal = false
    }
}
