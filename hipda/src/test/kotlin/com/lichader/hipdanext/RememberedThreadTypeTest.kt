package com.lichader.hipdanext

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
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

/** Each forum remembers the thread type last chosen in it, and opens on it with one request. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class RememberedThreadTypeTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        val discovery = page("threads/forumdisplay-real.html")
        val buyAndSell = page("threads/forumdisplay-bs-real.html")
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return when {
                    "forumdisplay.php?fid=2" in path -> discovery
                    "forumdisplay.php?fid=6" in path -> buyAndSell
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() {
        settings.setForumServer(forumServer)
        server.shutdown()
    }

    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    private fun lists() = requested.filter { "forumdisplay.php" in it }

    private fun typeButton(name: String) = compose.onNode(hasText(name) and isToggleable())

    private fun waitForButton(name: String) =
        compose.waitUntil(10_000) { compose.waitForIdle(); compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }

    private fun open(fid: Int, block: (ActivityScenario<MainScreenActivity>) -> Unit) {
        settings.setLastForumId(fid)
        ActivityScenario.launch(MainScreenActivity::class.java).use(block)
    }

    @Test
    fun chosenTypesAreRememberedPerForumAndAllTypesForgetsThem() {
        open(2) {
            waitForButton("聚会")
            typeButton("聚会").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); settings.getThreadTypeId(2) == "9" }
        }
        open(6) {
            waitForButton("手机")
            assertEquals("another forum is not changed by it", "", settings.getThreadTypeId(6))
            typeButton("手机").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); settings.getThreadTypeId(6) == "1" }
        }
        assertEquals("9", settings.getThreadTypeId(2))
        assertEquals("1", settings.getThreadTypeId(6))

        open(2) {
            waitForButton("全部")
            typeButton("聚会").assertIsOn()
            typeButton("全部").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); settings.getThreadTypeId(2) == "" }
        }
        assertEquals("the other forum keeps its type", "1", settings.getThreadTypeId(6))
    }

    @Test
    fun aForumOpensOnItsRememberedTypeWithOneRequest() {
        settings.setThreadTypeId(6, "3")
        settings.setThreadTypeId(2, "9")
        open(6) {
            waitForButton("笔记本电脑")
            typeButton("笔记本电脑").assertIsOn()
            typeButton("手机").assertIsOff()
            assertEquals(1, lists().size)
            assertTrue(lists().single(), "fid=6" in lists().single() && lists().single().endsWith("typeid=3"))
        }
    }

    @Test
    fun aTypeTheForumNoLongerOffersFallsBackToAllTypesAndIsForgotten() {
        settings.setThreadTypeId(6, "99")
        open(6) {
            compose.waitUntil(10_000) { compose.waitForIdle(); settings.getThreadTypeId(6) == "" && lists().size == 2 }
            waitForButton("全部")
            typeButton("全部").assertIsOn()
            assertTrue(lists()[0], lists()[0].endsWith("typeid=99"))
            assertTrue(lists()[1], !lists()[1].contains("typeid=99"))
        }
    }

    @Test
    fun recreatingTheScreenKeepsTheType() {
        settings.setThreadTypeId(6, "3")
        open(6) { scenario ->
            waitForButton("笔记本电脑")
            typeButton("手机").performClick()
            compose.waitUntil(10_000) { compose.waitForIdle(); settings.getThreadTypeId(6) == "1" }
            val before = lists().size

            scenario.recreate()
            waitForButton("手机")
            typeButton("手机").assertIsOn()
            assertEquals("1", settings.getThreadTypeId(6))
            assertEquals("no new request", before, lists().size)
        }
    }
}
