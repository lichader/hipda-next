package com.lichader.hipdanext.ui.setting

import android.content.Intent
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.ui.SettingActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** The settings screen's 更新 group. Unit tests run a debug build, which never checks. */
@RunWith(AndroidJUnit4::class)
class UpdatePreferencesTest {

    private fun launch(intent: Intent, check: (SettingMainFragment) -> Unit) {
        ActivityScenario.launch<SettingActivity>(intent).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                check(activity.supportFragmentManager.findFragmentById(R.id.main_frame_container) as SettingMainFragment)
            }
        }
    }

    private fun settingsIntent() = Intent(ApplicationProvider.getApplicationContext(), SettingActivity::class.java)

    @Test
    fun theGroupShowsTheVersionAndTheBuildsChannel() {
        launch(settingsIntent()) { fragment ->
            val check = fragment.findPreference<Preference>(UpdateSettings.KEY_CHECK)!!
            assertTrue(check.summary.toString(), check.summary!!.startsWith("当前版本 "))
            assertTrue(check.summary.toString(), check.summary!!.contains("(${BuildConfig.VERSION_CODE})"))
            assertTrue(check.summary.toString(), check.summary!!.endsWith("调试版不检查更新"))

            val channel = fragment.findPreference<ListPreference>(UpdateSettings.KEY_CHANNEL)!!
            assertEquals("release", channel.value)
            assertEquals("正式版", channel.summary)
        }
    }

    @Test
    fun theNotificationOpensTheScreenAndChecksAtOnce() {
        launch(settingsIntent().putExtra(SettingMainFragment.EXTRA_CHECK_UPDATE, true)) {
            ShadowLooper.idleMainLooper()
            assertEquals("调试版不检查更新", ShadowToast.getTextOfLatestToast().toString())
        }
    }

    @Test
    fun tappingCheckChecks() {
        launch(settingsIntent()) { fragment ->
            val check = fragment.findPreference<Preference>(UpdateSettings.KEY_CHECK)!!
            check.performClick()
            ShadowLooper.idleMainLooper()
            assertEquals("调试版不检查更新", ShadowToast.getTextOfLatestToast().toString())
        }
    }
}
