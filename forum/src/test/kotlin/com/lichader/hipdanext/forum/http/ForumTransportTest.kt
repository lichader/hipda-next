package com.lichader.hipdanext.forum.http

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.TestForumConfig
import com.lichader.hipdanext.forum.fixture
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

class ForumTransportTest {

    private val gbk = Charset.forName("GBK")
    private val server = MockWebServer()
    private val config = TestForumConfig()
    private var client = OkHttpClient()
    private val transport get() = ForumTransport(client, config)

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        server.shutdown()
        client.dispatcher.executorService.shutdown()
    }

    private fun url() = server.url("/forum/page.php").toString()

    private fun body(text: String, charset: Charset, contentType: String) =
        MockResponse().setHeader("Content-Type", contentType).setBody(Buffer().writeString(text, charset))

    private inline fun <reified T : ForumException> assertFails(noinline block: suspend () -> Unit): T {
        try {
            runBlocking { block() }
        } catch (e: ForumException) {
            assertTrue("Expected ${T::class.simpleName} but got $e", e is T)
            return e as T
        }
        fail("Expected ${T::class.simpleName}")
        throw AssertionError()
    }

    /** A real page: a fixture, which is kept in UTF-8, as the forum sends it, in GBK. */
    private fun forumPage(path: String, contentType: String) = MockResponse().setHeader("Content-Type", contentType)
        .setBody(Buffer().write(fixture(path).toByteArray(gbk)))

    @Test
    fun charsetInContentTypeComesFirst() = runBlocking {
        val page = "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=gbk\" />黑名单"
        server.enqueue(body("黑名单", gbk, "text/html; charset=GBK"))
        // Even over what the page itself says.
        server.enqueue(body(page, Charsets.UTF_8, "text/html; charset=utf-8"))
        assertEquals("黑名单", transport.get(url()))
        assertEquals(page, transport.get(url()))
    }

    @Test
    fun withoutACharsetInContentTypeThePageSaysWhichItIs() = runBlocking {
        // Real pages, each declaring GBK its own way: a meta http-equiv, in two spellings, and an XML declaration.
        val pages = listOf("lists/notices-empty-real.html", "blacklist/viewblack-real.html", "auth/login-success-real.xml")
        for (page in pages) server.enqueue(forumPage(page, "text/html"))
        for (page in pages) assertEquals(page, fixture(page), transport.get(url()))
    }

    @Test
    fun whatThePageDeclaresComesBeforeItsBytes() = runBlocking {
        // Valid UTF-8, but the page says GBK, so it is read as GBK.
        val bytes = "<meta charset=\"gbk\"><p>黑名单</p>".toByteArray(Charsets.UTF_8)
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody(Buffer().write(bytes)))
        assertEquals(String(bytes, gbk), transport.get(url()))
    }

    @Test
    fun aPageThatSaysNothingIsUtf8IfItsBytesAreElseGbk() = runBlocking {
        server.enqueue(body("<p>黑名单</p>", Charsets.UTF_8, "text/html"))
        server.enqueue(body("<p>黑名单</p>", gbk, "text/html"))
        server.enqueue(MockResponse().setBody(Buffer().write("<p>黑名单</p>".toByteArray(gbk))))
        assertEquals("<p>黑名单</p>", transport.get(url()))
        assertEquals("<p>黑名单</p>", transport.get(url()))
        assertEquals("without any Content-Type", "<p>黑名单</p>", transport.get(url()))
    }

    @Test
    fun anUnknownDeclaredCharsetLeavesItToTheBytes() = runBlocking {
        server.enqueue(body("<meta charset=\"x-unknown\"><p>黑名单</p>", gbk, "text/html"))
        assertEquals("<meta charset=\"x-unknown\"><p>黑名单</p>", transport.get(url()))
    }

    @Test
    fun sendsUserAgentAndBypassesTheCache() = runBlocking {
        server.enqueue(MockResponse())
        transport.get(url())
        val request = server.takeRequest()
        assertEquals("hipda-next test", request.getHeader("User-Agent"))
        assertEquals("no-cache", request.getHeader("Cache-Control"))
    }

    @Test
    fun postEncodesValuesInTheForumCharset() = runBlocking {
        server.enqueue(MockResponse())
        transport.post(url(), linkedMapOf("formhash" to "a1b2c3d4", "user" to "测试"))
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("formhash=a1b2c3d4&user=%B2%E2%CA%D4", request.body.readUtf8())
    }

    @Test
    fun httpErrorStatusBecomesHttpException() {
        server.enqueue(MockResponse().setResponseCode(503))
        val e = assertFails<ForumException.Http> { transport.get(url()) }
        assertEquals(503, e.code)
    }

    @Test
    fun connectionFailureBecomesNetworkException() {
        val url = url()
        server.shutdown()
        assertFails<ForumException.Network> { transport.get(url) }
    }

    @Test
    fun readTimeoutBecomesTimeoutException() {
        client = OkHttpClient.Builder().readTimeout(200, TimeUnit.MILLISECONDS).build()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertFails<ForumException.Timeout> { transport.get(url()) }
    }

    @Test
    fun aFormSentOnceThatNeverConnectedWasNotSent() {
        val url = url()
        server.shutdown()
        val e = assertFails<ForumException.Network> { transport.sendOnce(url, listOf("message" to "内容")) }
        assertEquals(false, e.sent)
    }

    @Test
    fun aFormSentOnceWithNoAnswerMayHaveBeenSent() {
        client = OkHttpClient.Builder().readTimeout(200, TimeUnit.MILLISECONDS).build()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        val e = assertFails<ForumException.Timeout> { transport.sendOnce(url(), listOf("message" to "内容")) }

        assertEquals(true, e.sent)
        assertEquals("the server had the whole form", "message=%C4%DA%C8%DD", server.takeRequest().body.readUtf8())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aFormSentOnceIsNotSentAgainWhenTheConnectionDropsAfterIt() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(MockResponse().setBody("again"))

        val e = assertFails<ForumException.Network> { transport.sendOnce(url(), listOf("message" to "内容")) }

        assertEquals(true, e.sent)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aFormSentOnceIsNotSentAgainWhenTheServerAsksForIt() {
        // OkHttp repeats a request at once for a 503 that says to retry after 0 seconds, unless it may go only once.
        server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
        server.enqueue(MockResponse().setBody("again"))

        val e = assertFails<ForumException.Http> { transport.sendOnce(url(), listOf("message" to "内容")) }

        assertEquals(503, e.code)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aFormSentOnceFollowsTheForumOnToItsPage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/forum/viewthread.php?tid=1"))
        server.enqueue(body("帖子", gbk, "text/html"))

        val fetched = transport.sendOnce(url(), listOf("message" to "内容"))

        assertEquals(listOf("/forum/viewthread.php?tid=1", "帖子"), listOf(fetched.url.substringAfter(server.url("/").toString().removeSuffix("/")), fetched.body))
        assertEquals(listOf("POST", "GET"), listOf(server.takeRequest().method, server.takeRequest().method))
    }

    @Test
    fun cancellingTheCallerCancelsTheHttpCall() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val request = async(Dispatchers.Default, CoroutineStart.UNDISPATCHED) { transport.get(url()) }
        assertNotNull("request never reached the server", server.takeRequest(5, TimeUnit.SECONDS))

        request.cancel()

        val deadline = System.currentTimeMillis() + 5_000
        while (client.dispatcher.runningCallsCount() > 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
        assertEquals(0, client.dispatcher.runningCallsCount())
    }
}
