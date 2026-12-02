package com.lichader.hipdanext.okhttp

import okhttp3.Headers
import org.junit.Assert.assertEquals
import org.junit.Test

/** TD-05: the debug network log never shows login cookies. */
class LoggingInterceptorTest {

    @Test
    fun cookiesAndAuthorizationAreHidden() {
        val headers = Headers.Builder()
            .add("Cookie", "cdb_auth=secret")
            .add("set-cookie", "cdb_auth=secret; path=/")
            .add("Authorization", "Basic c2VjcmV0")
            .add("Content-Type", "text/html")
            .build()

        assertEquals(
            "Cookie: (hidden)\nset-cookie: (hidden)\nAuthorization: (hidden)\nContent-Type: text/html\n",
            LoggingInterceptor.describe(headers),
        )
    }
}
