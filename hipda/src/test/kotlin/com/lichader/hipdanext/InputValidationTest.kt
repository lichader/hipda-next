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

        assertEquals(FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001"), args)
        assertEquals(FragmentArgs.Thread("3000001", page = 2), FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001&page=2"))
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
            assertEquals(
                url,
                FragmentArgs.Thread("3000001", ThreadScreenActivity.LAST_PAGE, ThreadScreenActivity.LAST_FLOOR_OF_PAGE),
                FragmentUtils.parseUrl(url),
            )
        }
    }

    @Test
    fun aFragmentDoesNotChangeWhereALinkGoes() {
        assertEquals(
            FragmentArgs.Thread("3000001", postId = "5000001"),
            FragmentUtils.parseUrl("https://www.4d4y.com/forum/redirect.php?goto=findpost&ptid=3000001&pid=5000001#pid5000001"),
        )
        assertEquals(FragmentArgs.Thread(null, postId = "5000001"), FragmentUtils.parseUrl("https://www.4d4y.com/forum/gotopost.php?pid=5000001#pid5000001"))
        assertEquals(FragmentArgs.Thread("3000001", page = 2), FragmentUtils.parseUrl("https://www.4d4y.com/forum/viewthread.php?tid=3000001&page=2#top"))
        assertEquals(FragmentArgs.UserInfo("200001"), FragmentUtils.parseUrl("https://www.4d4y.com/forum/space.php?uid=200001#x"))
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
