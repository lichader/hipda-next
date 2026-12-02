package com.lichader.hipdanext

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.FragmentUtils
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
    fun savedAccountsWithBadJsonAreEmpty() {
        val settings = HiSettingsHelper(ApplicationProvider.getApplicationContext<Context>())
        for (json in listOf("null", "not json", "{\"A\":null}", "{\"A\":{}}")) {
            HiSettingsHelper::class.java.getDeclaredField("mProfiles").apply { isAccessible = true }.set(settings, json)
            assertEquals(json, emptyMap<String, Any>(), settings.getProfiles())
        }
    }

    @Test
    fun accountKeysAreTheSameInATurkishLocale() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))
        val settings = HiSettingsHelper(ApplicationProvider.getApplicationContext<Context>())
        settings.setUsername("ali")
        settings.saveCurrentProfile()

        assertNotNull(settings.getProfile("ALI"))
        assertNotNull(settings.getProfile("ali"))
    }
}
