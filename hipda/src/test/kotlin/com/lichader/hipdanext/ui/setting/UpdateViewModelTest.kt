package com.lichader.hipdanext.ui.setting

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.update.UpdateCheck
import com.lichader.hipdanext.data.update.UpdateChannel
import com.lichader.hipdanext.data.update.UpdateChecker
import com.lichader.hipdanext.data.update.UpdateDownloader
import com.lichader.hipdanext.data.update.UpdateInstallException
import com.lichader.hipdanext.data.update.UpdateInstaller
import com.lichader.hipdanext.data.update.UpdateManifest
import com.lichader.hipdanext.data.update.UpdateSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.security.MessageDigest

/** 下载并安装 on the settings screen, with a local server standing in for GitHub. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class UpdateViewModelTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val server = MockWebServer()
    private val bytes = ByteArray(5000) { it.toByte() }

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun viewModel(apkUrl: () -> String = { server.url("/${update.manifest.apk}").toString() }): UpdateViewModel {
        val client = OkHttpClient()
        val downloader = UpdateDownloader(client, File(context.cacheDir, "updates")) { _, _ -> apkUrl() }
        return UpdateViewModel(UpdateChecker(), UpdateSettings(context), downloader, UpdateInstaller(context))
    }

    private val update = UpdateCheck.Available(
        UpdateChannel.ALPHA,
        UpdateManifest(
            channel = "alpha", version = "2-alpha.1360", versionCode = 1360, commit = "abc1234", date = "2026-12-03",
            apk = "hipda-next-alpha.apk", size = bytes.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) },
            notes = emptyList(),
        ),
        emptyList(),
    )

    @Test
    fun theInstallWaitsForTheUserToAllowItThenDownloadsAndChecksTheApk() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        val viewModel = viewModel()

        assertFalse(viewModel.install(update))
        assertNull(viewModel.download.value)

        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
        viewModel.resumeInstall()

        // The downloaded file is the one update.json describes, but no APK, so the check stops the install.
        val failure = runBlocking { withTimeout(10_000) { viewModel.installFailures.first() } }
        assertEquals(UpdateInstallException.Reason.MISMATCH, failure)
        assertEquals("/hipda-next-alpha.apk", server.takeRequest().path)
        // The download finishes on another thread, which may clear the progress just after the failure arrives.
        assertNull(runBlocking { withTimeout(10_000) { viewModel.download.first { it == null } } })
    }

    @Test
    fun aMissingApkStopsTheInstall() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        server.enqueue(MockResponse().setResponseCode(404))

        val viewModel = viewModel()
        viewModel.install(update)

        val failure = runBlocking { withTimeout(10_000) { viewModel.installFailures.first() } }
        assertEquals(UpdateInstallException.Reason.NOT_FOUND, failure)
    }

    @Test
    fun anUnforeseenFailureIsShownNotThrown() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)

        // An address OkHttp refuses throws no IOException.
        val viewModel = viewModel { "not an address" }
        viewModel.install(update)

        val failure = runBlocking { withTimeout(10_000) { viewModel.installFailures.first() } }
        assertEquals(UpdateInstallException.Reason.NETWORK, failure)
        assertNull(runBlocking { withTimeout(10_000) { viewModel.download.first { it == null } } })
    }
}
