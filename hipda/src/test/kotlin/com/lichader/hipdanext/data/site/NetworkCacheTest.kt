package com.lichader.hipdanext.data.site

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import kotlinx.coroutines.runBlocking
import okhttp3.Cache
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.CookieManager
import java.net.HttpCookie
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicInteger

/** 清除网络缓存: the HTTP cache, the cached addresses and the cookies go, but the login stays. */
@RunWith(AndroidJUnit4::class)
class NetworkCacheTest {

    private val folder = java.nio.file.Files.createTempDirectory("http").toFile()
    private val server = MockWebServer().apply { start() }
    private val cookies = CookieManager().cookieStore
    private val client = OkHttpClient.Builder().cache(Cache(folder, 1024 * 1024)).build()
    private val lookups = AtomicInteger()
    private val dns = CachedDns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            lookups.incrementAndGet()
            return listOf(InetAddress.getByAddress(hostname, byteArrayOf(10, 0, 0, 1)))
        }
    }) { 1_000L }
    private val cache = DefaultNetworkCache(OkHttpHelper(client, cookies), cookies, dns)

    @After
    fun tearDown() {
        server.shutdown()
        folder.deleteRecursively()
    }

    private fun cookie(name: String) {
        cookies.add(URI("https://www.4d4y.com/forum/"), HttpCookie(name, "value").apply { path = "/"; domain = "www.4d4y.com" })
    }

    @Test
    fun clearingKeepsTheLoginAndClearsTheRest() {
        cookie("cdb_auth")
        cookie("cdb_sid")
        cookie("cdb_oldtopics")
        cookie("cdb_visitedfid")
        server.enqueue(MockResponse().setHeader("Cache-Control", "max-age=600").setBody("page"))
        client.newCall(Request.Builder().url(server.url("/forum/index.php")).build()).execute().use { it.body!!.string() }
        dns.lookup("www.4d4y.com")
        assertTrue("the page is cached", client.cache!!.size() > 0)

        runBlocking { cache.clear() }

        assertEquals("the login's cookies stay", setOf("cdb_auth", "cdb_sid"), cookies.cookies.map { it.name }.toSet())
        assertEquals("the HTTP cache is empty", 0L, client.cache!!.size())
        dns.lookup("www.4d4y.com")
        assertEquals("the address is looked up again", 2, lookups.get())
    }
}
