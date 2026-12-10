package com.lichader.hipdanext.glide

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Glide
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.di.SingletonEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/** How [ImageLoader] reports a download. */
@RunWith(AndroidJUnit4::class)
class ImageLoaderTest {

    private val server = MockWebServer()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val listening = CoroutineScope(Dispatchers.Unconfined)

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        listening.cancel()
        server.shutdown()
        ImageContainer.clear()
        Glide.tearDown()
    }

    @Test
    fun aFailedDownloadIsReportedOnce() {
        server.enqueue(MockResponse().setResponseCode(404))
        val url = server.url("/forum/attachments/gone.jpg").toString()
        val events = Collections.synchronizedList(mutableListOf<GlideImageEvent>())
        listening.launch(start = CoroutineStart.UNDISPATCHED) { ImageEvents.events.filter { it.imageUrl == url }.collect { events += it } }
        val loader = ImageLoader(context, SingletonEntryPoint.get().settings())

        // Glide waits for a download only off the main thread.
        Thread { loader.download(url, networkFetch = true) }.apply { start() }.join(10_000)

        assertTrue("asked for: ${server.requestCount}", server.requestCount >= 1)
        assertEquals(listOf(ImageInfo.FAIL), events.map { it.status })
        assertTrue(ImageContainer.getImageInfo(url).isFail)
    }
}
