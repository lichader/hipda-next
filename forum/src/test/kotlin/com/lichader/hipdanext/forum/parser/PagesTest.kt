package com.lichader.hipdanext.forum.parser

import com.lichader.hipdanext.forum.fixture
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {

    @Test
    fun namesCloudflareHidAsEmailsAreRevealed() {
        // "user@example.com" as Cloudflare encodes it, with the key 0x5a.
        val code = "5a2f293f281a3f223b372a363f74393537"
        val doc = Jsoup.parse(
            """<cite><a href="space.php?username=user%40example.com"><span class="__cf_email__" data-cfemail="$code">[email&#160;protected]</span></a></cite>""" +
                """<p><a href="/cdn-cgi/l/email-protection#$code"><span class="__cf_email__" data-cfemail="$code">[email&#160;protected]</span></a></p>""" +
                """<em><span class="__cf_email__" data-cfemail="00">[email&#160;protected]</span></em>""",
        )

        Pages.revealEmails(doc)

        assertEquals("user@example.com", doc.selectFirst("cite")!!.text())
        assertEquals("user@example.com", doc.selectFirst("p")!!.text())
        assertEquals("mailto:user@example.com", doc.selectFirst("p a")!!.attr("href"))
        assertTrue("a code that is not one stays as it was", doc.selectFirst("em")!!.text().endsWith("protected]"))
        assertNull(Pages.cloudflareEmail("zz"))
    }

    @Test
    fun formhashIsReadFromTheFirstFormhashInput() {
        assertEquals("a1b2c3d4", Pages.formhash(Jsoup.parse(fixture("blacklist/list.html"))))
    }

    @Test
    fun formhashIsReadFromTheRealBlacklistPage() {
        val doc = Jsoup.parse(fixture("blacklist/viewblack-real.html"))
        assertEquals("a1b2c3d4", Pages.formhash(doc))
        assertNull(Pages.errorMessage(doc))
    }

    @Test
    fun formhashFallsBackToTheLogoutLink() {
        assertEquals("a1b2c3d4", Pages.formhash(Jsoup.parse(fixture("user/profile-online-real.html"))))
    }

    @Test
    fun formhashIsNullWithoutAForm() {
        assertNull(Pages.formhash(Jsoup.parse(fixture("blacklist/not-logged-in.html"))))
    }

    @Test
    fun aHeaderWithLoginLinksIsLoggedOut() {
        assertTrue(Pages.isLoggedOut(Jsoup.parse(fixture("auth/login-form-real.html"))))
    }

    @Test
    fun aHeaderWithTheAccountsSpaceIsLoggedIn() {
        assertFalse(Pages.isLoggedOut(Jsoup.parse(fixture("user/profile-online-real.html"))))
        assertFalse(Pages.isLoggedOut(Jsoup.parse(fixture("blacklist/viewblack-real.html"))))
    }

    @Test
    fun aPageWithoutTheHeaderIsNotTreatedAsLoggedOut() {
        assertFalse(Pages.isLoggedOut(Jsoup.parse(fixture("blacklist/not-logged-in.html"))))
    }

    @Test
    fun errorMessageDropsLinkText() {
        assertEquals(
            "对不起，您还未登录，无法进行此操作。",
            Pages.errorMessage(Jsoup.parse(fixture("blacklist/not-logged-in.html"))),
        )
    }

    @Test
    fun errorMessageIsNullWithoutAnErrorBox() {
        assertNull(Pages.errorMessage(Jsoup.parse(fixture("blacklist/addblack-real.html"))))
    }

    @Test
    fun errorMessageIsNullForAnEmptyErrorBox() {
        assertNull(Pages.errorMessage(Jsoup.parse("<div class='alert_error'><a href='x'>back</a></div>")))
    }

    /** Same cases as the app's Utils.getMiddleString, which [between] replaces. */
    @Test
    fun betweenMatchesGetMiddleString() {
        assertEquals("alice", "space.php?username=alice&from=x".between("username=", "&"))
        assertEquals("alice", "space.php?username=alice".between("username=", "&"))
        assertEquals("alice&x", "space.php?username=alice&x".between("username=", ""))
        assertEquals("", "space.php?uid=1".between("username=", "&"))
        assertEquals("", "space.php?username=&x".between("username=", "&"))
    }
}
