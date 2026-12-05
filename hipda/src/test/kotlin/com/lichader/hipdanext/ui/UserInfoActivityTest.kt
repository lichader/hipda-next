package com.lichader.hipdanext.ui

import android.app.Application
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.utils.HiUtils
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
import java.io.File
import java.nio.charset.Charset
import java.util.concurrent.CopyOnWriteArrayList

/** 用户信息 against a forum that serves a real, scrubbed profile page. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class UserInfoActivityTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val asked = CopyOnWriteArrayList<String>()

    // The fixture is stored as UTF-8; the forum sends GBK, as the page says. Its avatar goes nowhere: no test asks the
    // forum's image server for it.
    private val page = File("../forum/src/test/resources/fixtures/user/profile-online-real.html").readText()
        .replace(HiUtils.ImageHost, TestSetup.NOWHERE)

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                asked += request.path.orEmpty()
                return if (request.path.orEmpty().contains("space.php")) {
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

    private fun intent(uid: String = "100002") = Intent(context, UserInfoActivity::class.java)
        .putExtra(UserInfoActivity.ARG_UID, uid)
        .putExtra(UserInfoActivity.ARG_USERNAME, "给定的名字")

    private fun waitForProfile() = compose.waitUntil(10_000) {
        compose.waitForIdle()
        compose.onAllNodesWithText("UID: 100002").fetchSemanticsNodes().isNotEmpty() &&
            compose.onAllNodesWithText("user_1").fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun theProfileLoadsWithOneRequestAndSurvivesRecreation() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use { scenario ->
            // The name from the intent shows only until the profile loads, which the test server may already have
            // answered by now, so it isn't checked here.
            waitForProfile()
            compose.onNodeWithText("目前在线").assertIsDisplayed()
            compose.onNodeWithText("注册日期").assertIsDisplayed()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            compose.onNodeWithText("100").assertIsDisplayed()
            assertEquals("one page load per open", listOf("/forum/space.php?uid=100002"), asked.toList())

            scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("user_1").assertIsDisplayed()
            compose.onNodeWithText("2000-1-1").assertIsDisplayed()
            assertEquals("recreation does not load it again", 1, asked.size)
        }
    }

    @Test
    fun sendingAMessageOpensTheConversation() {
        ActivityScenario.launch<UserInfoActivity>(intent()).use {
            waitForProfile()
            compose.onNodeWithText("发短消息").performClick()
            val started = shadowOf(context).nextStartedActivity
            assertEquals(SmsActivity::class.java.name, started.component?.className)
            assertEquals("100002", started.getStringExtra(SmsActivity.ARG_UID))
            assertEquals("user_1", started.getStringExtra(SmsActivity.ARG_AUTHOR))
        }
    }
}
