package com.lichader.hipdanext.data.site

import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.utils.Utils
import java.net.CookieStore
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The network cache: the forum's cookies and the HTTP cache. Clearing it can help when the forum keeps answering with
 * an error such as 502; it also ends the login session, as the session is a cookie.
 */
interface NetworkCache {

    /** Clears the cookies and the HTTP cache. Main-safe. */
    suspend fun clear()

    /**
     * Clears the HTTP cache, the cached addresses and the forum's cookies, except the login's: the session and its
     * form tokens stay, so a post can go out again without a new login. Main-safe.
     */
    suspend fun clearKeepingLogin()
}

class DefaultNetworkCache @Inject constructor(
    private val okHttp: OkHttpHelper,
    private val cookies: CookieStore,
    private val dns: CachedDns,
) : NetworkCache {

    override suspend fun clear() = withContext(Dispatchers.IO) {
        okHttp.clearCookies()
        Utils.clearOkhttpCache(okHttp.client)
    }

    override suspend fun clearKeepingLogin() = withContext(Dispatchers.IO) {
        cookies.cookies.filter { it.name !in LOGIN_COOKIES }.forEach { cookies.remove(null, it) }
        Utils.clearOkhttpCache(okHttp.client)
        dns.clearCache()
    }

    companion object {
        /** The login's cookies: the session itself and the session ID the forum's form tokens belong to. */
        val LOGIN_COOKIES = setOf("cdb_auth", "cdb_sid")
    }
}
