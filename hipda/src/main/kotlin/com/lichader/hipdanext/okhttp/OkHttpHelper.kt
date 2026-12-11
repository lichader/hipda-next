package com.lichader.hipdanext.okhttp

import androidx.annotation.VisibleForTesting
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
    /** The forum session's cookies; tests that sign in put the login cookie here. */
    @get:VisibleForTesting internal val cookieStore: CookieStore,
) {

    fun clearCookies() {
        cookieStore.removeAll()
    }

    /** The forum's login cookie as the store would send it to `url`, by its host; null if none. */
    fun getAuthCookie(url: String): String? {
        val parsed = url.toHttpUrlOrNull() ?: return null
        for (cookie in cookieStore.get(parsed.toUri())) {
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
