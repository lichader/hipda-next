package com.lichader.hipdanext.data.site

import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.utils.Utils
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
}

class DefaultNetworkCache @Inject constructor(private val okHttp: OkHttpHelper) : NetworkCache {

    override suspend fun clear() = withContext(Dispatchers.IO) {
        okHttp.clearCookies()
        Utils.clearOkhttpCache(okHttp.client)
    }
}
