package com.lichader.hipdanext

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.FragmentArgs
import com.lichader.hipdanext.ui.FragmentUtils
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

/** TD-21: numbers, saved JSON and file names from outside the app are checked before use. */
@RunWith(AndroidJUnit4::class)
class InputValidationTest {

    private val defaultLocale = Locale.getDefault()

    @After
    fun restoreLocale() = Locale.setDefault(defaultLocale)

    @Test
    fun aPageNumberTooLargeForAnIntIsIgnored() {
        val args = FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001&page=2147483648")

        assertNotNull(args)
        assertEquals("3000001", args!!.tid)
        assertEquals(FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001")!!.page, args.page)
        assertEquals(2, FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001&page=2")!!.page)
    }

    @Test
    fun theLastReplyLinkOpensTheThreadAtItsLastPage() {
        val base = "https://www.4d4y.com/forum/redirect.php?tid=3000001"
        for (url in listOf(
            "$base&goto=lastpost#lastpost",
            "$base&goto=lastpost",
            "$base&amp;goto=lastpost#lastpost",
            "https://www.4d4y.com/forum/redirect.php?goto=lastpost&tid=3000001#lastpost",
        )) {
            val args = FragmentUtils.parseUrl(url)
            assertNotNull(url, args)
            assertEquals(url, FragmentArgs.TYPE_THREAD, args!!.type)
            assertEquals(url, "3000001", args.tid)
            assertEquals(url, ThreadScreenActivity.LAST_PAGE, args.page)
            assertEquals(url, ThreadScreenActivity.LAST_FLOOR_OF_PAGE, args.floor)
        }
    }

    @Test
    fun aFragmentDoesNotChangeWhereALinkGoes() {
        val post = FragmentUtils.parseUrl("https://www.4d4y.com/forum/redirect.php?goto=findpost&ptid=3000001&pid=5000001#pid5000001")
        assertEquals("3000001", post!!.tid)
        assertEquals("5000001", post.postId)
        assertEquals("5000001", FragmentUtils.parseUrl("https://www.4d4y.com/forum/gotopost.php?pid=5000001#pid5000001")!!.postId)
        assertEquals(2, FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001&page=2#top")!!.page)
        assertEquals("200001", FragmentUtils.parseUrl("https://www.4d4y.com/forum/space.php?uid=200001#x")!!.uid)
    }

    @Test
    fun savedAccountsWithBadJsonAreEmpty() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // A plain preferences file stands in for the encrypted store, which Robolectric can't open.
        val store = context.getSharedPreferences("profiles-test", Context.MODE_PRIVATE)
        val settings = HiSettingsHelper(context, store)
        for (json in listOf("null", "not json", "{\"A\":null}", "{\"A\":{}}")) {
            store.edit().putString("PERF_PROFILES", json).commit()
            assertEquals(json, emptyMap<String, Any>(), settings.profiles)
        }
    }

    @Test
    fun accountKeysAreTheSameInATurkishLocale() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        val settings = HiSettingsHelper(ApplicationProvider.getApplicationContext<Context>())
        settings.username = "ali"
        settings.saveCurrentProfile()

        assertNotNull(settings.getProfile("ALI"))
        assertNotNull(settings.getProfile("ali"))
    }
}
