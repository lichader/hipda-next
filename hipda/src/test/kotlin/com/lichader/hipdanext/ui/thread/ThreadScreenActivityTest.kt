package com.lichader.hipdanext.ui.thread

import android.app.Application
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import java.io.File
import java.nio.charset.Charset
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

/** The thread screen against a forum that serves a real, scrubbed thread page. */
@RunWith(AndroidJUnit4::class)
class ThreadScreenActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val server = MockWebServer()
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        // The fixture is stored as UTF-8; the forum sends GBK, as the page says.
        val page = File("../forum/src/test/resources/fixtures/thread/thread-real.html").readText()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                if (request.path.orEmpty().contains("viewthread.php")) {
                    MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(page.toByteArray(Charset.forName("GBK"))))
                } else {
                    MockResponse().setResponseCode(404)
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
    }

    @Test
    fun theThreadShowsAndGoesIntoTheHistory() {
        ActivityScenario.launch<ThreadScreenActivity>(ThreadScreenActivity.intent(context, TID, "", 0, "", false)).use {
            compose.waitUntil(10_000) { compose.onAllNodesWithText("主题 1").fetchSemanticsNodes().isNotEmpty() }
            // The page is the thread's only, so its last: its 12 posts are the starter's and 11 replies.
            val deadline = System.currentTimeMillis() + 5_000
            while (entry.historyDao().seenReplies[TID] == null && System.currentTimeMillis() < deadline) Thread.sleep(50)
            assertEquals(11, entry.historyDao().seenReplies[TID])
        }
    }

    private companion object {
        const val TID = "3478387"
    }
}
