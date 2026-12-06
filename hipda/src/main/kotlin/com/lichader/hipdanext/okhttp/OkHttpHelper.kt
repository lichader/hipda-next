package com.lichader.hipdanext.okhttp

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.net.CookieStore
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The forum session's cookies, and the timeouts and cache directory the app's HTTP clients share.
 * Forum requests go through the `:forum` module.
 */
@Singleton
class OkHttpHelper @Inject constructor(
    val client: OkHttpClient,
    cookieStore: CookieStore,
) {

    // Tests that sign in reach the store by this name (ListAndThreadTest).
    private val mCookiestore: CookieStore = cookieStore

    fun clearCookies() {
        mCookiestore.removeAll()
    }

    fun hasAuthCookie(): Boolean {
        val cookies = mCookiestore.cookies
        for (cookie in cookies) {
            if ("cdb_auth" == cookie.name) {
                return true
            }
        }
        return false
    }

    /** The forum's login cookie as the store would send it to `url`, by its host; null if none. */
    fun getAuthCookie(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        for (cookie in mCookiestore.get(parsed.toUri())) {
            if ("cdb_auth" == cookie.name) {
                return cookie.value
            }
        }
        return null
    }

    companion object {
        const val CONNECT_TIMEOUT_SECS = 10
        const val READ_TIMEOUT_SECS = 10
        const val WRITE_TIMEOUT_SECS = 30

        const val CACHE_DIR_NAME = "okhttp"

        const val ERROR_CODE_PREFIX = "Unexpected code "
    }
}
