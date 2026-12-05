package com.lichader.hipdanext.ui.setting

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.ui.SettingActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

/** The settings screen's 更新 group. Unit tests run a debug build, which never checks. */
@RunWith(AndroidJUnit4::class)
class UpdatePreferencesTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private fun settingsIntent() = Intent(ApplicationProvider.getApplicationContext(), SettingActivity::class.java)

    @Test
    fun theGroupShowsTheVersionAndTheBuildsChannel() {
        ActivityScenario.launch<SettingActivity>(settingsIntent()).use {
            val version = "当前版本 ${BuildConfig.VERSION_NAME.substringBefore('+')} (${BuildConfig.VERSION_CODE}) · 调试版不检查更新"
            compose.onNodeWithText(version).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("正式版").performScrollTo().assertIsDisplayed()
            // As the preference did, the screen saves the build's channel as the one chosen.
            val prefs = PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
            assertEquals("release", prefs.getString(UpdateSettings.KEY_CHANNEL, null))
        }
    }

    @Test
    fun theNotificationOpensTheScreenAndChecksAtOnce() {
        ActivityScenario.launch<SettingActivity>(settingsIntent().putExtra(SettingActivity.EXTRA_CHECK_UPDATE, true)).use {
            ShadowLooper.idleMainLooper()
            assertEquals("调试版不检查更新", ShadowToast.getTextOfLatestToast().toString())
        }
    }

    @Test
    fun tappingCheckChecks() {
        ActivityScenario.launch<SettingActivity>(settingsIntent()).use {
            compose.onNodeWithText("检查更新").performScrollTo().performClick()
            ShadowLooper.idleMainLooper()
            assertEquals("调试版不检查更新", ShadowToast.getTextOfLatestToast().toString())
        }
    }
}
