package com.lichader.hipdanext.data.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.service.UpdateInstallReceiver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast
import java.io.File

/**
 * Handing an update to Android's installer, and what the app does with the installer's answers. The checks of a real
 * APK's package and signer are tried on a device (docs/update-channels.md).
 */
@RunWith(AndroidJUnit4::class)
class UpdateInstallerTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val installer = UpdateInstaller(context)
    private val packageInstaller = context.packageManager.packageInstaller

    private fun apk() = File(context.cacheDir, "hipda-next-alpha.apk").apply { writeBytes(ByteArray(1000) { it.toByte() }) }

    private val manifest = UpdateManifest(
        channel = "alpha", version = "2-alpha.1360", versionCode = 1360, commit = "abc1234", date = "2026-12-03",
        apk = "hipda-next-alpha.apk", size = 1000, sha256 = "0".repeat(64), notes = emptyList(),
    )

    @Test
    fun installingWaitsForTheUserToAllowIt() {
        shadowOf(context.packageManager).setCanRequestPackageInstalls(false)
        assertFalse(installer.canInstall())

        shadowOf(context.packageManager).setCanRequestPackageInstalls(true)
        assertTrue(installer.canInstall())
    }

    @Test
    fun aFileThatIsNoApkDoesNotMatch() {
        try {
            runBlocking { installer.verify(apk(), manifest) }
            fail("expected a mismatch")
        } catch (e: UpdateInstallException) {
            assertEquals(UpdateInstallException.Reason.MISMATCH, e.reason)
        }
    }

    @Test
    fun theApkGoesToOneInstallerSessionAndIsDeleted() {
        val apk = apk()
        runBlocking { installer.install(apk) }
        runBlocking { installer.install(apk().also { it.writeText("a second try") }) }

        val session = packageInstaller.mySessions.single()
        assertEquals(context.packageName, session.appPackageName)
        assertFalse(apk.exists())
    }

    @Test
    fun theInstallersQuestionIsShown() {
        val confirm = Intent("android.content.pm.action.CONFIRM_INSTALL")
        UpdateInstallReceiver().onReceive(
            context,
            Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(Intent.EXTRA_INTENT, confirm),
        )

        val started = shadowOf(context).nextStartedActivity
        assertEquals(confirm.action, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }

    @Test
    fun aFailedInstallSaysWhy() {
        runBlocking { installer.install(apk()) }
        shadowOf(packageInstaller).setSessionFails(packageInstaller.mySessions.single().sessionId)
        ShadowLooper.idleMainLooper()

        assertEquals("更新没有安装成功，请稍后再试", ShadowToast.getTextOfLatestToast().toString())
        assertEquals("已取消更新", UpdateInstallReceiver.failureMessage(PackageInstaller.STATUS_FAILURE_ABORTED))
    }

    @Test
    fun aSuccessfulInstallNeedsNothingMore() {
        UpdateInstallReceiver().onReceive(context, Intent().putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_SUCCESS))

        assertSame(null, shadowOf(context).nextStartedActivity)
        assertSame(null, ShadowToast.getLatestToast())
    }
}
