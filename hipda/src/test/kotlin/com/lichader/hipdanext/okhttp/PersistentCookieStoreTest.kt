package com.lichader.hipdanext.okhttp

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.URI

/** #4: the forum's cookies survive a restart, as the app's cookie jar (java.net.CookieManager) sets and sends them. */
@RunWith(AndroidJUnit4::class)
class PersistentCookieStoreTest {

    private val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("cookies-test", Context.MODE_PRIVATE)
    private var time = 1_000_000_000L
    private val login = URI("https://www.4d4y.com/forum/logging.php?action=login")
    private val page = URI("https://www.4d4y.com/forum/forumdisplay.php?fid=2")

    private fun store() = PersistentCookieStore(prefs) { time }

    private fun PersistentCookieStore.receive(vararg setCookies: String) =
        CookieManager(this, CookiePolicy.ACCEPT_ALL).put(login, mapOf("Set-Cookie" to setCookies.toList()))

    /** The Cookie header [store] sends to [uri]. A cookie with a max-age is sent in RFC 2965 form, as before. */
    private fun PersistentCookieStore.sent(uri: URI = page): String =
        CookieManager(this, CookiePolicy.ACCEPT_ALL).get(uri, emptyMap())["Cookie"].orEmpty().joinToString("; ")

    /** The session cookie's value that [store] sends; null if none. */
    private fun PersistentCookieStore.sentAuth(): String? = Regex("cdb_auth=\"?(\\w+)").find(sent())?.groupValues?.get(1)

    @Test
    fun aRestartKeepsTheSession() {
        val store = store()
        store.receive("cdb_auth=abc; max-age=2592000; path=/; httponly", "cdb_sid=xyz; path=/")
        val before = store.sent()
        assertTrue(before, "cdb_auth=\"abc\"" in before && "cdb_sid=xyz" in before)

        val restarted = store()
        assertEquals(before, restarted.sent())
        val auth = restarted.cookies.single { it.name == "cdb_auth" }
        assertTrue(auth.isHttpOnly)
        assertEquals("/", auth.path)
        assertEquals(2592000L, auth.maxAge)
    }

    @Test
    fun aCookieWithUnderASecondLeftIsStillSentAfterARestart() {
        store().receive("cdb_auth=abc; max-age=60; path=/")
        time += 59_500

        val restarted = store()

        // A max-age of 0 would be the cookie deleted, and it isn't sent then.
        assertEquals(1L, restarted.cookies.single().maxAge)
        assertEquals("abc", restarted.sentAuth())
    }

    @Test
    fun anExpiredCookieIsDropped() {
        val store = store()
        store.receive("cdb_auth=abc; max-age=60; path=/")
        time += 30_000
        assertTrue("cdb_auth" in store().sent())

        time += 31_000
        assertEquals("", store.sent())
        assertEquals("", store().sent())
    }

    @Test
    fun aCookieTheServerDeletesStaysDeleted() {
        store().receive("cdb_auth=abc; max-age=2592000; path=/")
        store().receive("cdb_auth=deleted; max-age=0; path=/")

        assertEquals("", store().sent())
    }

    @Test
    fun loggingOutClearsTheSavedCookies() {
        val store = store()
        store.receive("cdb_auth=abc; max-age=2592000; path=/")
        store.removeAll()

        assertEquals("", store().sent())
    }

    @Test
    fun cookiesGoOnlyToTheirSite() {
        val store = store()
        store.receive("cdb_auth=abc; max-age=2592000; path=/", "shared=1; domain=.4d4y.com; path=/")

        assertEquals("", store.sent(URI("https://example.com/")))
        assertEquals("shared=1", store.sent(URI("https://img.4d4y.com/a.jpg")))
    }

    @Test
    fun withoutAFileTheCookiesLastForTheRun() {
        val store = PersistentCookieStore(null) { time }
        store.receive("cdb_auth=abc; max-age=2592000; path=/")

        assertTrue("cdb_auth" in store.sent())
    }

    @Test
    fun eachAccountsCookiesArePutAwayApartAndComeBack() {
        val store = store()
        store.receive("cdb_auth=a; max-age=2592000; path=/", "cdb_sid=sa; path=/")
        store.putAway("100001")
        assertEquals("none are sent once put away", "", store.sent())

        store.receive("cdb_auth=b; max-age=2592000; path=/")
        store.putAway("100002")
        assertEquals(listOf("a", "sa"), store.putAwayCookies("100001").map { it.value })
        assertEquals(listOf("b"), store.putAwayCookies("100002").map { it.value })

        store.takeOut("100001")
        assertEquals("a", store.sentAuth())
        assertTrue("cdb_sid=sa" in store.sent())
        assertEquals("taken out, no longer put away", emptyList<String>(), store.putAwayCookies("100001").map { it.value })
        store.putAway("100001")
        store.takeOut("100002")
        assertEquals("b", store.sentAuth())
    }

    @Test
    fun putAwayCookiesLastARestart() {
        store().apply {
            receive("cdb_auth=a; max-age=2592000; path=/")
            putAway("100001")
            receive("cdb_auth=b; max-age=2592000; path=/")
        }

        val restarted = store()
        assertEquals("b", restarted.sentAuth())
        restarted.putAway("100002")
        restarted.takeOut("100001")
        assertEquals("a", store().sentAuth())
        assertEquals(listOf("b"), store().putAwayCookies("100002").map { it.value })
    }

    @Test
    fun putAwayCookiesExpireToo() {
        val store = store()
        store.receive("cdb_auth=a; max-age=60; path=/", "cdb_sid=sa; path=/")
        store.putAway("100001")
        time += 61_000

        assertEquals("the session cookie only", listOf("cdb_sid"), store.putAwayCookies("100001").map { it.name })
        store.takeOut("100001")
        assertEquals("cdb_sid=sa", store.sent())
    }

    @Test
    fun aForgottenAccountsCookiesGo() {
        val store = store()
        store.receive("cdb_auth=a; max-age=2592000; path=/")
        store.putAway("100001")
        store.receive("cdb_auth=b; max-age=2592000; path=/")

        store.forget("100001")

        assertTrue(store().putAwayCookies("100001").isEmpty())
        assertEquals("the current ones stay", "b", store().sentAuth())
        assertEquals(setOf("cookies"), prefs.all.keys)
    }

    @Test
    fun withoutAFileAccountsArePutAwayForTheRun() {
        val store = PersistentCookieStore(null) { time }
        store.receive("cdb_auth=a; max-age=2592000; path=/")
        store.putAway("100001")
        store.receive("cdb_auth=b; max-age=2592000; path=/")
        store.putAway("100002")

        store.takeOut("100001")
        assertEquals("a", store.sentAuth())
        assertEquals(listOf("b"), store.putAwayCookies("100002").map { it.value })
    }

    @Test
    fun anUnreadableFileStartsEmpty() {
        prefs.edit().putString("cookies", "not json").commit()

        assertEquals("", store().sent())
    }
}
