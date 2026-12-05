package com.lichader.hipdanext.ui.setting

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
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
import org.robolectric.annotation.Config
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList

/** 黑名单 against a forum that serves a real, scrubbed blacklist page. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class BlacklistActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()

    // The fixture is stored as UTF-8; the forum sends GBK, as the page says.
    private val page = File("../forum/src/test/resources/fixtures/blacklist/viewblack-real.html").readText()

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return if (request.path.orEmpty().contains("viewblack")) {
                    MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
                        .setBody(Buffer().write(page.toByteArray(Charset.forName("GBK"))))
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun theListLoadsWithOneRequestAndSurvivesRecreation() {
        ActivityScenario.launch<BlacklistActivity>(Intent(context, BlacklistActivity::class.java)).use { scenario ->
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                compose.onAllNodesWithText("blocked_user_1").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("移出").assertIsDisplayed()
            assertEquals("one page load per open", listOf("/forum/pm.php?action=viewblack"), asked.toList())

            scenario.recreate()
            // A load started by the recreated screen would show as refreshing until its answer arrives.
            var viewModel: BlacklistViewModel? = null
            scenario.onActivity { viewModel = ViewModelProvider(it)[BlacklistViewModel::class.java] }
            compose.waitUntil(10_000) {
                compose.waitForIdle()
                !viewModel!!.state.value.refreshing
            }
            compose.onNodeWithText("blocked_user_1").assertIsDisplayed()
            assertEquals("recreation does not load it again", 1, asked.size)
        }
    }
}
