package com.lichader.hipdanext

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isToggleable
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** 收藏's sheet on a phone, against a forum serving the real favorites and attention pages: what each choice sends. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SavedSheetTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val gbk = Charset.forName("GBK")
    private lateinit var forumServer: String

    /** The changes the forum was asked for, in order: a method and the path without its address, with a form's fields. */
    private val writes = java.util.Collections.synchronizedList(mutableListOf<String>())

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
                    // The forum's replies to adding and removing; the attention list answers the same way.
                    "action=add" in path -> page("favorites/add-real.xml").also { writes += "GET " + path.substringAfter("/forum/") }
                    "action=remove" in path -> page("favorites/remove-real.xml").also { writes += "GET " + path.substringAfter("/forum/") }
                    request.method == "POST" -> {
                        writes += "POST " + path.substringAfter("/forum/") + " " + URLDecoder.decode(request.body.readString(gbk), "GBK")
                        page("lists/favorites-real.html")
                    }
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    "my.php?item=attention" in path -> page("lists/attention-real.html")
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

    private fun waitForWrites(count: Int) = compose.waitUntil(10_000) { compose.waitForIdle(); writes.size >= count }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun reminder() = compose.onNode(hasText("有新回复时提醒") and isToggleable())

    private fun ActivityScenario<MainScreenActivity>.openFavorites() {
        waitFor("主题 3")
        tab("收藏").performClick()
        waitFor("全部 · 71")
    }

    @Test
    fun aReminderTurnedOnAndOffForASavedThreadIsOneRequestEach() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            val requests = server.requestCount
            compose.onNodeWithText("主题 1").performTouchInput { longClick() }
            waitFor("打开最后一页")
            assertEquals("the sheet asks the forum for nothing", requests, server.requestCount)

            reminder().assertIsOff().performClick()
            waitForWrites(1)
            // Once the forum took it, the row has a bell.
            compose.waitUntil(10_000) {
                compose.onAllNodes(hasText("主题 1") and hasContentDescription("有新回复时提醒")).fetchSemanticsNodes().isNotEmpty()
            }
            reminder().assertIsOn().performClick()
            waitForWrites(2)
            compose.waitForIdle()

            assertEquals(
                listOf(
                    "GET my.php?item=attention&action=add&inajax=1&ajaxtarget=favorite_msg&tid=3101657",
                    "GET my.php?item=attention&action=remove&inajax=1&ajaxtarget=favorite_msg&tid=3101657",
                ),
                writes,
            )
            assertEquals("nothing else", requests + 2, server.requestCount)
            // 全部 stays as it was.
            compose.onNodeWithText("全部 · 71").assertExists()
        }
    }

    @Test
    fun unsavingIsTheFavoritesFormAndTheRowLeaves() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            compose.onNodeWithText("主题 1").performTouchInput { longClick() }
            waitFor("打开最后一页")
            ShadowToast.reset()
            compose.onNodeWithText("取消收藏").performClick()

            waitForNo("主题 1")
            waitFor("全部 · 70")
            assertEquals(1, writes.size)
            assertTrue(writes.single().startsWith("POST my.php?item=favorites&type=thread favsubmit=true&delete[]=3101657&formhash="))
            assertEquals("已取消收藏", ShadowToast.getTextOfLatestToast().toString())
        }
    }

    @Test
    fun onRemindersUnsavingTakesTheReminderToo() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            scenario.openFavorites()
            compose.onNode(hasText("有提醒") and isToggleable()).performClick()
            waitFor("有提醒 · 5")
            compose.onNodeWithText("主题 1").performTouchInput { longClick() }
            waitFor("打开最后一页")
            reminder().assertIsOn()
            compose.onNodeWithText("取消收藏").performClick()

            waitForWrites(2)
            waitForNo("主题 1")
            assertEquals(
                setOf("POST", "GET my.php?item=attention&action=remove&inajax=1&ajaxtarget=favorite_msg&tid=2586115"),
                writes.map { if (it.startsWith("POST")) "POST" else it }.toSet(),
            )
            assertTrue(writes.first { it.startsWith("POST") }.contains("favsubmit=true&delete[]=2586115"))
        }
    }
}
