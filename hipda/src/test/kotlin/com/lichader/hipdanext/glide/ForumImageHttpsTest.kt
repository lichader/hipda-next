package com.lichader.hipdanext.glide

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** TD-05: the forum is reached only over HTTPS; other sites' images may still use plain HTTP. */
@RunWith(AndroidJUnit4::class)
class ForumImageHttpsTest {

    @Test
    fun forumImagesLinkedOverHttpAreFetchedOverHttps() {
        assertEquals("https://img02.4d4y.com/forum/attachments/a.jpg", ImageStreamFetcher.forumOverHttps("http://img02.4d4y.com/forum/attachments/a.jpg"))
        assertEquals("https://www.4d4y.com/forum/images/smilies/a.gif", ImageStreamFetcher.forumOverHttps("http://www.4d4y.com/forum/images/smilies/a.gif"))
    }

    @Test
    fun otherAddressesAreLeftAlone() {
        for (url in listOf(
            "https://img02.4d4y.com/forum/attachments/a.jpg",
            "http://example.invalid/a.jpg",
            "http://evil4d4y.com/a.jpg",
            "not a url",
        )) {
            assertEquals(url, ImageStreamFetcher.forumOverHttps(url))
        }
    }

    @Test
    fun theManifestForbidsCleartextToTheForumOnly() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        val config = File("src/main/res/xml/network_security_config.xml").readText()

        assertTrue(manifest.contains("android:networkSecurityConfig=\"@xml/network_security_config\""))
        assertTrue(!manifest.contains("usesCleartextTraffic"))
        assertTrue(Regex("""<domain-config cleartextTrafficPermitted="false">\s*<domain includeSubdomains="true">4d4y.com</domain>""").containsMatchIn(config))
    }
}
