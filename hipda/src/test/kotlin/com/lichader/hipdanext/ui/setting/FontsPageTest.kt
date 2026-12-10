package com.lichader.hipdanext.ui.setting

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.R
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.data.fonts.FontDownloadException
import com.lichader.hipdanext.data.fonts.FontLibrary
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.theme.AppFontTest
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.utils.Utils
import okhttp3.Cookie
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 自定义字体's page with its view model, downloading from a local server that stands in for a font project's
 * release on GitHub: a font is chosen once it matches, a failure waits for 重试, and 取消 and 删除 leave no file.
 */
@RunWith(AndroidJUnit4::class)
class FontsPageTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val settings by lazy { SingletonEntryPoint.get().settings() }
    private val fontBytes = ByteArray(200_000) { (it % 251).toByte() }
    private val partDir by lazy { File(context.cacheDir, "font-downloads") }
    private lateinit var viewModel: FontsViewModel

    /** What the page asked for that its view model doesn't do. */
    private val asked = mutableListOf<SettingsAction>()

    @Before
    fun setUp() {
        TestSetup.offline()
        server.start()
    }

    @After
    fun tearDown() {
        if (::viewModel.isInitialized) viewModel.cancelDownload()
        server.shutdown()
    }

    private val font by lazy {
        LibraryFont(
            name = "测试楷体", style = "楷体", file = "TestKai-Regular.ttf", url = server.url("/download/v1/TestKai-Regular.ttf").toString(),
            size = fontBytes.size.toLong(), sha256 = sha256(fontBytes), version = "v1", preview = R.drawable.font_preview_lxgw_wenkai_lite,
            author = "作者", license = "SIL OFL 1.1", project = "https://example.invalid/project",
        )
    }

    private val installed get() = File(Utils.getFontsDir(), font.file)

    /** The page with the 字体库 holding [font], as the settings screen hands it the actions. */
    private fun show() {
        viewModel = FontsViewModel(FontLibrary(listOf(font), Utils.getFontsDir(), partDir), settings)
        val deadline = System.currentTimeMillis() + 10_000
        while (!listed()) {
            check(System.currentTimeMillis() < deadline) { "the fonts weren't listed" }
            Thread.sleep(10)
            ShadowLooper.idleMainLooper()
        }
        compose.setContent {
            HiPdaTheme {
                val state by viewModel.state.collectAsState()
                FontsPage(state, onBack = null) { action ->
                    when (action) {
                        is SettingsAction.ChooseFont -> viewModel.choose(action.name)
                        is SettingsAction.DeleteFont -> viewModel.delete(action.name)
                        is SettingsAction.DownloadFont -> viewModel.download(action.font)
                        SettingsAction.CancelFontDownload -> viewModel.cancelDownload()
                        SettingsAction.RetryFontDownload -> viewModel.retry()
                        else -> asked += action
                    }
                }
            }
        }
    }

    private fun serve(bytes: ByteArray = fontBytes) = server.enqueue(MockResponse().setBody(Buffer().write(bytes)))

    private fun tap(text: String) = compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()

    private fun waitFor(text: String, substring: Boolean = false) = compose.waitUntil(10_000) {
        compose.waitForIdle()
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }

    /** Whether the fonts on the phone, read off the main thread, are listed, and the 字体库's others. */
    private fun listed(): Boolean {
        val state = viewModel.state.value
        val onPhone = Utils.getFontsDir().list().orEmpty().toSet()
        return state.installed.map { it.file.name }.toSet() == onPhone && state.library.map { it.file } == listOf(font.file) - onPhone
    }

    /** Waits for the download to end and the fonts to be listed again. */
    private fun waitUntilDone() = compose.waitUntil(10_000) {
        compose.waitForIdle()
        viewModel.state.value.download == null && listed()
    }

    private fun assertNoFile() {
        assertFalse("no font", installed.exists())
        assertEquals("no part of one", emptyList<String>(), partDir.list().orEmpty().toList())
    }

    @Test
    fun anUnforeseenFailureIsShownNotThrown() {
        // An address OkHttp refuses throws no IOException.
        val broken = font.copy(url = "not an address")
        viewModel = FontsViewModel(FontLibrary(listOf(broken), Utils.getFontsDir(), partDir), settings)

        viewModel.download(broken)
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.state.value.failure == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
            ShadowLooper.idleMainLooper()
        }

        assertEquals(FontDownloadException.Reason.STORAGE, viewModel.state.value.failure?.reason)
        assertNull(viewModel.state.value.download)
    }

    @Test
    fun aDownloadShowsItsProgressAndTheFontIsChosenOnceItMatches() {
        // Slow enough to show how far it is.
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).throttleBody(25_000, 250, TimeUnit.MILLISECONDS))
        show()
        compose.onNodeWithText("测试楷体").assertExists()
        compose.onNode(hasText(NO_FONT) and hasClickAction()).assertIsSelected()

        tap("下载")
        waitFor("正在下载", substring = true)
        compose.onNodeWithText("取消").assertExists()
        assertFalse("not there until it matches", installed.exists())
        waitUntilDone()

        assertArrayEquals(fontBytes, installed.readBytes())
        assertEquals(font.file, settings.font)
        assertEquals(emptyList<String>(), partDir.list().orEmpty().toList())
        // Now on the phone and chosen, no longer in the 字体库.
        compose.onNode(hasText("测试楷体") and hasClickAction()).assertIsSelected()
        compose.onNode(hasText(NO_FONT) and hasClickAction()).assertIsNotSelected()
        compose.onNodeWithText("下载").assertDoesNotExist()
        compose.onNodeWithText("字体库").assertDoesNotExist()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun gitHubGetsNoForumCookiesOrHeaders() {
        // The forum session's cookie, as the forum's client would send it to this host.
        val url = server.url("/")
        SingletonEntryPoint.get().okHttpHelper().client.cookieJar.saveFromResponse(
            url,
            listOf(Cookie.Builder().name("cdb_auth").value("session").domain(url.host).path("/").build()),
        )
        serve()
        show()

        tap("下载")
        waitUntilDone()

        val request = server.takeRequest()
        assertNull(request.getHeader("Cookie"))
        assertTrue(request.getHeader("User-Agent").orEmpty().startsWith("okhttp/"))
        assertEquals(font.file, settings.font)
    }

    @Test
    fun aFileThatDoesNotMatchShowsWhyAndWaitsForRetry() {
        serve(fontBytes.copyOf().also { it[0] = 1 })
        serve()
        show()

        tap("下载")
        waitFor("下载的文件和预期的不一样", substring = true)
        compose.onNodeWithText("再用「导入字体」导入", substring = true).assertExists()
        assertNoFile()
        assertEquals("", settings.font)
        compose.waitForIdle()
        assertEquals("not tried again by itself", 1, server.requestCount)

        tap("重试")
        waitUntilDone()
        assertEquals(2, server.requestCount)
        assertArrayEquals(fontBytes, installed.readBytes())
        assertEquals(font.file, settings.font)
    }

    @Test
    fun aConnectionThatBreaksOffShowsWhyAndLeavesNoFile() {
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        show()

        tap("下载")
        waitFor("连不上 GitHub", substring = true)
        compose.onNode(hasText("重试") and hasClickAction()).assertExists()
        assertNoFile()
        assertEquals("", settings.font)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun cancelStopsTheDownloadAndLeavesNoFile() {
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).throttleBody(16 * 1024, 1, TimeUnit.SECONDS))
        show()

        tap("下载")
        // Part of the font has arrived.
        compose.waitUntil(10_000) {
            compose.waitForIdle()
            (viewModel.state.value.download?.received ?: 0) > 0
        }
        tap("取消")
        waitUntilDone()

        assertNoFile()
        assertEquals("", settings.font)
        compose.onNode(hasText("下载") and hasClickAction()).assertExists()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun deletingTheChosenFontGoesBackToTheSystemFont() {
        AppFontTest.importFont()
        settings.font = AppFontTest.FONT
        show()
        compose.onNode(hasText(AppFontTest.FONT) and hasClickAction()).assertIsSelected()

        compose.onNodeWithContentDescription("删除${AppFontTest.FONT}").performClick()
        compose.onNode(hasText("确定") and hasClickAction()).performClick()
        compose.waitForIdle()

        assertFalse(File(Utils.getFontsDir(), AppFontTest.FONT).exists())
        assertEquals("", settings.font)
        compose.onNode(hasText(NO_FONT) and hasClickAction()).assertIsSelected()
        compose.onNodeWithText(AppFontTest.FONT).assertDoesNotExist()
    }

    @Test
    fun deletingAnotherFontKeepsTheChoice() {
        AppFontTest.importFont()
        File(Utils.getFontsDir(), "other.ttf").writeBytes(File(Utils.getFontsDir(), AppFontTest.FONT).readBytes())
        settings.font = AppFontTest.FONT
        show()

        compose.onNodeWithContentDescription("删除other.ttf").performClick()
        compose.onNode(hasText("确定") and hasClickAction()).performClick()
        compose.waitForIdle()

        assertFalse(File(Utils.getFontsDir(), "other.ttf").exists())
        assertEquals(AppFontTest.FONT, settings.font)
        compose.onNode(hasText(AppFontTest.FONT) and hasClickAction()).assertIsSelected()
    }

    private companion object {
        fun sha256(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
