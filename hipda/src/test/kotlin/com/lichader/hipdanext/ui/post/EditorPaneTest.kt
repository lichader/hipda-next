package com.lichader.hipdanext.ui.post

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import com.lichader.hipdanext.utils.HiUtils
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
import org.robolectric.annotation.Config

/**
 * Replying from a thread: on a wide window the editor opens beside the thread, on a phone on its own screen. The
 * forum here serves a real thread page and the captured editors, and refuses anything else; nothing is ever sent.
 */
@RunWith(AndroidJUnit4::class)
class EditorPaneTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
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
                return when {
                    "forumdisplay.php" in path -> page("threads/forumdisplay-real.html")
                    "viewthread.php" in path -> page("thread/thread-real.html")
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
        assertTrue("nothing is ever sent: $sent", sent.isEmpty())
    }

    /** A fixture as the forum sends it: the files are UTF-8, the forum's pages GBK. Its pictures load from nowhere. */
    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    private fun openThread(): ActivityScenario<ThreadScreenActivity> =
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).also {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("主题 1").fetchSemanticsNodes().isNotEmpty() }
        }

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

    @Test
    fun theEditorGoesBesideAThreadOnAWideWindow() {
        assertEquals(EditorPlacement.Beside, editorPlacement(WindowLayout.Expanded, 1000.dp))
        assertEquals(EditorPlacement.Beside, editorPlacement(WindowLayout.Large, 880.dp))
        assertEquals("a thread beside the list, too narrow to share", EditorPlacement.Over, editorPlacement(WindowLayout.Expanded, 512.dp))
        assertEquals(EditorPlacement.Below, editorPlacement(WindowLayout.Tabletop, 400.dp))
        assertEquals(450.dp, editorWidth(1000.dp))
        assertEquals(320.dp, editorWidth(600.dp))
        assertEquals(480.dp, editorWidth(1400.dp))
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun onAWideWindowReplyingOpensTheEditorBesideTheThread() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }

            // Both show: the thread on the left, the editor on the right.
            val editor = compose.onNodeWithText("回复帖子").assertIsDisplayed().getBoundsInRoot()
            val thread = compose.onAllNodesWithText("主题 1")[0].assertIsDisplayed().getBoundsInRoot()
            assertTrue("the editor is beside the thread", editor.left >= thread.right)

            // What is written survives a rotation.
            scenario.onActivity { find(it.window.decorView)!!.setText("边看边回复") }
            compose.waitForIdle()
            scenario.recreate()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { assertEquals("边看边回复", find(it.window.decorView)!!.text.toString()) }
            assertEquals("the same editor, kept over the rotation", 1, openings(scenario).size)

            // With text, Back leaves without asking; it closes the editor, not the thread.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("保存草稿？").assertDoesNotExist()
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            assertEquals("the closed editor's view model is gone", emptySet<String>(), openings(scenario))
            compose.onAllNodesWithText("主题 1")[0].assertIsDisplayed()
            scenario.onActivity { assertTrue("the thread stays", !it.isFinishing) }
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun aDraftKeptInThePaneComesBackWhenItOpensAgain() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { find(it.window.decorView)!!.setText("边看边回复") }
            compose.waitForIdle()
            // Kept without asking.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.onNodeWithText("回复帖子").assertDoesNotExist()

            // The reply button goes on with it.
            compose.waitUntil(5000) { compose.onAllNodesWithContentDescription("继续写草稿：回复楼主").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithContentDescription("继续写草稿：回复楼主").performClick()
            compose.waitUntil(5000) {
                compose.waitForIdle()
                var text: String? = null
                scenario.onActivity { text = find(it.window.decorView)?.text?.toString() }
                text == "边看边回复"
            }
            compose.onNodeWithText("已恢复上次的草稿").assertIsDisplayed()
        }
    }

    /** 回复 on floor [floor]'s actions: on a wide window, its post opens in the editor beside the thread. */
    private fun replyToFloor(floor: Int) {
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(floor)
        compose.onAllNodesWithText("#$floor")[0].performTouchInput { longClick() }
        compose.waitUntil(5000) { compose.onAllNodesWithText("回复").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("回复")[0].performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("回复 $floor#", substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun text(scenario: ActivityScenario<ThreadScreenActivity>): String? {
        compose.waitForIdle()
        var text: String? = null
        scenario.onActivity { text = find(it.window.decorView)?.text?.toString() }
        return text
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun replyingToAFloorWithTheEditorOpenWritesThatPostInIt() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { find(it.window.decorView)!!.setText("给楼主的回复") }
            compose.waitForIdle()

            // The editor goes on to the floor's post, which starts on its own.
            replyToFloor(2)
            compose.waitUntil(5000) { text(scenario) == "" }
            scenario.onActivity { find(it.window.decorView)!!.setText("给二楼的回复") }
            compose.waitForIdle()

            // What was written went to the floor's post: it is kept as its draft.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            replyToFloor(2)
            compose.waitUntil(5000) { text(scenario) == "给二楼的回复" }
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun backWithNothingWrittenClosesTheEditorOnly() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            scenario.onActivity { assertTrue("the thread stays", !it.isFinishing) }
        }
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun closingTheEditorHidesItsKeyboard() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            scenario.onActivity { activity ->
                val box = find(activity.window.decorView)!!
                box.requestFocus()
                activity.getSystemService(InputMethodManager::class.java).showSoftInput(box, 0)
                assertTrue(shadowOf(activity.getSystemService(InputMethodManager::class.java)).isSoftInputVisible)
                activity.onBackPressedDispatcher.onBackPressed()
            }
            compose.waitForIdle()
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            scenario.onActivity { assertFalse(shadowOf(it.getSystemService(InputMethodManager::class.java)).isSoftInputVisible) }
        }
    }

    @Test
    fun onAPhoneReplyingOpensTheQuickReplyBarInsteadOfTheEditor() {
        openThread().use { scenario ->
            compose.onNodeWithContentDescription("回复").performClick()
            compose.waitForIdle()
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            compose.onNodeWithTag(QUICK_REPLY_TAG).assertIsDisplayed()
        }
    }

    private fun openThreadBesideTheList() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("主题 3").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("主题 3").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("内容 1").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun reply() {
        compose.onNodeWithContentDescription("回复").performClick()
        compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
    }

    /** Whether the list shows: its thread 主题 3 is on screen. */
    private fun listShows() = compose.onAllNodesWithText("主题 3").fetchSemanticsNodes().any { node ->
        node.boundsInRoot.width > 0 && node.boundsInRoot.right > 0
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    fun besideTheListTheEditorTakesTheListsPlaceUntilItCloses() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            openThreadBesideTheList()
            reply()
            scenario.onActivity { assertNull("no screen of its own", shadowOf(it).nextStartedActivity) }

            // Two panes: the thread and the editor; the list makes way.
            compose.waitForIdle()
            assertFalse("the list makes way", listShows())
            val editor = compose.onNodeWithText("回复帖子").assertIsDisplayed().getBoundsInRoot()
            val post = compose.onAllNodesWithText("内容 1")[0].assertIsDisplayed().getBoundsInRoot()
            assertTrue("the editor is beside the thread", editor.left >= post.right)

            scenario.recreate()
            compose.waitUntil(5000) { compose.onAllNodesWithText("回复帖子").fetchSemanticsNodes().isNotEmpty() }
            assertFalse("still two panes after a rotation", listShows())

            // The editor closes: the list comes back.
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            assertTrue("the list comes back", listShows())
        }
    }

    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    fun aListTheUserCollapsedStaysCollapsed() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            openThreadBesideTheList()
            compose.onNodeWithContentDescription("列表分隔条").performCustomAccessibilityActionWithLabel("收起列表")
            compose.waitForIdle()
            assertFalse(listShows())

            reply()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
            compose.onNodeWithText("回复帖子").assertDoesNotExist()
            assertFalse("collapsed by the user, it stays so", listShows())
        }
    }

    private companion object {
        const val TID = "3478387"
    }
}
