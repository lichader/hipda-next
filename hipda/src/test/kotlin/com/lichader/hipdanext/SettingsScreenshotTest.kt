package com.lichader.hipdanext

import android.app.Activity
import android.content.Intent
import androidx.fragment.app.FragmentActivity
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.setting.SettingNestedFragment
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** A typical phone: 411 x 915 dp at xhdpi. */
private const val PHONE = "w411dp-h915dp-xhdpi"

/** Approved images, relative to the module directory. */
private const val SCREENSHOT_DIR = "src/test/screenshots"

/** Shown in place of the build's version, which changes with every commit. */
private const val FIXED_VERSION = "1+0000000"

/** The 用户界面 (UI) settings: `nested_2` in pref_main.xml. */
private const val UI_SCREEN = 2

/**
 * Screenshot tests of the settings screens, which show only local content and so draw the
 * same on every run. Each screen is drawn in light and dark mode on a 411dp phone and
 * compared with the approved image in `src/test/screenshots/`.
 *
 * Record new images with `./gradlew :hipda:recordRoborazziDebug`, check them with
 * `./gradlew :hipda:verifyRoborazziDebug` (docs/screenshot-tests.md).
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
class SettingsScreenshotTest {

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
    }

    @Test
    fun settingsMain_light() = capture(settings(), "settings_main_light")

    @Test
    @Config(qualifiers = "+night")
    fun settingsMain_dark() = capture(settings(), "settings_main_dark")

    @Test
    fun settingsUi_light() = capture(settings(UI_SCREEN), "settings_ui_light")

    @Test
    @Config(qualifiers = "+night")
    fun settingsUi_dark() = capture(settings(UI_SCREEN), "settings_ui_dark")

    private fun settings(nestedScreen: Int? = null): Intent {
        val intent = Intent(ApplicationProvider.getApplicationContext(), SettingActivity::class.java)
        nestedScreen?.let { intent.putExtra(SettingNestedFragment.TAG_KEY, it) }
        return intent
    }

    private fun capture(intent: Intent, name: String) {
        ActivityScenario.launch<Activity>(intent).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity -> pinVersion(activity) }
            ShadowLooper.idleMainLooper()
            scenario.onActivity { activity ->
                activity.window.decorView.captureRoboImage("$SCREENSHOT_DIR/$name.png")
            }
        }
    }

    /**
     * The main screen shows the build's version, which changes with every commit. Show a
     * fixed one, or the image would differ on every build.
     */
    private fun pinVersion(activity: Activity) {
        (activity as FragmentActivity).supportFragmentManager.fragments
            .filterIsInstance<PreferenceFragmentCompat>()
            .forEach { it.findPreference<Preference>(HiSettingsHelper.PERF_ABOUT)?.summary = FIXED_VERSION }
    }
}
