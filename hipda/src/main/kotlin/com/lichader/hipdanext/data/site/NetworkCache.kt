package com.lichader.hipdanext.data.site

import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.utils.Utils
import java.net.CookieStore
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The network cache: the HTTP cache, the cached addresses and the forum's cookies. Clearing it can help when the forum
 * keeps answering with an error such as 502. The login stays: the app keeps no password, so a cleared login could not
 * come back by itself.
 */
interface NetworkCache {

    /**
     * Clears the HTTP cache, the cached addresses and the forum's cookies, except the login's: the session and its
     * form tokens stay, so the user stays logged in and a post can go out again. Main-safe.
     */
    suspend fun clear()
}

class DefaultNetworkCache @Inject constructor(
    private val okHttp: OkHttpHelper,
    private val cookies: CookieStore,
    private val dns: CachedDns,
) : NetworkCache {

    override suspend fun clear() = withContext(Dispatchers.IO) {
        cookies.cookies.filter { it.name !in LOGIN_COOKIES }.forEach { cookies.remove(null, it) }
        Utils.clearOkhttpCache(okHttp.client)
        dns.clearCache()
    }

    companion object {
        /** The login's cookies: the session itself and the session ID the forum's form tokens belong to. */
        val LOGIN_COOKIES = setOf("cdb_auth", "cdb_sid")
    }
}
