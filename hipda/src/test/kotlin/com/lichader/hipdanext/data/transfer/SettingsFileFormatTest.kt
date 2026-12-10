package com.lichader.hipdanext.data.transfer

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.theme.TextScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** The settings file's JSON, written and read back, and what reading leaves out. */
@RunWith(AndroidJUnit4::class)
class SettingsFileFormatTest {

    private val full = SettingsFile(
        forums = listOf(2, 6, 7),
        tail = TailSettings(on = true, text = "来自手机", url = "example.com"),
        appearance = AppearanceSettings(HiSettingsHelper.THEME_MODE_DARK, black = true, wallpaperColors = true, textSize = 112, font = "LXGWWenKaiLite-Regular.ttf"),
        notifications = NotificationSettings(on = true, silent = true, silentBegin = "23:00", silentEnd = "07:00"),
        keywords = listOf("代购", "抽奖"),
    )

    private fun file(settings: String, version: String = "1") = """{"app":"hipda-next","version":$version,"settings":$settings}"""

    private fun invalid(text: String) {
        assertThrows(InvalidSettingsFileException::class.java) { SettingsFileFormat.read(text) }
    }

    @Test
    fun whatIsWrittenReadsBackTheSame() {
        assertEquals(full, SettingsFileFormat.read(SettingsFileFormat.write(full, "2026-12-10T09:00:00+0800")))
    }

    @Test
    fun anythingButASettingsFileIsRefused() {
        invalid("")
        invalid("not json")
        invalid("[1, 2]")
        invalid("""{"app":"other","version":1,"settings":{"forums":[2]}}""")
        invalid("""{"app":"hipda-next","settings":{"forums":[2]}}""")
        invalid(file("""{"forums":[2]}""", version = "0"))
        invalid(file("""{"forums":[2]}""", version = "\"1\""))
        invalid("""{"app":"hipda-next","version":1}""")
        invalid(file("{}"))
        invalid(file("""{"forums":[999],"keywords":[]}"""))
    }

    @Test
    fun aNewerFileGivesWhatThisVersionKnows() {
        val read = SettingsFileFormat.read(
            file("""{"forums":[7,2],"gestures":{"swipe":true},"notifications":{"on":false,"vibrate":true}}""", version = "3"),
        )

        assertEquals(listOf(7, 2), read.forums)
        assertEquals(NotificationSettings(on = false, silent = false, silentBegin = "22:00", silentEnd = "08:00"), read.notifications)
        assertNull(read.appearance)
    }

    @Test
    fun valuesTheAppCannotTakeAreLeftOut() {
        val read = SettingsFileFormat.read(
            file(
                """{
                    "forums": [999, 2, "6", 2, 6],
                    "tail": {"on": true, "text": "这条小尾巴实在是太长了吧"},
                    "appearance": {"theme": "dark", "textSize": 500, "font": "../../shared_prefs/x.xml"},
                    "notifications": {"on": true, "silent": true, "silentBegin": "25:00", "silentEnd": "07:00"},
                    "keywords": ["  代购 ", "", 3, "代购", "抽奖"]
                }""",
            ),
        )

        assertEquals(listOf(2, 6), read.forums)
        assertNull("longer than the forum takes", read.tail)
        assertEquals(AppearanceSettings("dark", black = false, wallpaperColors = false, textSize = TextScale.FOLLOW_SYSTEM, font = null), read.appearance)
        assertEquals(NotificationSettings(on = true, silent = false, silentBegin = "22:00", silentEnd = "08:00"), read.notifications)
        assertEquals(listOf("代购", "抽奖"), read.keywords)
    }

    @Test
    fun anUnknownThemeLeavesTheAppearanceOut() {
        val read = SettingsFileFormat.read(file("""{"forums":[2],"appearance":{"theme":"purple"}}"""))

        assertNull(read.appearance)
    }
}
