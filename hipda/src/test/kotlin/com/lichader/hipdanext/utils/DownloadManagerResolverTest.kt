package com.lichader.hipdanext.utils

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowDialog

/** A download first checks that the system's download manager is on, and offers its settings page when it is off. */
@RunWith(AndroidJUnit4::class)
class DownloadManagerResolverTest {

    private val provider = "com.android.providers.downloads"
    private lateinit var controller: ActivityController<AppCompatActivity>
    private val activity get() = controller.get()

    @Before
    fun setUp() {
        controller = Robolectric.buildActivity(AppCompatActivity::class.java).setup()
        shadowOf(activity.packageManager).installPackage(
            PackageInfo().apply { packageName = provider; applicationInfo = ApplicationInfo().apply { packageName = provider } })
    }

    @After
    fun tearDown() = controller.close()

    private fun downloadManager(state: Int) =
        activity.packageManager.setApplicationEnabledSetting(provider, state, 0)

    private fun shownDialog(): AlertDialog = (ShadowDialog.getLatestDialog() as AlertDialog).also { assertTrue(it.isShowing) }

    @Test
    fun anEnabledDownloadManagerAsksNothing() {
        for (state in listOf(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.COMPONENT_ENABLED_STATE_ENABLED)) {
            downloadManager(state)
            assertTrue(DownloadManagerResolver.resolve(activity))
        }
        assertNull(ShadowDialog.getLatestDialog())
    }

    @Test
    fun aDisabledDownloadManagerAsksToTurnItOn() {
        for (state in listOf(
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED,
        )) {
            downloadManager(state)

            assertFalse(DownloadManagerResolver.resolve(activity))

            val dialog = shownDialog()
            assertEquals("启用下载", dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
            assertEquals("\n下载管理器已停用，如需下载文件，请启用\n", dialog.findViewById<TextView>(android.R.id.message)!!.text.toString())
            assertEquals(activity.getString(android.R.string.ok), dialog.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
            assertFalse(shadowOf(dialog).isCancelable)
            dialog.dismiss()
        }
    }

    @Test
    fun withoutADownloadManagerNothingIsDownloadedAndNothingAsked() {
        shadowOf(activity.packageManager).deletePackage(provider)

        assertFalse(DownloadManagerResolver.resolve(activity))
        assertNull(ShadowDialog.getLatestDialog())
    }

    @Test
    fun okOpensTheDownloadManagersSettingsPage() {
        downloadManager(PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER)
        DownloadManagerResolver.resolve(activity)

        shownDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, started.action)
        assertEquals(Uri.parse("package:com.android.providers.downloads"), started.data)
    }

    @Test
    fun withoutThatPageTheListOfAppsOpens() {
        shadowOf(activity.application).checkActivities(true)
        shadowOf(activity.packageManager).addResolveInfoForIntent(
            Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
            ResolveInfo().apply { activityInfo = ActivityInfo().apply { packageName = "com.android.settings"; name = "Apps" } },
        )
        downloadManager(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)
        DownloadManagerResolver.resolve(activity)

        shownDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS, started.action)
        assertNull(started.data)
    }
}
