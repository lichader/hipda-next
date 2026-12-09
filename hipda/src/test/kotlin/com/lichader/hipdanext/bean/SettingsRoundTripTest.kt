package com.lichader.hipdanext.bean

import android.content.Context
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Every setting is saved under its key with its type, reads back the same in a new instance, and has its default
 * when nothing is saved: users' settings must read back the same whatever the class is written in. A plain
 * preferences file stands in for the encrypted credential store, which Robolectric can't open.
 */
@RunWith(AndroidJUnit4::class)
class SettingsRoundTripTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)
    private val store = context.getSharedPreferences("settings-test", Context.MODE_PRIVATE)

    private fun settings() = HiSettingsHelper(context, store)

    /** The app's start-up saves a few settings (the installed version); each test starts with none. */
    @Before
    fun setUp() {
        prefs.edit().clear().commit()
    }

    @Test
    fun theKeysKeepTheirNames() {
        assertEquals(
            listOf(
                "PERF_SHOWSTICKTHREADS", "PERF_SORTBYPOSTTIME_BY_FORUM", "PERF_ADDTAIL", "PERF_TAILTEXT", "PERF_TAILURL",
                "PERF_THEME", "PERF_WALLPAPER_COLORS", "PERF_NIGHT_THEME", "PERF_FONT", "PERF_FORUMS2", "PERF_ENCODEUTF8",
                "PERF_MAX_POSTS_IN_PAGE", "PERF_LAST_FORUM_ID", "PERF_ERROR_REPORT_MODE", "PERF_INSTALLED_VERSION",
                "PERF_NOTI_TASK_ENABLED", "PERF_NOTI_JOB_LAST_TIME", "PERF_NOTI_SOUND", "PERF_NOTI_SILENT_MODE",
                "PERF_NOTI_SILENT_BEGIN", "PERF_NOTI_SILENT_END", "PERF_THREAD_TYPE_ID_", "PERF_LAST_TASK_TIME",
                "PERF_CACHE_SIZE_IN_MB", "PERF_FORUM_SERVER", "PERF_IMAGE_HOST", "PERF_IMAGE_HOST_UPDATE_TIME",
                "PERF_MAX_UPLOAD_FILE_SIZE", "PERF_BLACKLIST", "PERF_BLACKLIST_SYNC_TIME",
            ),
            listOf(
                HiSettingsHelper.PERF_SHOWSTICKTHREADS, HiSettingsHelper.PERF_SORTBYPOSTTIME_BY_FORUM,
                HiSettingsHelper.PERF_ADDTAIL, HiSettingsHelper.PERF_TAILTEXT, HiSettingsHelper.PERF_TAILURL,
                HiSettingsHelper.PERF_THEME_MODE, HiSettingsHelper.PERF_WALLPAPER_COLORS, HiSettingsHelper.PERF_DARK_THEME,
                HiSettingsHelper.PERF_FONT, HiSettingsHelper.PERF_FORUMS, HiSettingsHelper.PERF_ENCODEUTF8,
                HiSettingsHelper.PERF_MAX_POSTS_IN_PAGE, HiSettingsHelper.PERF_LAST_FORUM_ID,
                HiSettingsHelper.PERF_ERROR_REPORT_MODE, HiSettingsHelper.PERF_INSTALLED_VERSION,
                HiSettingsHelper.PERF_NOTI_TASK_ENABLED, HiSettingsHelper.PERF_NOTI_JOB_LAST_TIME,
                HiSettingsHelper.PERF_NOTI_SOUND, HiSettingsHelper.PERF_NOTI_SILENT_MODE,
                HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, HiSettingsHelper.PERF_NOTI_SILENT_END,
                HiSettingsHelper.PERF_THREAD_TYPE_ID_PREFIX, HiSettingsHelper.PERF_LAST_TASK_TIME,
                HiSettingsHelper.PERF_CACHE_SIZE_IN_MB, HiSettingsHelper.PERF_FORUM_SERVER, HiSettingsHelper.PERF_IMAGE_HOST,
                HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, HiSettingsHelper.PERF_MAX_UPLOAD_FILE_SIZE,
                HiSettingsHelper.PERF_BLACKLIST, HiSettingsHelper.PERF_BLACKLIST_SYNC_TIME,
            ),
        )
        assertEquals(
            listOf("auto", "light", "dark", "dark", "black", 12),
            listOf(
                HiSettingsHelper.THEME_MODE_AUTO, HiSettingsHelper.THEME_MODE_LIGHT, HiSettingsHelper.THEME_MODE_DARK,
                HiSettingsHelper.THEME_DARK, HiSettingsHelper.THEME_BLACK, HiSettingsHelper.MAX_TAIL_TEXT_LENGTH,
            ),
        )
    }

    @Test
    fun withNothingSavedEachSettingHasItsDefault() {
        val settings = settings()

        assertEquals("", settings.username)
        assertEquals("", settings.uid)
        assertEquals("", settings.secQuestion)
        assertEquals("", settings.password)
        assertEquals("", settings.secAnswer)
        assertFalse(settings.isLoginInfoValid)
        assertTrue(settings.isCredentialStorageAvailable)
        assertEquals(emptyMap<String, Profile>(), settings.profiles)
        assertFalse(settings.isShowStickThreads)
        assertFalse(settings.isSortByPostTime(7))
        assertFalse(settings.isAddTail)
        assertEquals("", settings.tailText)
        assertEquals("", settings.tailUrl)
        assertEquals("", settings.tailStr)
        assertFalse(settings.isWallpaperColors)
        assertEquals("auto", settings.theme)
        assertEquals("dark", settings.darkTheme)
        assertEquals("", settings.font)
        assertEquals(HiUtils.DEFAULT_FORUMS.toList(), settings.forums)
        assertFalse(settings.isEncodeUtf8)
        assertEquals("GBK", settings.encode)
        assertFalse(settings.isErrorReportMode)
        assertFalse(settings.isNotiTaskEnabled)
        assertEquals(emptyList<String>(), settings.blacklists)
        assertFalse(settings.isInBlacklist("user_1"))
        assertEquals(50, settings.maxPostsInPage)
        assertEquals(0, settings.lastForumId)
        assertEquals("", settings.getThreadTypeId(HiUtils.FID_BS))
        assertEquals("", settings.installedVersion)
        assertEquals(17, settings.postTextSize)
        assertEquals("https://www.4d4y.com", settings.forumServer)
        assertEquals("https://img02.4d4y.com", settings.imageHost)
        assertEquals("fallback", settings.getStringValue(HiSettingsHelper.PERF_NOTI_SOUND, "fallback"))
        assertEquals(7L, settings.getLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 7L))
        assertEquals(3, settings.getIntValue("PERF_TEST_INT", 3))
        assertTrue(settings.getBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, true))
        assertFalse(settings.isInSilentMode)
        assertEquals(8 * 1024 * 1024, settings.maxUploadFileSize)
        assertEquals(NotiHelper.DEFAUL_SLIENT_BEGIN, settings.silentBegin)
        assertEquals(NotiHelper.DEFAUL_SLIENT_END, settings.silentEnd)
        assertNull(settings.blacklistSyncTime)
        assertNull(settings.notiJobLastRunTime)
        assertEquals(0L, settings.lastCheckSmsTime)
        assertTrue(settings.isCheckSms)

        // Reading the settings writes nothing.
        assertEquals(emptyMap<String, Any>(), prefs.all)
        assertEquals(emptyMap<String, Any>(), store.all)
        // Except 字体大小, which carries over the old text sizes the first time it is read.
        assertEquals(TextScale.FOLLOW_SYSTEM, settings.fontScale)
        assertEquals(mapOf(TextScale.KEY to TextScale.FOLLOW_SYSTEM), prefs.all)
    }

    @Test
    fun eachSettingIsSavedUnderItsKeyWithItsType() {
        val before = System.currentTimeMillis()
        changeEverySetting(settings())
        val after = System.currentTimeMillis()

        val saved = prefs.all.toMutableMap()
        val blacklistSynced = saved.remove("PERF_BLACKLIST_SYNC_TIME") as Long
        val notiJobRan = saved.remove("PERF_NOTI_JOB_LAST_TIME") as Long
        assertTrue(blacklistSynced in before..after)
        assertTrue(notiJobRan in before..after)
        assertEquals(
            mapOf<String, Any>(
                "PERF_SHOWSTICKTHREADS" to true,
                "PERF_SORTBYPOSTTIME_BY_FORUM" to setOf("7"),
                "PERF_ADDTAIL" to true,
                "PERF_TAILTEXT" to "尾巴",
                "PERF_TAILURL" to "example.invalid/tail",
                "PERF_WALLPAPER_COLORS" to true,
                "PERF_THEME" to "dark",
                "PERF_NIGHT_THEME" to "black",
                "PERF_FONT" to "font.ttf",
                "PERF_FORUMS2" to "2,6,",
                "PERF_ENCODEUTF8" to true,
                "PERF_ERROR_REPORT_MODE" to true,
                "PERF_NOTI_TASK_ENABLED" to true,
                "PERF_BLACKLIST" to "user_1\nuser_2",
                "PERF_FONT_SCALE" to 120,
                "PERF_MAX_POSTS_IN_PAGE" to 25,
                "PERF_LAST_FORUM_ID" to 6,
                "PERF_THREAD_TYPE_ID_6" to "12",
                "PERF_INSTALLED_VERSION" to "3-dev.1+abc1234",
                "PERF_FORUM_SERVER" to "https://forum.invalid",
                "PERF_IMAGE_HOST" to "https://img.invalid",
                "PERF_NOTI_SOUND" to "content://sound",
                "PERF_IMAGE_HOST_UPDATE_TIME" to 5L,
                "PERF_TEST_INT" to 3,
                "PERF_NOTI_SILENT_MODE" to true,
                "PERF_NOTI_SILENT_BEGIN" to "00:00",
                "PERF_NOTI_SILENT_END" to "23:59",
                "PERF_MAX_UPLOAD_FILE_SIZE" to 1048576,
            ),
            saved,
        )

        val credentials = store.all.toMutableMap()
        val profiles = credentials.remove("PERF_PROFILES") as String
        assertTrue(profiles, profiles.startsWith("""{"SOMEONE":{"username":"someone","uid":"100001","secQuestion":"1","lastLogin":"""))
        // The password and the security answer stay in memory (#4).
        assertEquals(mapOf("PERF_USERNAME" to "someone", "PERF_UID" to "100001", "PERF_SECQUESTION" to "1"), credentials)
    }

    @Test
    fun eachSettingReadsBackInANewInstance() {
        val before = System.currentTimeMillis()
        changeEverySetting(settings())
        val after = System.currentTimeMillis()

        val settings = settings()

        assertEquals("someone", settings.username)
        assertEquals("100001", settings.uid)
        assertEquals("1", settings.secQuestion)
        assertEquals("", settings.password)
        assertEquals("", settings.secAnswer)
        assertEquals("100001", settings.getProfile("SomeOne")!!.uid)
        assertEquals(setOf("SOMEONE"), settings.profiles.keys)
        assertTrue(settings.isShowStickThreads)
        assertTrue(settings.isSortByPostTime(7))
        assertFalse(settings.isSortByPostTime(2))
        assertTrue(settings.isAddTail)
        assertEquals("尾巴", settings.tailText)
        assertEquals("example.invalid/tail", settings.tailUrl)
        assertEquals("[url=https://example.invalid/tail][size=1]尾巴[/size][/url]", settings.tailStr)
        assertTrue(settings.isWallpaperColors)
        assertEquals("dark", settings.theme)
        assertEquals("black", settings.darkTheme)
        assertEquals("font.ttf", settings.font)
        assertEquals(listOf(2, 6), settings.forums)
        assertTrue(settings.isEncodeUtf8)
        assertEquals("UTF-8", settings.encode)
        assertTrue(settings.isErrorReportMode)
        assertTrue(settings.isNotiTaskEnabled)
        assertEquals(listOf("user_1", "user_2"), settings.blacklists)
        assertTrue(settings.isInBlacklist("user_2"))
        assertEquals(120, settings.fontScale)
        assertEquals(25, settings.maxPostsInPage)
        assertEquals(6, settings.lastForumId)
        assertEquals("12", settings.getThreadTypeId(6))
        assertEquals("3-dev.1+abc1234", settings.installedVersion)
        assertEquals("https://forum.invalid", settings.forumServer)
        assertEquals("https://img.invalid", settings.imageHost)
        assertEquals("content://sound", settings.getStringValue(HiSettingsHelper.PERF_NOTI_SOUND, ""))
        assertEquals(5L, settings.getLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 0))
        assertEquals(3, settings.getIntValue("PERF_TEST_INT", 0))
        assertTrue(settings.getBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, false))
        assertEquals("00:00", settings.silentBegin)
        assertEquals("23:59", settings.silentEnd)
        assertEquals(1048576, settings.maxUploadFileSize)
        assertTrue(settings.blacklistSyncTime!!.time in before..after)
        assertTrue(settings.notiJobLastRunTime!!.time in before..after)
        // Not saved: these start again with each instance.
        assertEquals(0L, settings.lastCheckSmsTime)
        assertTrue(settings.isCheckSms)
    }

    @Test
    fun theSameInstanceShowsEachChangeAtOnce() {
        val settings = settings()
        val before = System.currentTimeMillis()
        changeEverySetting(settings)
        val after = System.currentTimeMillis()

        assertEquals("someone", settings.username)
        assertEquals("secret-password", settings.password)
        assertEquals("secret-answer", settings.secAnswer)
        assertTrue(settings.isLoginInfoValid)
        assertEquals("尾巴", settings.tailText)
        assertEquals(listOf(2, 6), settings.forums)
        // The list as it was given, empty name included; only the saved one leaves it out.
        assertEquals(listOf("user_1", "", "user_2"), settings.blacklists)
        assertEquals(25, settings.maxPostsInPage)
        assertTrue(settings.lastCheckSmsTime in before..after)
        assertFalse(settings.isCheckSms)
    }

    @Test
    fun settingsThatAreNotKept() {
        val settings = settings()

        settings.maxPostsInPage = 7
        settings.maxPostsInPage = 0
        settings.maxPostsInPage = -5
        settings.forums = emptyList()
        settings.setThreadTypeId(6, "12")
        settings.setThreadTypeId(6, "")

        assertEquals(50, settings.maxPostsInPage)
        assertEquals(HiUtils.DEFAULT_FORUMS.toList(), settings.forums)
        assertEquals("", settings.getThreadTypeId(6))
        assertEquals(emptyMap<String, Any>(), prefs.all)
    }

    @Test
    fun savedValuesAreCleanedWhenRead() {
        prefs.edit()
            .putString("PERF_FORUMS2", "2,abc,,999,6,-1,")
            .putString("PERF_BLACKLIST", "user_1\n\nuser_2\nuser_1\n")
            .commit()

        val settings = settings()

        assertEquals(listOf(2, 6), settings.forums)
        assertEquals(listOf("user_1", "user_2"), settings.blacklists)
    }

    @Test
    fun theTail() {
        val settings = settings()
        settings.isAddTail = true

        settings.tailText = "  尾巴 "
        assertEquals("[size=1]尾巴[/size]", settings.tailStr)
        settings.tailUrl = "https://example.invalid/tail"
        assertEquals("[url=https://example.invalid/tail][size=1]尾巴[/size][/url]", settings.tailStr)
        settings.tailUrl = "http://example.invalid/tail"
        assertEquals("[url=http://example.invalid/tail][size=1]尾巴[/size][/url]", settings.tailStr)
        assertTrue(settings.isAddTail)

        // Each Chinese character counts as two; at most 12.
        settings.tailText = "一二三四五六"
        assertTrue(settings.isAddTail)
        settings.tailText = "一二三四五六七"
        assertFalse(settings.isAddTail)
        settings.tailText = "  "
        assertEquals("", settings.tailStr)
        // Trimmed as Java's trim() trims: a full-width space stays.
        settings.tailText = "　尾巴　"
        assertEquals("[url=http://example.invalid/tail][size=1]　尾巴　[/size][/url]", settings.tailStr)
    }

    @Test
    fun anImageHostTheSiteDoesNotNameIsNotSaved() {
        val settings = settings()
        settings.imageHost = "https://img.invalid"

        settings.imageHost = null

        assertNull(settings.imageHost)
        assertFalse(prefs.contains("PERF_IMAGE_HOST"))
        assertEquals("the next start reads the default", "https://img02.4d4y.com", settings().imageHost)
    }

    @Test
    fun theBlacklistAddsAndRemovesNames() {
        val settings = settings()

        settings.addToBlacklist("user_1")
        settings.addToBlacklist("user_1")
        settings.addToBlacklist("")
        settings.addToBlacklist(null)
        settings.addToBlacklist("user_2")
        settings.removeFromBlacklist("user_1")
        settings.removeFromBlacklist(null)

        assertEquals(listOf("user_2"), settings.blacklists)
        assertEquals("user_2", prefs.getString("PERF_BLACKLIST", null))
        assertFalse(settings().isInBlacklist("user_1"))
        assertTrue(settings().isInBlacklist("user_2"))
    }

    @Test
    fun savedAccountsAreAddedAndRemoved() {
        val settings = settings()
        settings.saveCurrentProfile()
        assertEquals("no username, no account", emptyMap<String, Profile>(), settings.profiles)

        settings.username = "someone"
        settings.saveCurrentProfile()
        settings.username = "other"
        settings.saveCurrentProfile()
        assertEquals(setOf("SOMEONE", "OTHER"), settings().profiles.keys)

        settings.removeProfile("Someone")
        assertEquals(setOf("OTHER"), settings().profiles.keys)
        assertNull(settings().getProfile("someone"))
    }

    @Test
    fun credentialsOlderVersionsSavedUnencryptedMoveIntoTheStore() {
        prefs.edit()
            .putString("PERF_USERNAME", "someone")
            .putString("PERF_PASSWORD", "old-password")
            .putString("PERF_UID", "100001")
            .putString("PERF_SECQUESTION", "1")
            .putString("PERF_SECANSWER", "old-answer")
            .putBoolean("PERF_ADDTAIL", true)
            .commit()

        val settings = settings()
        settings.migrateEncrytSettings()

        assertEquals(mapOf<String, Any>("PERF_ADDTAIL" to true), prefs.all)
        assertEquals(mapOf("PERF_USERNAME" to "someone", "PERF_UID" to "100001", "PERF_SECQUESTION" to "1"), store.all)
        assertEquals("old-password", settings.password)
        assertEquals("old-answer", settings.secAnswer)
        assertEquals("someone", settings().username)
    }

    @Test
    fun reloadReadsWhatWasSavedMeanwhile() {
        val settings = settings()
        prefs.edit()
            .putString("PERF_TAILTEXT", "尾巴")
            .putString("PERF_THEME", "light")
            .putInt("PERF_LAST_FORUM_ID", 6)
            .commit()
        store.edit().putString("PERF_USERNAME", "someone").commit()

        settings.reload()

        assertEquals("尾巴", settings.tailText)
        assertEquals("light", settings.theme)
        assertEquals(6, settings.lastForumId)
        assertEquals("someone", settings.username)
    }

    private fun changeEverySetting(settings: HiSettingsHelper) {
        settings.username = "someone"
        settings.uid = "100001"
        settings.secQuestion = "1"
        settings.password = "secret-password"
        settings.secAnswer = "secret-answer"
        settings.saveCurrentProfile()
        settings.isShowStickThreads = true
        settings.setSortByPostTime(7, true)
        settings.isAddTail = true
        settings.tailText = "尾巴"
        settings.tailUrl = "example.invalid/tail"
        settings.isWallpaperColors = true
        settings.theme = "dark"
        settings.darkTheme = "black"
        settings.font = "font.ttf"
        settings.forums = listOf(2, 6)
        settings.isEncodeUtf8 = true
        settings.isErrorReportMode = true
        settings.isNotiTaskEnabled = true
        settings.blacklists = mutableListOf("user_1", "", "user_2")
        settings.fontScale = 120
        settings.maxPostsInPage = 25
        settings.lastForumId = 6
        settings.setThreadTypeId(6, "12")
        settings.installedVersion = "3-dev.1+abc1234"
        settings.forumServer = "https://forum.invalid"
        settings.imageHost = "https://img.invalid"
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SOUND, "content://sound")
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 5L)
        settings.setIntValue("PERF_TEST_INT", 3)
        settings.setBooleanValue(HiSettingsHelper.PERF_NOTI_SILENT_MODE, true)
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_BEGIN, "00:00")
        settings.setStringValue(HiSettingsHelper.PERF_NOTI_SILENT_END, "23:59")
        settings.maxUploadFileSize = 1048576
        settings.setBlacklistSyncTime()
        settings.setNotiJobLastRunTime()
        settings.lastCheckSmsTime = System.currentTimeMillis()
    }

    @Test
    fun theFontsChosenBeforeAreKeptMostRecentFirst() {
        val settings = settings()
        for (font in listOf("a.ttf", "b.ttf", "", "c.ttf", "a.ttf", "d.ttf")) settings.font = font
        // The system's font is not one of them, nor the one chosen now; three at most.
        assertEquals(listOf("a.ttf", "c.ttf", "b.ttf"), AppFont.recent(prefs))
    }
}
