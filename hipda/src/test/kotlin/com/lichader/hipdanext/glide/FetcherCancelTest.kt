package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Priority
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** TD-26: when Glide cancels a load, the fetcher stops its download instead of waiting for it. */
@RunWith(AndroidJUnit4::class)
class FetcherCancelTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    /** Starts [fetcher] on another thread, cancels it once the server has the request, and returns how the load ended. */
    private fun loadThenCancel(fetcher: DataFetcher<InputStream>): Any? {
        // The server answers only after 4 seconds; a cancelled load ends long before.
        server.enqueue(MockResponse().setBody("image").setHeadersDelay(4, TimeUnit.SECONDS))
        val outcome = CompletableFuture<Any?>()
        Thread {
            fetcher.loadData(Priority.NORMAL, object : DataFetcher.DataCallback<InputStream> {
                override fun onDataReady(data: InputStream?) {
                    outcome.complete(data)
                }

                override fun onLoadFailed(e: Exception) {
                    outcome.complete(e)
                }
            })
        }.start()
        server.takeRequest(5, TimeUnit.SECONDS)
        fetcher.cancel()
        return outcome.get(2, TimeUnit.SECONDS)
    }

    @Test
    fun cancellingAnImageStopsItsDownload() {
        val fetcher = ImageStreamFetcher(OkHttpClient(), GlideUrl(server.url("/forum/attachments/a.jpg").toString()))

        val outcome = loadThenCancel(fetcher)

        assertTrue("$outcome", outcome is IOException)
        fetcher.cleanup()
    }
}
