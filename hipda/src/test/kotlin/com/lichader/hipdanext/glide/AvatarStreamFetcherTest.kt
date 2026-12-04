package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Priority
import com.bumptech.glide.load.data.DataFetcher
import com.lichader.hipdanext.di.SingletonEntryPoint
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.io.InputStream

/** TD-29: the avatar fetcher closes the stream it hands Glide, and never caches a partial avatar. */
@RunWith(AndroidJUnit4::class)
class AvatarStreamFetcherTest {

    private val server = MockWebServer()
    private val avatar = ByteArray(10_000) { it.toByte() }

    @Before
    fun setUp() {
        server.start()
        GlideHelper.initDefaultFiles(SingletonEntryPoint.get().settings())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun url(uid: Int) = server.url("/uc_server/data/avatar/000/00/00/${uid}_avatar_middle.jpg").toString()

    /** Loads the avatar at [url] and returns the fetcher with the stream it handed over, if any. */
    private fun load(url: String): Pair<AvatarStreamFetcher, InputStream?> {
        val fetcher = AvatarStreamFetcher(OkHttpClient(), AvatarModel(url))
        var data: InputStream? = null
        fetcher.loadData(Priority.NORMAL, object : DataFetcher.DataCallback<InputStream> {
            override fun onDataReady(d: InputStream?) {
                data = d
            }

            override fun onLoadFailed(e: Exception) = throw AssertionError(e)
        })
        return fetcher to data
    }

    @Test
    fun aUserWithoutAnAvatarGetsTheDefaultPicture() {
        // initDefaultFiles writes the picture in the background; it appears whole, renamed from a .part file.
        val picture = GlideHelper.DEFAULT_AVATAR_FILE!!
        repeat(50) { if (!picture.exists()) Thread.sleep(100) }
        server.enqueue(MockResponse().setResponseCode(404))
        val (fetcher, stream) = load(url(3))

        assertArrayEquals(picture.readBytes(), stream!!.readBytes())
        fetcher.cleanup()
    }

    @Test
    fun orNoPictureForAScreenThatDrawsItsOwn() {
        server.enqueue(MockResponse().setResponseCode(404))
        val failures = mutableListOf<Exception>()
        AvatarStreamFetcher(OkHttpClient(), AvatarModel(url(4), false)).loadData(
            Priority.NORMAL,
            object : DataFetcher.DataCallback<InputStream> {
                override fun onDataReady(d: InputStream?) = throw AssertionError("no data expected")
                override fun onLoadFailed(e: Exception) {
                    failures += e
                }
            },
        )

        assertEquals(1, failures.size)
        assertTrue(failures.single() is java.io.FileNotFoundException)
        assertEquals("the missing avatar is still remembered", 0L, GlideHelper.getAvatarFile(url(4))!!.length())
    }

    @Test
    fun theTwoKindsOfRequestAreCachedApart() {
        assertNotEquals(AvatarModel(url(5)), AvatarModel(url(5), false))
        assertNotEquals(AvatarModel(url(5)).toString(), AvatarModel(url(5), false).toString())
        assertEquals(AvatarModel(url(5), false), AvatarModel(url(5), false))
    }

    @Test
    fun cleanupClosesTheStreamGlideWasGiven() {
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)))
        val (fetcher, stream) = load(url(1))

        assertNotNull(stream)
        assertArrayEquals(avatar, stream!!.readBytes())
        fetcher.cleanup()
        assertThrows(IOException::class.java) { stream.read() }
    }

    @Test
    fun anInterruptedDownloadCachesNothing() {
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        val (fetcher, stream) = load(url(2))
        fetcher.cleanup()

        // No avatar yet: the fetcher reports none and tries again next time.
        assertEquals(null, stream)
        val file = GlideHelper.getAvatarFile(url(2))!!
        assertFalse(file.exists())
        assertFalse(java.io.File(file.path + ".part").exists())
    }
}
