package com.lichader.hipdanext

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.MutableState
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.ui.main.LoginViewModel
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.utils.HiUtils
import java.io.File
import java.net.InetAddress
import java.nio.charset.Charset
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetwork

/**
 * The main screen made again, as after a rotation, asks the forum nothing by itself: not while logged out, and not for
 * the network it already had. No Compose rule here, as the login sheet's window never goes idle under one.
 */
@RunWith(AndroidJUnit4::class)
class MainScreenRecreationTest {

    private val services = SingletonEntryPoint.get()
    private val settings = services.settings()
    private val server = MockWebServer()
    private val requested = java.util.Collections.synchronizedList(mutableListOf<String>())
    private lateinit var forumServer: String

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        server.start()
        // The forum's list as it shows to someone logged out: its header links to no profile.
        val text = File("../forum/src/test/resources/fixtures/threads/forumdisplay-real.html").readText()
            .replace(HiUtils.ImageHost, TestSetup.NOWHERE)
            .replace("space.php", "spacex.php")
        val loggedOut = MockResponse().setHeader("Content-Type", "text/html; charset=gbk").setBody(Buffer().write(text.toByteArray(Charset.forName("GBK"))))
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                requested += path
                return if ("forumdisplay.php" in path) loggedOut else MockResponse().setResponseCode(404)
            }
        }
        forumServer = settings.forumServer
        TestSetup.useForum(server.url("/").toString().trimEnd('/'), TestSetup.NOWHERE)
        settings.username = "someone"
        settings.secQuestion = ""
        settings.forgetSavedPassword()
    }

    @After
    fun tearDown() {
        settings.username = ""
        settings.forumServer = forumServer
        server.shutdown()
    }

    private fun launch() = ActivityScenario.launch(MainScreenActivity::class.java)

    private fun idleUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "timed out; asked $requested" }
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }

    /** Lets whatever the screen would ask for go out, and come back. */
    private fun settle() {
        repeat(25) {
            ShadowLooper.idleMainLooper()
            Thread.sleep(20)
        }
    }

    private fun ActivityScenario<MainScreenActivity>.loggedOut(): Boolean {
        var value = false
        onActivity {
            val state = MainScreenActivity::class.java.getDeclaredField("loggedOut\$delegate").apply { isAccessible = true }.get(it)
            value = (state as MutableState<*>).value as Boolean
        }
        return value
    }

    private fun lists() = requested.count { "forumdisplay.php" in it }

    @Test
    fun loggedOutTheScreenMadeAgainAsksNothingAndOpensNoSheet() {
        launch().use { scenario ->
            idleUntil { scenario.loggedOut() }
            assertEquals(1, lists())
            // The user closes the login sheet.
            scenario.onActivity { ViewModelProvider(it)[LoginViewModel::class.java].close() }

            scenario.recreate()
            settle()

            assertTrue("still logged out", scenario.loggedOut())
            assertEquals("asked nothing again", 1, lists())
            scenario.onActivity { assertNull("no sheet by itself", ViewModelProvider(it)[LoginViewModel::class.java].form.value) }
        }
    }

    @Test
    fun aRotationKeepsTheDnsCacheAndTheNetworkItHadAndOnlyAnotherNetworkClearsIt() {
        val dns = services.cachedDns()
        val connectivity = ApplicationProvider.getApplicationContext<Context>().getSystemService(ConnectivityManager::class.java)
        launch().use { scenario ->
            idleUntil { scenario.loggedOut() }
            dns.remember()

            scenario.recreate()
            settle()
            assertTrue("a rotation keeps it", dns.remembers())

            // The network it had, as the system tells each callback when it is registered.
            shadowOf(connectivity).networkCallbacks.forEach { it.onAvailable(connectivity.activeNetwork!!) }
            assertTrue("no change", dns.remembers())

            shadowOf(connectivity).networkCallbacks.forEach { it.onAvailable(ShadowNetwork.newInstance(4242)) }
            assertFalse("another network", dns.remembers())
            dns.remember()
        }
        assertFalse("leaving the screen clears it", dns.remembers())
    }

    private val CachedDns.cache: MutableMap<String, Any>
        @Suppress("UNCHECKED_CAST")
        get() = CachedDns::class.java.getDeclaredField("mCache").apply { isAccessible = true }.get(this) as MutableMap<String, Any>

    /** Resolves a forum host through a lookup that never leaves the device, so the cache holds it. */
    private fun CachedDns.remember() {
        val entry = Class.forName("com.lichader.hipdanext.okhttp.CachedDns\$Entry").declaredConstructors.single().apply { isAccessible = true }
            .newInstance(listOf(InetAddress.getLoopbackAddress()), Long.MAX_VALUE)
        cache["www" + HiUtils.CookieDomain] = entry
    }

    private fun CachedDns.remembers() = cache.isNotEmpty()
}
