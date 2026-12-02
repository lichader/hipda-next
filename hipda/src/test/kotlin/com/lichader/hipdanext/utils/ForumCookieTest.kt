package com.lichader.hipdanext.utils

import android.app.DownloadManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.okhttp.OkHttpHelper
import net.gotev.cookiestore.InMemoryCookieStore
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.net.HttpCookie
import java.net.URI

/** TD-01: the login cookie goes only to the forum itself, never to an address that merely mentions it. */
@RunWith(AndroidJUnit4::class)
class ForumCookieTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val cookies = InMemoryCookieStore("test")
    private val okHttp = OkHttpHelper(OkHttpClient(), cookies)

    private fun cookie(site: String, value: String) =
        cookies.add(URI(site), HttpCookie("cdb_auth", value).apply { domain = URI(site).host; path = "/"; version = 0 })

    @Test
    fun forumAddressesAreHttpsOnTheForumDomainUnderForum() {
        assertTrue(HiUtils.isForumUrl("https://www.4d4y.com/forum/attachment.php?aid=1"))
        assertTrue(HiUtils.isForumUrl("https://4d4y.com/forum/viewthread.php?tid=1"))
        assertTrue(HiUtils.isForumUrl("https://IMG02.4d4y.com/forum/attachments/a.jpg"))
    }

    @Test
    fun lookAlikesAreNotForumAddresses() {
        assertFalse(HiUtils.isForumUrl("https://example.invalid/.4d4y.com/forum/attachment.php?aid=1"))
        assertFalse(HiUtils.isForumUrl("https://example.invalid/?next=https://www.4d4y.com/forum/"))
        assertFalse(HiUtils.isForumUrl("https://evil4d4y.com/forum/attachment.php"))
        assertFalse(HiUtils.isForumUrl("https://www.4d4y.com.example.invalid/forum/attachment.php"))
        assertFalse(HiUtils.isForumUrl("https://www.4d4y.com@example.invalid/forum/attachment.php"))
        assertFalse(HiUtils.isForumUrl("http://www.4d4y.com/forum/attachment.php?aid=1"))
        assertFalse(HiUtils.isForumUrl("https://www.4d4y.com/uc_server/avatar.php"))
        assertFalse(HiUtils.isForumUrl("not a url"))
        assertFalse(HiUtils.isForumUrl(null))
    }

    @Test
    fun onlyForumAttachmentsBecomeDownloads() {
        assertTrue(HiUtils.isForumAttachmentUrl("https://www.4d4y.com/forum/attachment.php?aid=1"))
        assertFalse(HiUtils.isForumAttachmentUrl("https://www.4d4y.com/forum/viewthread.php?x=attachment.php"))
        assertFalse(HiUtils.isForumAttachmentUrl("https://example.invalid/.4d4y.com/forum/attachment.php?aid=1"))
    }

    @Test
    fun theCookieIsTheOneForTheForumNotAnyCookieWithItsName() {
        cookie("https://example.invalid/", "foreign")
        cookie("https://www.4d4y.com/", "forum")

        assertEquals("forum", okHttp.getAuthCookie("https://www.4d4y.com/forum/attachment.php?aid=1"))
        assertNull(okHttp.getAuthCookie("https://other.invalid/forum/attachment.php"))
    }

    private fun downloadHeaders(url: String): Map<String, String>? {
        // Utils.download() checks that the system's download provider is enabled.
        val provider = "com.android.providers.downloads"
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply { packageName = provider; applicationInfo = ApplicationInfo().apply { packageName = provider } })
        val manager = shadowOf(context.getSystemService(DownloadManager::class.java))
        val before = manager.requestCount
        Utils.download(context, okHttp, url, "a.zip")
        if (manager.requestCount == before) return null
        // The shadow numbers requests from 0.
        return shadowOf(manager.getRequest((manager.requestCount - 1).toLong())).requestHeaders
            .associate { it.first to it.second }
    }

    @Test
    fun aForumDownloadCarriesTheCookie() {
        cookie("https://www.4d4y.com/", "forum")

        val headers = downloadHeaders("https://www.4d4y.com/forum/attachment.php?aid=1")!!
        assertEquals("cdb_auth=forum", headers["Cookie"])
    }

    @Test
    fun aLookAlikeDownloadDoesNot() {
        cookie("https://www.4d4y.com/", "forum")

        val headers = downloadHeaders("https://example.invalid/.4d4y.com/forum/attachment.php?aid=1")!!
        assertFalse(headers.containsKey("Cookie"))
    }
}
