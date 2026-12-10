package com.lichader.hipdanext.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import net.gotev.cookiestore.okhttp.JavaNetCookieJar
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.CookieManager
import java.net.CookiePolicy

/** Update checks against a local server standing in for GitHub's fixed update.json addresses. */
class UpdateCheckerTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    private fun checker(installed: Int, enabled: Boolean = true, client: OkHttpClient = OkHttpClient()) =
        UpdateChecker(client, installed, enabled) { server.url("/${it.key}/update.json").toString() }

    private fun manifest(
        channel: String = "alpha",
        versionCode: Int = 1360,
        apk: String = "hipda-next-alpha.apk",
        sha256: String = "0123456789abcdef".repeat(4),
    ) = """
        {"channel": "$channel", "version": "2-alpha.$versionCode", "versionCode": $versionCode, "commit": "abc1234",
         "date": "2026-12-03", "apk": "$apk", "size": 4784930, "sha256": "$sha256",
         "notes": [{"versionCode": 1360, "text": "fix: 修复图片错误 (#99)"},
                   {"versionCode": 1356, "text": "feat: 增加夜间模式 (#98)"}]}
    """.trimIndent()

    private fun serve(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private fun check(installed: Int, channel: UpdateChannel = UpdateChannel.ALPHA) =
        runBlocking { checker(installed).check(channel) }

    @Test
    fun aHigherBuildIsAvailableWithTheNotesTheInstalledBuildLacks() {
        serve(manifest())

        val result = check(installed = 1358) as UpdateCheck.Available

        assertEquals(1360, result.manifest.versionCode)
        assertEquals("2-alpha.1360", result.manifest.version)
        assertEquals(listOf(UpdateNote(1360, "fix: 修复图片错误 (#99)")), result.notes)
        assertEquals("/alpha/update.json", server.takeRequest().path)
    }

    @Test
    fun theSameOrALowerBuildIsUpToDate() {
        serve(manifest())
        serve(manifest())

        assertTrue(check(installed = 1360) is UpdateCheck.UpToDate)
        assertTrue(check(installed = 1400) is UpdateCheck.UpToDate)
    }

    @Test
    fun followsGitHubsRedirectToTheFile() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/assets/update.json")))
        serve(manifest())

        assertTrue(check(installed = 1358) is UpdateCheck.Available)
        assertEquals("/alpha/update.json", server.takeRequest().path)
        assertEquals("/assets/update.json", server.takeRequest().path)
    }

    @Test
    fun aMissingManifestIsNotFound() {
        serve("Not Found", code = 404)

        assertEquals(UpdateCheck.Reason.NOT_FOUND, (check(installed = 1358) as UpdateCheck.Unavailable).reason)
    }

    @Test
    fun aServerErrorOrNoConnectionIsANetworkProblem() {
        serve("oops", code = 502)
        assertEquals(UpdateCheck.Reason.NETWORK, (check(installed = 1358) as UpdateCheck.Unavailable).reason)

        server.shutdown()
        assertEquals(UpdateCheck.Reason.NETWORK, (check(installed = 1358) as UpdateCheck.Unavailable).reason)
    }

    @Test
    fun aMalformedOrIncompleteManifestIsInvalid() {
        val bad = listOf(
            "not json",
            "[]",
            manifest().replace("\"sha256\"", "\"sha\""),
            manifest(sha256 = "ABC"),
            manifest(apk = "../hipda-next-alpha.apk"),
            manifest(apk = "hipda-next-alpha.zip"),
            manifest(versionCode = 0),
            manifest().replace("\"notes\": [", "\"notes\": [42, "),
        )
        for (body in bad) {
            serve(body)
            val result = check(installed = 1358)
            assertEquals(body, UpdateCheck.Reason.INVALID, (result as UpdateCheck.Unavailable).reason)
        }
    }

    @Test
    fun anotherChannelsManifestIsInvalid() {
        serve(manifest(channel = "release"))

        assertEquals(UpdateCheck.Reason.INVALID, (check(installed = 1358) as UpdateCheck.Unavailable).reason)
    }

    @Test
    fun debugBuildsNeverAsk() {
        val result = runBlocking { checker(installed = 1, enabled = false).check(UpdateChannel.RELEASE) }

        assertEquals(UpdateCheck.Reason.DEBUG_BUILD, (result as UpdateCheck.Unavailable).reason)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun noCookiesGoToGitHubOrComeBackFromIt() {
        // The app's client keeps the forum's cookies; the update checks must neither send nor store any.
        val cookies = CookieManager(null, CookiePolicy.ACCEPT_ALL)
        val appClient = OkHttpClient.Builder().cookieJar(JavaNetCookieJar(cookies)).build()
        server.enqueue(MockResponse().setBody(manifest()).addHeader("Set-Cookie", "_gh_sess=abc; Path=/"))
        serve(manifest())

        runBlocking {
            checker(installed = 1358, client = appClient).check(UpdateChannel.ALPHA)
            checker(installed = 1358, client = appClient).check(UpdateChannel.ALPHA)
        }

        assertNull(server.takeRequest().getHeader("Cookie"))
        val second = server.takeRequest()
        assertNull(second.getHeader("Cookie"))
        assertEquals("no-cache", second.getHeader("Cache-Control"))
        assertTrue(cookies.cookieStore.cookies.isEmpty())
    }

    @Test
    fun cancellingTheCheckStopsTheRequest() {
        // GitHub doesn't answer: closing the screen doesn't wait for it.
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        runBlocking {
            val check = launch(Dispatchers.Default) { checker(installed = 1358).check(UpdateChannel.ALPHA) }
            withTimeout(10_000) { while (server.requestCount == 0) delay(10) }
            withTimeout(2_000) { check.cancelAndJoin() }
        }
    }
}
