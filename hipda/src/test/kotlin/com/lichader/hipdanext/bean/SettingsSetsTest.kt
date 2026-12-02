package com.lichader.hipdanext.bean

import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** TD-20: set-valued settings never change the sets SharedPreferences hands out, and save in one step. */
@RunWith(AndroidJUnit4::class)
class SettingsSetsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    /** The keys changed while [block] runs, one entry per change notification. */
    private fun changes(block: () -> Unit): List<String?> {
        val keys = mutableListOf<String?>()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> keys += key }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        block()
        shadowOf(Looper.getMainLooper()).idle()
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        return keys
    }

    @Test
    fun sortingByPostTimeLeavesTheStoredSetAlone() {
        prefs.edit().putStringSet(HiSettingsHelper.PERF_SORTBYPOSTTIME_BY_FORUM, setOf("2")).commit()
        val settings = HiSettingsHelper(context)
        val handedOut = prefs.getStringSet(HiSettingsHelper.PERF_SORTBYPOSTTIME_BY_FORUM, null)!!

        settings.setSortByPostTime(7, true)

        assertEquals(setOf("2"), handedOut)
        assertTrue(settings.isSortByPostTime(7))
    }

    @Test
    fun sortingByPostTimeIsSavedInOneStep() {
        val settings = HiSettingsHelper(context)

        val keys = changes { settings.setSortByPostTime(7, true) }
        assertEquals(listOf(HiSettingsHelper.PERF_SORTBYPOSTTIME_BY_FORUM), keys)
        assertTrue(HiSettingsHelper(context).isSortByPostTime(7))

        changes { settings.setSortByPostTime(7, false) }
        assertFalse(HiSettingsHelper(context).isSortByPostTime(7))
    }

    @Test
    fun forumsAndMenusAreSavedInOneStepEach() {
        val settings = HiSettingsHelper(context)

        assertEquals(listOf(HiSettingsHelper.PERF_FORUMS), changes { settings.setForums(listOf(2, 6)) })
        assertEquals(listOf(HiSettingsHelper.PERF_FREQ_MENUS), changes { settings.setFreqMenus(setOf("1")) })
        assertEquals(listOf(2, 6), HiSettingsHelper(context).getForums())
        assertEquals(setOf("1"), HiSettingsHelper(context).getFreqMenus())
    }

    @Test
    fun theCollectionsSettingsHandOutCannotBeChanged() {
        prefs.edit().putStringSet(HiSettingsHelper.PERF_FREQ_MENUS, setOf("1", "2")).commit()
        val settings = HiSettingsHelper(context)

        assertThrows(UnsupportedOperationException::class.java) { settings.getFreqMenus().add("3") }
        assertThrows(UnsupportedOperationException::class.java) { settings.getForums().add(9) }
        assertEquals(setOf("1", "2"), prefs.getStringSet(HiSettingsHelper.PERF_FREQ_MENUS, null))
    }
}
