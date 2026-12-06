package com.lichader.hipdanext.okhttp

import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog
import java.io.IOException

/** The debug network log's lines, as the interceptors and the event listener write them. */
@RunWith(AndroidJUnit4::class)
class NetworkLogTest {

    private val server = MockWebServer()

    @Before
    fun setUp() {
        ShadowLog.clear()
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    private fun logged() = ShadowLog.getLogsForTag("HiLogger").map { it.msg }

    /** The start of a line logged from [method] in [file]: the source file, `.java` before the move to Kotlin. */
    private fun from(file: String, method: String) = Regex.escape(file) + "\\.(java|kt)" + Regex.escape(".$method(): ")

    private fun assertMatches(pattern: String, line: String) = assertTrue(line, Regex(pattern).matches(line))

    @Test
    fun theLoggingInterceptorLogsTheRequestAndTheResponseWithoutCookies() {
        server.enqueue(MockResponse().setBody("ok").setHeader("Set-Cookie", "cdb_auth=secret"))
        val url = server.url("/forum/index.php")
        val client = OkHttpClient.Builder().addInterceptor(LoggingInterceptor()).build()

        var headers = Headers.headersOf()
        client.newCall(Request.Builder().url(url).header("Cookie", "cdb_auth=secret").build()).execute().use {
            assertEquals("ok", it.body!!.string())
            headers = it.headers
        }

        val (sent, received) = logged()
        assertMatches(from("LoggingInterceptor", "intercept") + Regex.escape("Sending request $url on null\nCookie: (hidden)\n"), sent)
        assertMatches(
            from("LoggingInterceptor", "intercept") + Regex.escape("Received response for $url in ") + "\\d+\\.\\dms" +
                Regex.escape("\ncode: 200\n" + LoggingInterceptor.describe(headers)),
            received,
        )
        assertTrue(received, received.contains("Set-Cookie: (hidden)\n"))
    }

    @Test
    fun thePrintingEventListenerLogsTheSecondsSinceTheCallStarted() {
        val listener = PrintingEventListener()
        val call = OkHttpClient().newCall(Request.Builder().url(server.url("/")).build())

        listener.callStart(call)
        listener.dnsStart(call, "localhost")
        listener.callEnd(call)

        val (start, dns, end) = logged()
        assertMatches(from("PrintingEventListener", "printEvent") + Regex.escape("0.000 callStart\n"), start)
        assertMatches(from("PrintingEventListener", "printEvent") + "\\d+\\.\\d{3} dnsStart\n", dns)
        assertMatches(from("PrintingEventListener", "printEvent") + "\\d+\\.\\d{3} callEnd\n", end)
    }

    @Test
    fun theRetryInterceptorLogsEachTryAndItsResult() {
        server.enqueue(MockResponse().setBody("ok"))
        val url = server.url("/forum/index.php")
        var attempts = 0
        val client = OkHttpClient.Builder()
            .addInterceptor(RetryIntercepter())
            .addInterceptor { chain ->
                if (++attempts == 1) throw IOException("attempt $attempts failed")
                chain.proceed(chain.request())
            }
            .build()

        client.newCall(Request.Builder().url(url).build()).execute().use { assertEquals("ok", it.body!!.string()) }

        val lines = logged()
        assertEquals(4, lines.size)
        listOf("$url, try#1", "$url, try#1, java.io.IOException : attempt 1 failed", "$url, try#2", "$url, try#2, 200")
            .zip(lines)
            .forEach { (message, line) -> assertMatches(from("RetryIntercepter", "intercept") + Regex.escape(message), line) }
    }
}
