package com.lichader.hipdanext.okhttp

import androidx.test.ext.junit.runners.AndroidJUnit4
import net.gotev.cookiestore.InMemoryCookieStore
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.HttpCookie
import java.net.URI

/** The forum session's cookies, and the timeouts and names the app's HTTP clients share. */
@RunWith(AndroidJUnit4::class)
class OkHttpHelperTest {

    private val client = OkHttpClient()
    private val cookies = InMemoryCookieStore("test")
    private val okHttp = OkHttpHelper(client, cookies)

    private fun cookie(site: String, name: String, value: String) =
        cookies.add(URI(site), HttpCookie(name, value).apply { domain = URI(site).host; path = "/"; version = 0 })

    @Test
    fun theSharedSettingsKeepTheirValues() {
        assertEquals(10, OkHttpHelper.CONNECT_TIMEOUT_SECS)
        assertEquals(10, OkHttpHelper.READ_TIMEOUT_SECS)
        assertEquals(30, OkHttpHelper.WRITE_TIMEOUT_SECS)
        assertEquals("okhttp", OkHttpHelper.CACHE_DIR_NAME)
        assertEquals("Unexpected code ", OkHttpHelper.ERROR_CODE_PREFIX)
    }

    @Test
    fun theClientIsTheOneItWasGiven() {
        assertSame(client, okHttp.client)
    }

    @Test
    fun theLoginCookieIsTheOneNamedCdbAuth() {
        cookie("https://www.4d4y.com/", "cdb_sid", "session")
        assertFalse(okHttp.hasAuthCookie())

        cookie("https://www.4d4y.com/", "cdb_auth", "forum")
        assertTrue(okHttp.hasAuthCookie())
    }

    @Test
    fun clearingTheCookiesLogsOut() {
        cookie("https://www.4d4y.com/", "cdb_auth", "forum")
        cookie("https://www.4d4y.com/", "cdb_sid", "session")

        okHttp.clearCookies()

        assertFalse(okHttp.hasAuthCookie())
        assertTrue(cookies.cookies.isEmpty())
        assertNull(okHttp.getAuthCookie("https://www.4d4y.com/forum/attachment.php?aid=1"))
    }

    @Test
    fun anAddressThatIsNotOneHasNoLoginCookie() {
        cookie("https://www.4d4y.com/", "cdb_auth", "forum")

        assertNull(okHttp.getAuthCookie("not a url"))
        assertNull(okHttp.getAuthCookie(""))
    }
}
