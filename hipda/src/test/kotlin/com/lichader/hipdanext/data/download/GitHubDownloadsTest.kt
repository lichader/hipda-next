package com.lichader.hipdanext.data.download

import okhttp3.CookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The client for GitHub: none of the forum's. */
class GitHubDownloadsTest {

    @Test
    fun gitHubHasAClientOfItsOwnWithoutTheForums() {
        val client = GitHubHttp.client
        assertTrue("no interceptors, so no response recorder or retries", client.interceptors.isEmpty())
        assertTrue(client.networkInterceptors.isEmpty())
        assertFalse("nothing is sent again unasked", client.retryOnConnectionFailure)
        assertSame(CookieJar.NO_COOKIES, client.cookieJar)
        assertNull(client.cache)
        assertTrue("on to GitHub's file servers", client.followRedirects)
        assertEquals(30_000, client.connectTimeoutMillis)
        assertEquals(30_000, client.readTimeoutMillis)
        assertEquals(30_000, client.writeTimeoutMillis)
    }
}
