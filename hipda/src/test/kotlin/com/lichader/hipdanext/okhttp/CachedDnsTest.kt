package com.lichader.hipdanext.okhttp

import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.Dns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** TD-30: forum hosts are resolved again once their entry expires or the cache is cleared. */
@RunWith(AndroidJUnit4::class)
class CachedDnsTest {

    private var now = 1_000L
    private val lookups = AtomicInteger()
    private var address = byteArrayOf(10, 0, 0, 1)
    private val system = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            lookups.incrementAndGet()
            return listOf(InetAddress.getByAddress(hostname, address))
        }
    }
    private val dns = CachedDns(system) { now }

    private val forum = "www.4d4y.com"

    @Test
    fun aForumHostIsLookedUpOnceWhileItsEntryLasts() {
        dns.lookup(forum)
        now += CachedDns.TTL_MILLIS - 1
        dns.lookup(forum)

        assertEquals(1, lookups.get())
    }

    @Test
    fun anExpiredEntryIsLookedUpAgainAndPicksUpANewAddress() {
        dns.lookup(forum)
        address = byteArrayOf(10, 0, 0, 2)
        now += CachedDns.TTL_MILLIS

        assertEquals("10.0.0.2", dns.lookup(forum).single().hostAddress)
        assertEquals(2, lookups.get())
    }

    @Test
    fun clearingTheCacheLooksUpAgain() {
        dns.lookup(forum)
        dns.clearCache()
        dns.lookup(forum)

        assertEquals(2, lookups.get())
    }

    @Test
    fun otherHostsAreNotCached() {
        dns.lookup("example.invalid")
        dns.lookup("example.invalid")

        assertEquals(2, lookups.get())
    }

    @Test
    fun aForumHostWithoutAddressesIsNotCached() {
        val empty = CachedDns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                lookups.incrementAndGet()
                return emptyList()
            }
        }) { now }

        empty.lookup(forum)
        empty.lookup(forum)

        assertEquals(2, lookups.get())
    }

    @Test
    fun aFailedLookupIsThrownAndNotCached() {
        val failing = CachedDns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                lookups.incrementAndGet()
                throw UnknownHostException(hostname)
            }
        }) { now }

        repeat(2) { assertThrows(UnknownHostException::class.java) { failing.lookup(forum) } }

        assertEquals(2, lookups.get())
    }

    @Test
    fun concurrentLookupsAndClearsDontFail() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (1..2000).map { i ->
                pool.submit<Unit> { if (i % 10 == 0) dns.clearCache() else assertEquals(1, dns.lookup(forum).size) }
            }
            tasks.forEach { it.get(10, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }
    }
}
