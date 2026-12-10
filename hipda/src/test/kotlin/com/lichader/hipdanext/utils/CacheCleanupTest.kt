package com.lichader.hipdanext.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.load.engine.cache.DiskCache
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
import kotlin.concurrent.thread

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
    fun clearingTheImageCacheKeepsGlidesFolderAndTheSharedCopies() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Glide.tearDown()
        Glide.init(context, GlideBuilder())
        val external = context.externalCacheDir!!
        val glide = File(external, DiskCache.Factory.DEFAULT_DISK_CACHE_DIR).apply { mkdirs() }
        val shared = File(Utils.getShareDir(), "${Constants.FILE_SHARE_PREFIX}a.jpg").apply { writeText("x") }
        val leftover = File(external, "old/a.tmp").apply { parentFile!!.mkdirs(); writeText("x") }

        // Glide clears its cache only off the main thread.
        thread { Utils.clearExternalCache() }.join()
        Glide.tearDown()

        assertTrue("Glide's folder, still in use", glide.isDirectory)
        assertTrue("a shared copy another app may be reading", shared.exists())
        assertFalse(leftover.parentFile!!.exists())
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
