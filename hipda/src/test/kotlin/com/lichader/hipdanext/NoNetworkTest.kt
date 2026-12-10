package com.lichader.hipdanext

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.threads.FileThreadListCache
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.nio.charset.Charset
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowNetworkInfo

/**
 * Without a network the thread list shows the first page saved last time, under a banner that says when it was
 * loaded, and asks the forum nothing until the user taps 重试.
 */
@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION")
class NoNetworkTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String
    private lateinit var uid: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        val list = File("../forum/src/test/resources/fixtures/threads/forumdisplay-real.html").readText()
            .replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return if ("forumdisplay.php" in path) {
                    MockResponse().setHeader("Content-Type", "text/html; charset=gbk")
                        .setBody(Buffer().write(list.toByteArray(Charset.forName("GBK"))))
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        uid = settings.uid.orEmpty()
        settings.uid = "200001"
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        settings.lastForumId = HiUtils.FID_DISCOVERY
        settings.setThreadTypeId(HiUtils.FID_DISCOVERY, "")
        shadowOf(connectivity).setActiveNetworkInfo(null)
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        settings.uid = uid
        File(context.cacheDir, "thread-lists").deleteRecursively()
        server.shutdown()
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun requests() = requested.count { "forumdisplay.php" in it }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun theSavedListShowsUnderTheBannerAndOnlyATapAsksAgain() {
        runBlocking { FileThreadListCache(context, settings).save(HiUtils.FID_DISCOVERY, "", listOf(thread()), emptyList()) }

        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("没有网络")
            compose.onNodeWithText("保存的帖子").assertExists()
            compose.onNodeWithText("加载的内容", substring = true).assertExists()
            compose.waitForIdle()
            assertEquals("nothing asked without a network", 0, requests())

            shadowOf(connectivity).setActiveNetworkInfo(
                ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, ConnectivityManager.TYPE_WIFI, 0, true, NetworkInfo.State.CONNECTED),
            )
            compose.onNodeWithText("重试").performClick()
            waitFor("主题 3")
            assertEquals("one tap, one request", 1, requests())
            compose.onNodeWithText("没有网络").assertDoesNotExist()
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun withNothingSavedThePageSaysThereIsNoNetwork() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("手机没有连上网络")
            compose.waitForIdle()
            assertEquals(0, requests())
        }
    }

    private fun thread() = ThreadSummary(
        tid = "3000001", title = "保存的帖子", titleColor = null, type = null, isNew = false, sticky = false, poll = false,
        author = "user_1", authorId = "200002", timeCreate = "2026-12-5", timeUpdate = null, replyCount = "1",
        viewCount = "2", lastPost = "user_1", withPictures = false, maxPage = 1,
    )
}
