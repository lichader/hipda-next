package com.lichader.hipdanext.data.transfer

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.blacklist.DefaultBlockedKeywords
import com.lichader.hipdanext.data.fonts.FontCatalogue
import com.lichader.hipdanext.data.fonts.FontLibrary
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import com.lichader.hipdanext.ui.theme.TextScale
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpCookie
import java.net.URI
import java.util.Calendar

/** 导出与导入设置: a file exported here and imported on a new phone, what it never holds, and where keywords go. */
@RunWith(AndroidJUnit4::class)
class DefaultSettingsTransferTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    /** The credential store, in a plain file: Robolectric has no keystore. */
    private val credentials = context.getSharedPreferences("credentials-test", Context.MODE_PRIVATE)
    private val settings = HiSettingsHelper(context, credentials)
    private val keywords = DefaultBlockedKeywords(context, settings)
    private val fontsDir = File(context.filesDir, "fonts-test").apply { mkdirs() }
    private val fonts = FontLibrary(FontCatalogue.fonts, fontsDir, File(context.cacheDir, "font-parts-test"))
    private val transfer = DefaultSettingsTransfer(context, settings, keywords, fonts).also {
        it.now = { Calendar.getInstance().apply { clear(); set(2026, 11, 10, 9, 30) }.timeInMillis }
    }

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        settings.username = "old_phone_user"
    }

    /** This phone's settings, as a user might have them. */
    private fun setUpOldPhone() {
        settings.forums = listOf(7, 2, 57)
        settings.tailText = "来自手机"
        settings.tailUrl = "example.com"
        settings.isAddTail = true
        settings.theme = HiSettingsHelper.THEME_MODE_DARK
        settings.darkTheme = HiSettingsHelper.THEME_BLACK
        settings.isWallpaperColors = true
        settings.fontScale = 112
        File(fontsDir, "LXGWWenKaiLite-Regular.ttf").writeText("font")
        settings.font = "LXGWWenKaiLite-Regular.ttf"
        settings.isNotiTaskEnabled = true
        settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, true)
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, "23:00")
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_END, "07:00")
        keywords.add("代购")
        keywords.add("抽奖")
    }

    /** Back to a new phone's settings, with no account. */
    private fun newPhone() {
        prefs.edit(commit = true) { clear() }
        credentials.edit(commit = true) { clear() }
        context.getSharedPreferences("BlockedKeywords", 0).edit(commit = true) { clear() }
        fontsDir.listFiles()?.forEach { it.delete() }
        settings.reload()
    }

    private fun exported(): File = runBlocking { transfer.export() }

    @Test
    fun theFileIsNamedForTheDayAndSharedFromTheCache() {
        val file = exported()

        assertEquals("HiPDA Next 设置 2026-12-10.json", file.name)
        assertEquals(File(context.cacheDir, DefaultSettingsTransfer.EXPORT_DIR), file.parentFile)
        val json = JSONObject(file.readText())
        assertEquals("hipda-next", json.getString("app"))
        assertEquals(1, json.getInt("version"))
        assertTrue(json.getString("exported").startsWith("2026-12-10T09:30:00"))
    }

    @Test
    fun aNewPhoneImportsWhatTheOldOneExported() {
        setUpOldPhone()
        val before = transfer.current()
        val file = exported()
        newPhone()
        settings.username = "new_phone_user"

        val read = runBlocking { transfer.read(Uri.fromFile(file)) }
        assertEquals("HiPDA Next 设置 2026-12-10", read.name)
        val download = transfer.apply(read.settings)

        // The font is a library font, not on the new phone yet: it downloads, then is chosen.
        assertEquals(FontCatalogue.fonts.first(), download)
        assertEquals("", settings.font)
        assertEquals(before.copy(appearance = before.appearance!!.copy(font = "")), transfer.current())
        assertEquals(listOf(7, 2, 57), settings.forums)
        assertEquals(HiSettingsHelper.THEME_MODE_DARK, settings.theme)
        assertEquals(112, TextScale.percent(context))
        assertEquals(listOf("抽奖", "代购"), keywords.keywords().map { it.word })
    }

    @Test
    fun aFontOnThePhoneIsChosenAtOnceAndAnImportedOneStaysOnItsPhone() {
        setUpOldPhone()
        val file = runBlocking { transfer.read(Uri.fromFile(exported())) }.settings
        settings.font = ""

        assertNull(transfer.apply(file))
        assertEquals("LXGWWenKaiLite-Regular.ttf", settings.font)

        File(fontsDir, "MyFont.ttf").writeText("font")
        settings.font = "MyFont.ttf"
        val mine = SettingsFileFormat.read(exported().readText())
        assertNull("an imported font file isn't in the file", mine.appearance!!.font)
        settings.font = ""
        transfer.apply(mine)
        assertEquals("the font isn't changed", "", settings.font)
    }

    @Test
    fun keywordsImportedWithoutAnAccountWaitForTheNextLogin() {
        setUpOldPhone()
        val file = exported()
        newPhone()

        transfer.apply(runBlocking { transfer.read(Uri.fromFile(file)) }.settings)
        settings.username = "new_phone_user"
        assertEquals(emptyList<String>(), keywords.keywords().map { it.word })
        keywords.adoptPending()

        assertEquals(listOf("抽奖", "代购"), keywords.keywords().map { it.word })
    }

    @Test
    fun aFileThatIsNoSettingsFileIsRefused() {
        val text = File(context.cacheDir, "notes.json").apply { writeText("""{"app":"other"}""") }
        val big = File(context.cacheDir, "big.json").apply { writeText("x".repeat(SettingsFileFormat.MAX_BYTES + 1)) }

        assertThrows(InvalidSettingsFileException::class.java) { runBlocking { transfer.read(Uri.fromFile(text)) } }
        assertThrows(InvalidSettingsFileException::class.java) { runBlocking { transfer.read(Uri.fromFile(big)) } }
        assertThrows(InvalidSettingsFileException::class.java) { runBlocking { transfer.read(Uri.fromFile(File(context.cacheDir, "gone.json"))) } }
    }

    /**
     * The file never holds the account, its password, session or cookies, nor anything else outside the settings it
     * names: a key added to the file fails here until it is added to the list on purpose.
     */
    @Test
    fun theFileNeverHoldsCredentialsCookiesOrOtherKeys() {
        setUpOldPhone()
        settings.username = SECRET + "user"
        settings.password = SECRET + "password"
        settings.uid = SECRET + "uid"
        settings.secQuestion = SECRET + "question"
        settings.secAnswer = SECRET + "answer"
        settings.saveCurrentProfile()
        credentials.edit(commit = true) {
            putString("PERF_PASSWORD", SECRET + "saved password")
            putString("PERF_SECANSWER", SECRET + "saved answer")
        }
        // What older versions kept unencrypted, and the settings that belong to this phone only.
        prefs.edit(commit = true) {
            putString("PERF_USERNAME", SECRET + "user")
            putString("PERF_PASSWORD", SECRET + "password")
            putString("PERF_UID", SECRET + "uid")
            putString(HiSettingsHelper.PERF_FORUM_SERVER, SECRET + "server")
            putString(HiSettingsHelper.PERF_IMAGE_HOST, SECRET + "image host")
            putString(HiSettingsHelper.PERF_NOTI_SOUND, SECRET + "content://media/sound")
            putString(HiSettingsHelper.PERF_BLACKLIST, SECRET + "blocked user")
            putBoolean(HiSettingsHelper.PERF_ERROR_REPORT_MODE, true)
        }
        PersistentCookieStore(context.getSharedPreferences("cookies-test", Context.MODE_PRIVATE)).add(
            URI("https://forum.invalid/"),
            HttpCookie("cdb_auth", SECRET + "cookie").apply { path = "/" },
        )
        keywords.add("still exported")

        val text = exported().readText()

        assertFalse(text, text.contains(SECRET))
        assertFalse(text, text.contains("cdb_"))
        val json = JSONObject(text)
        assertEquals(setOf("app", "version", "exported", "settings"), json.keys().asSequence().toSet())
        val groups = json.getJSONObject("settings")
        assertEquals(setOf("forums", "tail", "appearance", "notifications", "keywords"), groups.keys().asSequence().toSet())
        assertEquals(setOf("on", "text", "url"), groups.getJSONObject("tail").keys().asSequence().toSet())
        assertEquals(
            setOf("theme", "black", "wallpaperColors", "textSize", "font"),
            groups.getJSONObject("appearance").keys().asSequence().toSet(),
        )
        assertEquals(setOf("on", "silent", "silentBegin", "silentEnd"), groups.getJSONObject("notifications").keys().asSequence().toSet())
    }

    private companion object {
        const val SECRET = "SECRET-7f3a-"
    }
}
