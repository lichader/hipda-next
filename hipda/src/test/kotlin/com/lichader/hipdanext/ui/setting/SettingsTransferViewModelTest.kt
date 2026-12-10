package com.lichader.hipdanext.ui.setting

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.data.fonts.FontCatalogue
import com.lichader.hipdanext.data.fonts.FontDownloadException
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.data.transfer.AppearanceSettings
import com.lichader.hipdanext.data.transfer.ImportedFile
import com.lichader.hipdanext.data.transfer.InvalidSettingsFileException
import com.lichader.hipdanext.data.transfer.NotificationSettings
import com.lichader.hipdanext.data.transfer.SettingsFile
import com.lichader.hipdanext.data.transfer.SettingsTransfer
import com.lichader.hipdanext.data.transfer.TailSettings
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 导出与导入设置: what 导入这些设置？ lists, and what an import, a cancel and a bad file do. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsTransferViewModelTest {

    private val transfer = FakeTransfer()
    private val account = FakeAccount()
    private val uri = Uri.parse("content://downloads/1")

    private val file = SettingsFile(
        forums = listOf(2, 6, 7),
        tail = TailSettings(on = false, text = "", url = ""),
        appearance = AppearanceSettings(HiSettingsHelper.THEME_MODE_AUTO, black = false, wallpaperColors = false, textSize = 112, font = FontCatalogue.fonts.first().file),
        notifications = NotificationSettings(on = true, silent = true, silentBegin = "23:00", silentEnd = "07:00"),
        keywords = listOf("代购", "抽奖", "砍一刀", "求助"),
    )

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theSheetListsEachGroupTheFileHolds() {
        transfer.file = ImportedFile("HiPDA Next 设置 2026-12-10", file)
        val model = SettingsTransferViewModel(transfer, account)

        model.read(uri)

        assertEquals(
            ImportPreview(
                "HiPDA Next 设置 2026-12-10",
                listOf(
                    ImportRow("版面", "Discovery、Buy & Sell、Geek Talks"),
                    ImportRow("外观与字号", "跟随系统 · 112% · 霞鹜文楷 轻便版（会重新下载）"),
                    ImportRow("消息通知", "已开启 · 免打扰 23:00–07:00"),
                    ImportRow("小尾巴", "未开启"),
                    ImportRow("关键词屏蔽", "4 个关键词"),
                ),
                loggedIn = false,
            ),
            model.state.value.preview,
        )
    }

    @Test
    fun importingAppliesTheFileAndDownloadsItsFont() = runTest {
        transfer.file = ImportedFile("设置", file)
        val model = SettingsTransferViewModel(transfer, account)
        val events = mutableListOf<TransferEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.events.toList(events) }

        model.read(uri)
        model.confirm()
        advanceUntilIdle()

        assertEquals(listOf(file), transfer.applied)
        assertEquals(listOf(FontCatalogue.fonts.first()), transfer.downloaded)
        assertEquals(listOf(TransferEvent.Imported, TransferEvent.Message("设置已导入"), TransferEvent.FontDownloaded), events)
        assertNull(model.state.value.preview)
        model.confirm()
        assertEquals("once", 1, transfer.applied.size)
    }

    @Test
    fun aFailedFontDownloadIsTold() = runTest {
        transfer.file = ImportedFile("设置", file)
        transfer.downloadError = FontDownloadException(FontDownloadException.Reason.NETWORK, "offline")
        val model = SettingsTransferViewModel(transfer, account)
        val events = mutableListOf<TransferEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.events.toList(events) }

        model.read(uri)
        model.confirm()
        advanceUntilIdle()

        assertEquals(TransferEvent.Message("霞鹜文楷 轻便版没有下载成功，可以在字体库里再下载"), events.last())
    }

    @Test
    fun cancellingImportsNothing() {
        transfer.file = ImportedFile("设置", file)
        account.loggedIn = true
        val model = SettingsTransferViewModel(transfer, account)

        model.read(uri)
        assertEquals(true, model.state.value.preview?.loggedIn)
        model.cancel()
        model.confirm()

        assertNull(model.state.value.preview)
        assertEquals(emptyList<SettingsFile>(), transfer.applied)
    }

    @Test
    fun aFileThatIsNoSettingsFileSaysSoInPlace() {
        val model = SettingsTransferViewModel(transfer, account)

        model.read(uri)
        assertEquals(TransferState(error = "这不是 HiPDA Next 的设置文件"), model.state.value)
        model.clearError()
        assertEquals(TransferState(), model.state.value)
        model.read(null)
        assertEquals("the picker closed", TransferState(), model.state.value)
    }

    @Test
    fun exportingSharesTheFile() = runTest {
        val model = SettingsTransferViewModel(transfer, account)
        val events = mutableListOf<TransferEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { model.events.toList(events) }

        model.export()
        advanceUntilIdle()

        assertEquals(listOf(TransferEvent.Share(File("exported.json"))), events)
    }

    private class FakeTransfer : SettingsTransfer {
        var file: ImportedFile? = null
        var downloadError: Exception? = null
        val applied = mutableListOf<SettingsFile>()
        val downloaded = mutableListOf<LibraryFont>()

        override fun current() = SettingsFile()
        override suspend fun export() = File("exported.json")
        override suspend fun read(uri: Uri) = file ?: throw InvalidSettingsFileException("not one")

        override fun apply(file: SettingsFile): LibraryFont? {
            applied += file
            return FontCatalogue.fonts.firstOrNull { it.file == file.appearance?.font }
        }

        override suspend fun downloadFont(font: LibraryFont) {
            downloadError?.let { throw it }
            downloaded += font
        }

        override fun hasFont(file: String) = false
    }

    private class FakeAccount : AccountRepository {
        var loggedIn = false
        override val generation: StateFlow<Int> = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = loggedIn
        override fun hasAccount() = loggedIn
        override fun hasStoredCredentials() = false
        override suspend fun login(manual: Boolean): LoginOutcome = LoginOutcome.NoCredentials
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome = error("unused")
        override fun logout() = Unit
        override fun leave() = Unit
        override fun switchTo(username: String) = false
        override fun forget(username: String) = Unit
    }
}
