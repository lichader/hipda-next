package com.lichader.hipdanext.data.network

import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.utils.Utils
import java.net.CookieStore
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 清除网络缓存 before a post is sent again. Main-safe. */
interface NetworkCache {

    /**
     * Clears the HTTP cache, the cached addresses and the forum's cookies, except the login's: the session and its
     * form tokens stay, so the post can go out again without a new login.
     */
    suspend fun clearKeepingLogin()
}

class DefaultNetworkCache @Inject constructor(
    private val okHttp: OkHttpHelper,
    private val cookies: CookieStore,
    private val dns: CachedDns,
) : NetworkCache {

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
