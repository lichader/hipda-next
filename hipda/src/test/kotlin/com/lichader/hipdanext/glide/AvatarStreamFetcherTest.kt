package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.data.DataFetcher
import com.lichader.hipdanext.utils.HiUtils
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
        GlideHelper.initDefaultFiles()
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
        assertEquals(emptyList<String>(), file.parentFile!!.list()!!.filter { it.startsWith(file.name) })
    }

    @Test
    fun aCachedAvatarIsAskedForAgainOnlyAfterThreeDays() {
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)))
        load(url(6)).first.cleanup()
        val (cached, stream) = load(url(6))

        assertArrayEquals(avatar, stream!!.readBytes())
        cached.cleanup()
        assertEquals(1, server.requestCount)

        val file = GlideHelper.getAvatarFile(url(6))!!
        file.setLastModified(System.currentTimeMillis() - 2 * DAY)
        load(url(6)).first.cleanup()
        assertEquals(1, server.requestCount)

        val newer = ByteArray(100) { 7 }
        server.enqueue(MockResponse().setBody(Buffer().write(newer)))
        file.setLastModified(System.currentTimeMillis() - 3 * DAY - 60_000)
        val (fetcher, fetched) = load(url(6))

        assertArrayEquals(newer, fetched!!.readBytes())
        fetcher.cleanup()
        assertEquals(2, server.requestCount)
    }

    /** Loads the avatar of [model] and returns how the load ended: the stream, or the failure. */
    private fun outcome(model: AvatarModel): Any? {
        val fetcher = AvatarStreamFetcher(OkHttpClient(), model)
        var outcome: Any? = null
        fetcher.loadData(Priority.NORMAL, object : DataFetcher.DataCallback<InputStream> {
            override fun onDataReady(d: InputStream?) {
                outcome = d
            }

            override fun onLoadFailed(e: Exception) {
                outcome = e
            }
        })
        fetcher.cleanup()
        return outcome
    }

    @Test
    fun aMissingAvatarIsAskedForAgainOnlyAfterADay() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(outcome(AvatarModel(url(7), false)) is java.io.FileNotFoundException)
        assertTrue(outcome(AvatarModel(url(7), false)) is java.io.FileNotFoundException)
        assertEquals(1, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(404))
        GlideHelper.getAvatarFile(url(7))!!.setLastModified(System.currentTimeMillis() - DAY - 60_000)
        assertTrue(outcome(AvatarModel(url(7), false)) is java.io.FileNotFoundException)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun anOldAvatarStaysUntilANewOneArrives() {
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)))
        load(url(11)).first.cleanup()
        val file = GlideHelper.getAvatarFile(url(11))!!
        file.setLastModified(System.currentTimeMillis() - 3 * DAY - 60_000)

        server.enqueue(MockResponse().setResponseCode(500))
        val (fetcher, stream) = load(url(11))

        assertEquals("asked again", 2, server.requestCount)
        assertArrayEquals("the old one, rather than none", avatar, stream!!.readBytes())
        fetcher.cleanup()
        assertTrue(file.exists())
    }

    @Test
    fun clearingTheCacheDeletesTheAvatarsAndTheDefaultIsDrawnAgain() {
        // The default picture written in the background by initDefaultFiles, before the cache is cleared.
        repeat(50) { if (!GlideHelper.DEFAULT_AVATAR_FILE!!.exists()) Thread.sleep(100) }
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)))
        load(url(12)).first.cleanup()
        val file = GlideHelper.getAvatarFile(url(12))!!
        assertTrue(file.exists())

        GlideHelper.clearAvatarFiles()

        assertFalse(file.exists())
        assertFalse(GlideHelper.DEFAULT_AVATAR_FILE!!.exists())
        server.enqueue(MockResponse().setResponseCode(404))
        val (fetcher, stream) = load(url(13))
        assertArrayEquals(GlideHelper.DEFAULT_AVATAR_FILE!!.readBytes(), stream!!.readBytes())
        fetcher.cleanup()
    }

    @Test
    fun aServerErrorCachesNothing() {
        server.enqueue(MockResponse().setResponseCode(500))
        val (fetcher, stream) = load(url(8))
        fetcher.cleanup()

        assertEquals(null, stream)
        assertFalse(GlideHelper.getAvatarFile(url(8))!!.exists())
    }

    @Test
    fun anAvatarIsAskedForWithTheAppsUserAgent() {
        server.enqueue(MockResponse().setBody(Buffer().write(avatar)))
        load(url(9)).first.cleanup()

        val request = server.takeRequest()
        assertEquals("/uc_server/data/avatar/000/00/00/9_avatar_middle.jpg", request.path)
        assertEquals(listOf(HiUtils.getUserAgent()), request.headers.values("User-Agent"))
    }

    @Test
    fun anAddressOutsideTheAvatarFolderIsNotAskedFor() {
        val failures = mutableListOf<Exception>()
        val fetcher = AvatarStreamFetcher(OkHttpClient(), AvatarModel(server.url("/forum/a.jpg").toString()))
        fetcher.loadData(
            Priority.NORMAL,
            object : DataFetcher.DataCallback<InputStream> {
                override fun onDataReady(d: InputStream?) = throw AssertionError("no data expected")
                override fun onLoadFailed(e: Exception) {
                    failures += e
                }
            },
        )
        fetcher.cleanup()
        fetcher.cancel()

        assertEquals("cannot get avatar file", (failures.single() as IOException).message)
        assertEquals(0, server.requestCount)
        assertEquals(InputStream::class.java, fetcher.dataClass)
        assertEquals(DataSource.REMOTE, fetcher.dataSource)
    }

    private companion object {
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
