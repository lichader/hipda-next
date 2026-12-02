package com.lichader.hipdanext.okhttp

import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.InterruptedIOException

/** TD-09: the retry interceptor waits only before a retry, and only retries GETs that can still be used. */
@RunWith(AndroidJUnit4::class)
class RetryIntercepterTest {

    private val server = MockWebServer()
    private var attempts = 0

    /** A client whose first [failures] attempts fail before reaching the server; [onFailure] runs on each. */
    private fun client(failures: Int, onFailure: (okhttp3.Interceptor.Chain) -> Unit = {}) = OkHttpClient.Builder()
        .addInterceptor(RetryIntercepter())
        .addInterceptor { chain ->
            attempts++
            if (attempts <= failures) {
                onFailure(chain)
                throw IOException("attempt $attempts failed")
            }
            chain.proceed(chain.request())
        }
        .build()

    private fun get() = Request.Builder().url(server.url("/forum/index.php")).build()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        Thread.interrupted() // Clears what anInterruptedThreadStopsRetrying left, or shutdown() fails.
        server.shutdown()
    }

    @Test
    fun aRequestThatSucceedsAtOnceIsNotDelayed() {
        server.enqueue(MockResponse().setBody("ok"))

        val start = System.nanoTime()
        client(failures = 0).newCall(get()).execute().use { assertEquals("ok", it.body!!.string()) }
        val millis = (System.nanoTime() - start) / 1_000_000

        assertEquals(1, attempts)
        assertTrue("took $millis ms", millis < 500)
    }

    @Test
    fun aFailedGetIsRetriedAfterADelay() {
        server.enqueue(MockResponse().setBody("ok"))

        val start = System.nanoTime()
        client(failures = 2).newCall(get()).execute().use { assertEquals("ok", it.body!!.string()) }
        val millis = (System.nanoTime() - start) / 1_000_000

        assertEquals(3, attempts)
        assertTrue("took $millis ms", millis >= 1000)
    }

    @Test
    fun aGetIsTriedAtMostThreeTimes() {
        try {
            client(failures = 10).newCall(get()).execute()
            fail("Expected the last failure")
        } catch (e: IOException) {
            assertEquals("attempt 3 failed", e.message)
        }
        assertEquals(3, attempts)
    }

    @Test
    fun aFailedPostIsNotRetried() {
        val post = Request.Builder().url(server.url("/forum/post.php")).post("x".toRequestBody()).build()
        try {
            client(failures = 1).newCall(post).execute()
            fail("Expected the failure")
        } catch (e: IOException) {
            assertEquals("attempt 1 failed", e.message)
        }
        assertEquals(1, attempts)
    }

    @Test
    fun aCancelledCallIsNotRetried() {
        try {
            client(failures = 10) { it.call().cancel() }.newCall(get()).execute()
            fail("Expected the failure")
        } catch (e: IOException) {
            assertEquals("attempt 1 failed", e.message)
        }
        assertEquals(1, attempts)
    }

    @Test
    fun anInterruptedThreadStopsRetrying() {
        try {
            client(failures = 10) { Thread.currentThread().interrupt() }.newCall(get()).execute()
            fail("Expected the interruption")
        } catch (e: InterruptedIOException) {
            assertTrue(Thread.currentThread().isInterrupted)
        }
        assertEquals(1, attempts)
    }
}
