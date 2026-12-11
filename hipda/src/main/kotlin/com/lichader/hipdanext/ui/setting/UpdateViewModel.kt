package com.lichader.hipdanext.ui.setting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateChecker
import com.lichader.hipdanext.data.update.UpdateDownloader
import com.lichader.hipdanext.data.update.UpdateInstallException
import com.lichader.hipdanext.data.update.UpdateInstaller
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.utils.Logger
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** An update being downloaded: how much of its APK has arrived. */
data class UpdateDownload(val version: String, val received: Long, val size: Long)

/**
 * The settings screen's 检查更新 (docs/update-channels.md): one check at a time, its result delivered once, and
 * installing the update it found.
 */
@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checker: UpdateChecker,
    private val settings: UpdateSettings,
    private val downloader: UpdateDownloader,
    private val installer: UpdateInstaller,
) : ViewModel() {

    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking.asStateFlow()

    private val _results = Channel<UpdateCheck>(Channel.BUFFERED)
    val results: Flow<UpdateCheck> = _results.receiveAsFlow()

    private val _offer = MutableStateFlow<UpdateCheck.Available?>(null)

    /** The update a check found, offered until the user answers. */
    val offer: StateFlow<UpdateCheck.Available?> = _offer.asStateFlow()

    private val _download = MutableStateFlow<UpdateDownload?>(null)

    /** The download under way, or null. */
    val download: StateFlow<UpdateDownload?> = _download.asStateFlow()

    private val _installFailures = Channel<UpdateInstallException.Reason>(Channel.BUFFERED)

    /** Why an install stopped before Android's installer took over. */
    val installFailures: Flow<UpdateInstallException.Reason> = _installFailures.receiveAsFlow()

    private var installJob: Job? = null
    private var awaitingPermission: UpdateCheck.Available? = null

    fun check() {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            try {
                val result = checker.check(settings.channel)
                if (result !is UpdateCheck.Unavailable) settings.lastCheckMillis = System.currentTimeMillis()
                if (result is UpdateCheck.Available) _offer.value = result
                _results.send(result)
            } finally {
                _checking.value = false
            }
        }
    }

    fun closeOffer() {
        _offer.value = null
    }

    /** Whether the user lets HiPDA Next install apps, which updating needs. */
    fun canInstall(): Boolean = installer.canInstall()

    /**
     * Downloads, checks and installs [update]. Returns false, and keeps [update] for [resumeInstall], if the user
     * must first let HiPDA Next install apps.
     */
    fun install(update: UpdateCheck.Available): Boolean {
        if (!installer.canInstall()) {
            awaitingPermission = update
            return false
        }
        if (installJob?.isActive == true) return true
        val manifest = update.manifest
        _download.value = UpdateDownload(manifest.version, 0, manifest.size)
        installJob = viewModelScope.launch {
            // What an unforeseen failure is put down to: the download, then Android's installer.
            var stage = UpdateInstallException.Reason.NETWORK
            try {
                val apk = downloader.download(update.channel, manifest) { received ->
                    _download.value = UpdateDownload(manifest.version, received, manifest.size)
                }
                stage = UpdateInstallException.Reason.INSTALLER
                installer.verify(apk, manifest)
                installer.install(apk)
            } catch (e: UpdateInstallException) {
                _installFailures.send(e.reason)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Such as a SecurityException from the installer: the screen says so instead of the app closing.
                Logger.e(e)
                _installFailures.send(stage)
            } finally {
                _download.value = null
            }
        }
        return true
    }

    /** Installs the update that waited for the user to let HiPDA Next install apps, if there is one. */
    fun resumeInstall() {
        val update = awaitingPermission ?: return
        awaitingPermission = null
        install(update)
    }

    fun cancelInstall() {
        installJob?.cancel()
    }
}
