package com.lichader.hipdanext.ui.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.fonts.FontDownloadException
import com.lichader.hipdanext.data.fonts.FontLibrary
import com.lichader.hipdanext.data.fonts.LibraryFont
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.utils.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * A font file on the phone, as it was when last [modified]: a library font goes by its name, an imported one by its
 * file's.
 */
data class InstalledFont(val file: File, val name: String, val libraryFont: LibraryFont?, val modified: Long)

/** A library font being downloaded: how much of it has arrived. */
data class FontDownload(val font: LibraryFont, val received: Long)

/** A library font whose download failed, and why. */
data class FontFailure(val font: LibraryFont, val reason: FontDownloadException.Reason)

/** 自定义字体: the font chosen, the fonts on the phone, and the 字体库's others. */
data class FontsState(
    /** The chosen font's file name, or empty for the system's font. */
    val chosen: String = "",
    val installed: List<InstalledFont> = emptyList(),
    /** The fonts chosen before [chosen], most recent first: file names. */
    val recent: List<String> = emptyList(),
    /** The library's fonts that are not on the phone. */
    val library: List<LibraryFont> = emptyList(),
    val download: FontDownload? = null,
    val failure: FontFailure? = null,
) {
    /** The chosen font's name, or 无. */
    val chosenName: String
        get() = if (chosen.isEmpty()) "无" else installed.firstOrNull { it.file.name == chosen }?.name ?: chosen
}

/**
 * 自定义字体's page: choosing and deleting a font, and downloading one from the 字体库, one at a time. A downloaded
 * font is chosen at once. A failed download waits for the user to try again.
 */
@HiltViewModel
class FontsViewModel @Inject constructor(
    private val library: FontLibrary,
    private val settings: HiSettingsHelper,
) : ViewModel() {

    private val _state = MutableStateFlow(FontsState())
    val state: StateFlow<FontsState> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var reloadJob: Job? = null

    init {
        reload()
    }

    /**
     * Reads the fonts on the phone again, as after an import. The chosen font shows at once; the files are read off
     * the main thread, the latest reading winning.
     */
    fun reload() {
        _state.update { it.copy(chosen = AppFont.chosen(settings.sharedPref), recent = AppFont.recent(settings.sharedPref)) }
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) {
                library.installed().map { file ->
                    val libraryFont = library.catalogue.firstOrNull { it.file == file.name }
                    InstalledFont(file, libraryFont?.name ?: file.name, libraryFont, file.lastModified())
                }
            }
            val names = installed.map { it.file.name }.toSet()
            _state.update { it.copy(installed = installed, library = library.catalogue.filter { font -> font.file !in names }) }
        }
    }

    /** Chooses the font file named [name], or the system's font if empty. */
    fun choose(name: String) {
        settings.font = name
        reload()
    }

    /** Deletes the font file named [name]; the system's font takes the place of a chosen one. */
    fun delete(name: String): Boolean {
        val deleted = library.delete(name)
        if (deleted && name == AppFont.chosen(settings.sharedPref)) settings.font = ""
        reload()
        return deleted
    }

    fun download(font: LibraryFont) {
        if (downloadJob?.isActive == true) return
        _state.update { it.copy(download = FontDownload(font, 0), failure = null) }
        downloadJob = viewModelScope.launch {
            try {
                val file = library.download(font) { received ->
                    _state.update { state -> state.copy(download = state.download?.copy(received = received)) }
                }
                settings.font = file.name
            } catch (e: FontDownloadException) {
                _state.update { it.copy(failure = FontFailure(font, e.reason)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Nothing else should fail, but if it does, the page says so instead of the app closing.
                Logger.e(e)
                _state.update { it.copy(failure = FontFailure(font, FontDownloadException.Reason.STORAGE)) }
            } finally {
                _state.update { it.copy(download = null) }
                reload()
            }
        }
    }

    /** 重试: the failed download, once more. */
    fun retry() {
        _state.value.failure?.let { download(it.font) }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }
}
