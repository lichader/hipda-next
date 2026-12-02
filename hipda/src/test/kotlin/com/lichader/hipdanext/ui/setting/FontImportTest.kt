package com.lichader.hipdanext.ui.setting

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

/** TD-21: an imported font's name can't place the file outside the fonts directory. */
@RunWith(AndroidJUnit4::class)
class FontImportTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun anImportedFontKeepsOnlyItsNameAndStaysInTheFontsDirectory() {
        val fonts = folder.newFolder("fonts")

        assertEquals(File(fonts, "evil.ttf"), SettingNestedFragment.fontDestination(fonts, "../../evil.ttf"))
        assertEquals(File(fonts, "a.ttf"), SettingNestedFragment.fontDestination(fonts, "/sdcard/Fonts/a.ttf"))
        assertNull(SettingNestedFragment.fontDestination(fonts, ".."))
        assertNull(SettingNestedFragment.fontDestination(fonts, ""))
    }
}
