package com.lichader.hipdanext

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import com.lichader.hipdanext.ui.main.LoginForm
import com.lichader.hipdanext.ui.main.LoginViewModel
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.net.HttpCookie
import java.net.URI
import java.nio.charset.Charset
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Switching between saved accounts on the main screen, against a forum serving real pages. Each request records the
 * session cookie it carried, so the test sees which account asked.
 */
@RunWith(AndroidJUnit4::class)
class AccountSwitchingTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val settings = SingletonEntryPoint.get().settings()
    private val server = MockWebServer()

    /** What the screen asked the forum for, in order, each as `path auth`. */
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String

    /** The app's cookie store; the test reaches it as ListAndThreadTest does. */
    private val store: PersistentCookieStore by lazy {
        val helper = SingletonEntryPoint.get().okHttpHelper()
        helper.javaClass.getDeclaredField("mCookiestore").apply { isAccessible = true }.get(helper) as PersistentCookieStore
    }

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val auth = Regex("cdb_auth=\"?(\\w+)").find(request.getHeader("Cookie").orEmpty())?.groupValues?.get(1)
                requested += "$path $auth"
                return when {
                    "forumdisplay.php" in path -> page("threads/forumdisplay-real.html")
                    "my.php?item=favorites" in path -> page("lists/favorites-real.html")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        forumServer = settings.forumServer
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        // The blacklist counts as synced just now, so start-up sends nothing for it.
        settings.setBlacklistSyncTime()

        // user_b's session was put away when the user last switched from it; user_c's wasn't kept.
        signIn("user_b", "100002", "auth_b")
        store.putAway("100002")
        signIn("user_c", "100003", null)
        signIn("user_a", "100001", "auth_a")
    }

    @After
    fun tearDown() {
        settings.forumServer = forumServer
        server.shutdown()
    }

    /** Makes [username] the current, saved account, with the forum's session cookie [auth] if any. */
    private fun signIn(username: String, uid: String, auth: String?) {
        settings.username = username
        settings.uid = uid
        settings.secQuestion = "2"
        settings.saveCurrentProfile()
        store.removeAll()
        if (auth != null) {
            store.add(URI.create(server.url("/").toString()), HttpCookie("cdb_auth", auth).apply { path = "/"; domain = server.hostName })
        }
    }

    /** A fixture as the forum sends it, in GBK, its pictures from nowhere. */
    private fun page(fixture: String): MockResponse {
        val text = File("../forum/src/test/resources/fixtures/$fixture").readText().replace(HiUtils.ImageHost, TestSetup.NOWHERE)
        return MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForRequests(count: Int) = compose.waitUntil(10_000) { requested.size >= count }

    private fun tab(label: String) = compose.onNode(hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))

    private fun choose(username: String) {
        compose.onNodeWithContentDescription("我的账号").performClick()
        compose.onNode(hasText(username) and hasAnyAncestor(isPopup())).performClick()
    }

    @Test
    fun anAccountWithItsSessionKeptIsSwitchedToAndThePageShownLoadsOnceForIt() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            tab("收藏").performClick()
            waitFor("全部 · 71")
            assertEquals(requested.toString(), listOf("auth_a"), requested.map { it.substringAfter(' ') }.distinct())
            requested.clear()

            choose("user_b")
            waitForRequests(3)
            compose.waitForIdle()

            assertEquals("user_b", settings.username)
            assertEquals("100002", settings.uid)
            assertEquals(
                "the threads and the page shown, once each, and the blacklist as after a login; no login",
                listOf(
                    "/forum/forumdisplay.php?fid=2&page=1 auth_b",
                    "/forum/my.php?item=favorites&type=thread auth_b",
                    "/forum/pm.php?action=viewblack auth_b",
                ),
                requested.sorted(),
            )
            scenario.onActivity {
                assertEquals(null, ViewModelProvider(it)[LoginViewModel::class.java].form.value)
            }

            // And back: user_a's session was put away as the user left it.
            requested.clear()
            choose("user_a")
            waitForRequests(3)
            compose.waitForIdle()
            assertEquals("user_a", settings.username)
            assertTrue(requested.toString(), requested.all { it.endsWith(" auth_a") } && requested.none { "logging.php" in it })
        }
    }

    @Test
    fun aRemovedAccountLeavesTheMenuWithItsSession() {
        ActivityScenario.launch(MainScreenActivity::class.java).use {
            waitFor("主题 3")
            requested.clear()

            compose.onNodeWithContentDescription("我的账号").performClick()
            compose.onNodeWithContentDescription("移除 user_b").performClick()
            compose.onNodeWithText("移除").performClick()

            assertNull(settings.getProfile("user_b"))
            assertTrue("its session went too", store.putAwayCookies("100002").isEmpty())
            assertEquals("the current account stays", "user_a", settings.username)
            compose.onNodeWithContentDescription("我的账号").performClick()
            compose.onNode(hasText("user_b") and hasAnyAncestor(isPopup())).assertDoesNotExist()
            compose.onNode(hasText("user_c") and hasAnyAncestor(isPopup())).assertExists()
            assertEquals("no request", emptyList<String>(), requested.toList())
        }
    }

    @Test
    fun anAccountWithoutItsSessionOpensTheLoginSheetForIt() {
        ActivityScenario.launch(MainScreenActivity::class.java).use { scenario ->
            waitFor("主题 3")
            requested.clear()

            choose("user_c")
            compose.waitForIdle()

            scenario.onActivity {
                assertEquals(
                    "the sheet, with the account and its question, and no password",
                    LoginForm(username = "user_c", question = "2"),
                    ViewModelProvider(it)[LoginViewModel::class.java].form.value,
                )
            }
            assertEquals("nothing changed yet", "user_a", settings.username)
            assertEquals("no request", emptyList<String>(), requested.toList())
        }
    }
}
