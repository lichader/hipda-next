package com.lichader.hipdanext.ui.setting

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.fonts.FontCatalogue
import com.lichader.hipdanext.data.transfer.InvalidSettingsFileException
import com.lichader.hipdanext.data.transfer.SettingsFile
import com.lichader.hipdanext.data.transfer.SettingsTransfer
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A group of settings a file would import, and what it sets it to. */
data class ImportRow(val title: String, val summary: String)

/** 导入这些设置？: the file's name, what it would import, and whether an account still has to log in. */
data class ImportPreview(val name: String, val rows: List<ImportRow>, val loggedIn: Boolean)

/** 导出与导入设置: the import waiting for the user's answer, and why the last file couldn't be read. */
data class TransferState(val preview: ImportPreview? = null, val error: String? = null)

/** What the screen does once a step is done. */
sealed interface TransferEvent {
    /** Offer [file] to other apps. */
    data class Share(val file: File) : TransferEvent

    /** The settings were imported; the screen shows them. */
    data object Imported : TransferEvent

    /** The 字体库 font the file chose was downloaded, and is chosen. */
    data object FontDownloaded : TransferEvent

    data class Message(val text: String) : TransferEvent
}

/**
 * 导出与导入设置, on its settings page and in the login sheet: exports the settings into a file to share, and reads one
 * the user picked, which is imported once the user confirms what it holds. A 字体库 font the file chose that isn't on
 * the phone is downloaded then, even if the screen goes. Nothing here asks the forum.
 */
@HiltViewModel
class SettingsTransferViewModel @Inject constructor(
    private val transfer: SettingsTransfer,
    private val account: AccountRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(TransferState())
    val state: StateFlow<TransferState> = _state.asStateFlow()

    private val _events = Channel<TransferEvent>(Channel.BUFFERED)
    val events: Flow<TransferEvent> = _events.receiveAsFlow()

    /** The file read, until the user imports it or not. */
    private var picked: SettingsFile? = null

    fun export() {
        _state.update { it.copy(error = null) }
        viewModelScope.launch {
            val event = try {
                TransferEvent.Share(transfer.export())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(e)
                TransferEvent.Message("设置文件没有做成：${e.message}")
            }
            _events.send(event)
        }
    }

    /** Reads the file the user picked at [uri]; null if the picker was closed. */
    fun read(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            try {
                val file = transfer.read(uri)
                picked = file.settings
                _state.value = TransferState(preview = ImportPreview(file.name, rows(file.settings), account.isLoggedIn()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: InvalidSettingsFileException) {
                picked = null
                _state.value = TransferState(error = NOT_A_SETTINGS_FILE)
            }
        }
    }

    /** 导入: saves the file's settings; a font to download comes after. */
    fun confirm() {
        val file = picked ?: return
        picked = null
        _state.value = TransferState()
        val font = transfer.apply(file)
        _events.trySend(TransferEvent.Imported)
        _events.trySend(TransferEvent.Message("设置已导入"))
        if (font != null) {
            viewModelScope.launch {
                withContext(NonCancellable) {
                    try {
                        transfer.downloadFont(font)
                        _events.send(TransferEvent.FontDownloaded)
                    } catch (e: Exception) {
                        // The download failed, or something unforeseen did: the import itself is done either way.
                        Logger.e(e)
                        _events.send(TransferEvent.Message("${font.name}没有下载成功，可以在字体库里再下载"))
                    }
                }
            }
        }
    }

    /** 取消, or the sheet closed. */
    fun cancel() {
        picked = null
        _state.update { it.copy(preview = null) }
    }

    /** The error goes once the user does something else. */
    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    /** A row for each group [file] holds, as 导入这些设置？ lists them. */
    private fun rows(file: SettingsFile): List<ImportRow> = buildList {
        file.forums?.let { forums ->
            add(ImportRow("版面", forums.mapNotNull { HiUtils.getForumByFid(it)?.name }.joinToString("、")))
        }
        file.appearance?.let {
            val parts = mutableListOf(ThemeModes.firstOrNull { mode -> mode.first == it.themeMode }?.second.orEmpty())
            if (it.black) parts += "黑色"
            parts += if (it.textSize == TextScale.FOLLOW_SYSTEM) "字体大小跟随系统" else "${it.textSize}%"
            when {
                it.font == null -> Unit
                it.font.isEmpty() -> parts += "系统字体"
                else -> {
                    val name = FontCatalogue.fonts.firstOrNull { font -> font.file == it.font }?.name ?: it.font
                    parts += if (transfer.hasFont(it.font)) name else "$name（会重新下载）"
                }
            }
            add(ImportRow("外观与字号", parts.joinToString(" · ")))
        }
        file.notifications?.let {
            val summary = when {
                !it.on -> "已关闭"
                it.silent -> "已开启 · 免打扰 ${it.silentBegin}–${it.silentEnd}"
                else -> "已开启"
            }
            add(ImportRow("消息通知", summary))
        }
        file.tail?.let { add(ImportRow("小尾巴", if (it.on) "已开启 · ${it.text}" else "未开启")) }
        file.keywords?.takeIf { it.isNotEmpty() }?.let { add(ImportRow("关键词屏蔽", "${it.size} 个关键词")) }
    }

    companion object {
        const val NOT_A_SETTINGS_FILE = "这不是 HiPDA Next 的设置文件"
    }
}
