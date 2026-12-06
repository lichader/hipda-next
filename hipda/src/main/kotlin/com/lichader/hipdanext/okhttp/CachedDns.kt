package com.lichader.hipdanext.okhttp

import android.os.SystemClock
import com.lichader.hipdanext.utils.HiUtils
import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.function.LongSupplier
import javax.inject.Inject
import javax.inject.Singleton

/** System DNS with an in-memory cache for forum hosts. */
@Singleton
class CachedDns internal constructor(
    private val mDelegate: Dns,
    // Monotonic, so a clock change can't keep or drop entries early.
    private val mClock: LongSupplier,
) : Dns {

    private class Entry(val addresses: List<InetAddress>, val expires: Long)

    // OkHttp resolves hosts on several threads at once.
    private val mCache: MutableMap<String, Entry> = ConcurrentHashMap()

    @Inject
    constructor() : this(Dns.SYSTEM, LongSupplier { SystemClock.elapsedRealtime() })

    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        val now = mClock.asLong
        val entry = mCache[hostname]
        if (entry != null && now < entry.expires)
            return entry.addresses
        val ips = mDelegate.lookup(hostname)
        if (hostname.endsWith(HiUtils.CookieDomain) && ips.isNotEmpty())
            mCache[hostname] = Entry(ips, now + TTL_MILLIS)
        return ips
    }

    fun clearCache() {
        mCache.clear()
    }

    companion object {
        // How long a forum host's addresses are reused. Long enough to spare repeated lookups, short
        // enough that a changed address is picked up; a network change clears the cache too (TD-30).
        internal const val TTL_MILLIS = 10 * 60 * 1000L
    }
}
