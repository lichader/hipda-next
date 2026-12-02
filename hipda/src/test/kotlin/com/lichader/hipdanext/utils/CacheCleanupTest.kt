package com.lichader.hipdanext.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** TD-39: clearing caches goes through their owners and leaves alone what may still be in use. */
@RunWith(AndroidJUnit4::class)
class CacheCleanupTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun clearingTheHttpCacheEmptiesItAndKeepsItWorking() {
        val client = OkHttpClient.Builder().cache(Cache(folder.newFolder("okhttp"), 1024 * 1024)).build()
        fun get() = client.newCall(Request.Builder().url(server.url("/a")).build()).execute().use { it.body!!.string() }
        repeat(3) { server.enqueue(MockResponse().setHeader("Cache-Control", "max-age=600").setBody("v$it")) }

        assertEquals("v0", get())
        assertEquals("v0", get())
        assertEquals(1, server.requestCount)

        Utils.clearOkhttpCache(client)

        assertEquals("v1", get())
        assertEquals("v1", get())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun onlySharedCopiesADayOldAreDeleted() {
        val share = Utils.getShareDir()!!
        val old = File(share, "${Constants.FILE_SHARE_PREFIX}old.jpg").apply { writeText("x") }
        old.setLastModified(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000)
        val recent = File(share, "${Constants.FILE_SHARE_PREFIX}recent.jpg").apply { writeText("x") }

        Utils.cleanShareTempFiles()

        assertFalse(old.exists())
        assertTrue(recent.exists())
    }
}
