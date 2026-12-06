package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.load.model.LazyHeaders
import com.lichader.hipdanext.utils.HiUtils
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.InputStream

/** The image fetcher asks for each image once, as Glide gives it, and hands Glide the answer. */
@RunWith(AndroidJUnit4::class)
class ImageStreamFetcherTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    /** Loads [url] with [client] and returns the stream or the failure it ended with. */
    private fun load(url: GlideUrl, client: OkHttpClient = OkHttpClient()): Pair<ImageStreamFetcher, Any?> {
        val fetcher = ImageStreamFetcher(client, url)
        var outcome: Any? = null
        fetcher.loadData(Priority.NORMAL, object : DataFetcher.DataCallback<InputStream> {
            override fun onDataReady(data: InputStream?) {
                outcome = data
            }

            override fun onLoadFailed(e: Exception) {
                outcome = e
            }
        })
        return fetcher to outcome
    }

    /** A client that answers every request itself, without a network, and keeps the requests. */
    private fun recordingClient(requests: MutableList<Request>) = OkHttpClient.Builder()
        .addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("image".toResponseBody()).build()
        }
        .build()

    @Test
    fun anImageIsHandedToGlideAndClosedOnCleanup() {
        server.enqueue(MockResponse().setBody("image"))
        val (fetcher, stream) = load(GlideUrl(server.url("/forum/attachments/a.jpg").toString()))

        assertEquals("image", (stream as InputStream).readBytes().decodeToString())
        fetcher.cleanup()
        assertThrows(IOException::class.java) { stream.read() }
        assertEquals(1, server.requestCount)
        assertEquals(InputStream::class.java, fetcher.dataClass)
        assertEquals(DataSource.REMOTE, fetcher.dataSource)
    }

    @Test
    fun aFailedImageReportsTheStatus() {
        server.enqueue(MockResponse().setResponseCode(404))
        val (fetcher, failure) = load(GlideUrl(server.url("/forum/attachments/a.jpg").toString()))
        fetcher.cleanup()

        assertTrue("$failure", failure is IOException)
        assertEquals("Unexpected code 404", (failure as IOException).message)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun glidesHeadersAreSent() {
        server.enqueue(MockResponse().setBody("image"))
        val headers = LazyHeaders.Builder().addHeader("Referer", "https://example.invalid/").build()
        load(GlideUrl(server.url("/a.jpg").toString(), headers)).first.cleanup()

        assertEquals("https://example.invalid/", server.takeRequest().getHeader("Referer"))
    }

    @Test
    fun aForumImageIsAskedForOverHttpsWithTheAppsUserAgent() {
        val requests = mutableListOf<Request>()
        load(GlideUrl("http://img02.4d4y.com/forum/attachments/a.jpg"), recordingClient(requests)).first.cleanup()

        val request = requests.single()
        assertEquals("https://img02.4d4y.com/forum/attachments/a.jpg", request.url.toString())
        assertEquals(listOf(HiUtils.getUserAgent()), request.headers("User-Agent"))
    }

    @Test
    fun anotherSitesImageKeepsGlidesUserAgent() {
        val requests = mutableListOf<Request>()
        val url = GlideUrl("http://example.invalid/a.jpg")
        load(url, recordingClient(requests)).first.cleanup()

        val request = requests.single()
        assertEquals("http://example.invalid/a.jpg", request.url.toString())
        assertEquals(listOfNotNull(url.headers["User-Agent"]), request.headers("User-Agent"))
    }

    @Test
    fun cleanupWithoutALoadDoesNothing() {
        val fetcher = ImageStreamFetcher(OkHttpClient(), GlideUrl("https://example.invalid/a.jpg"))

        fetcher.cleanup()
        fetcher.cancel()
        assertSame(InputStream::class.java, fetcher.dataClass)
    }
}
