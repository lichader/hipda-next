package com.lichader.hipdanext

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.MainFrameActivity
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.main.MainScreenActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

/** The setting that makes the redesigned main screen the app's main screen: on unless the user turns it off. */
@RunWith(AndroidJUnit4::class)
class NewMainScreenSwitchTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun choose(newMainScreen: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit()
            .putBoolean(HiSettingsHelper.PERF_NEW_MAIN_SCREEN, newMainScreen).commit()
    }

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    @After
    fun tearDown() {
        PreferenceManager.getDefaultSharedPreferences(context).edit().remove(HiSettingsHelper.PERF_NEW_MAIN_SCREEN).commit()
        HiApplication.setSettingStatus(HiApplication.IDLE)
    }

    @Test
    fun byDefaultTheCurrentMainScreenHandsItsLaunchToTheNewOne() {
        val link = Intent(context, MainFrameActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("https://www.4d4y.com/forum/forumdisplay.php?fid=6"))
            .putExtra("extra", "kept")
        // Destroyed at the end: the current main screen counts its instances in a static field, which outlives a test.
        Robolectric.buildActivity(MainFrameActivity::class.java, link).use { controller ->
            val activity = controller.create().get()

            val started = shadowOf(activity).nextStartedActivity
            assertEquals(MainScreenActivity::class.java.name, started.component?.className)
            assertEquals(link.action, started.action)
            assertEquals(link.data, started.data)
            assertEquals("kept", started.getStringExtra("extra"))
            assertTrue(activity.isFinishing)
        }
    }

    @Test
    fun turnedOffTheCurrentMainScreenStays() {
        choose(false)
        Robolectric.buildActivity(MainFrameActivity::class.java).use { controller ->
            val activity = controller.create().get()

            assertNull(shadowOf(activity).nextStartedActivity)
            assertFalse(activity.isFinishing)
        }
    }

    @Test
    fun aForumLinkOpensThatForum() {
        val link = Intent(context, MainScreenActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("https://www.4d4y.com/forum/forumdisplay.php?fid=6"))
        ActivityScenario.launch<MainScreenActivity>(link).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity {
                assertEquals("shown and remembered, as the current main screen does", 6, SingletonEntryPoint.get().settings().lastForumId)
            }
        }
    }

    @Test
    fun aForumTheAppNoLongerListsOpensTheFirstForum() {
        val settings = SingletonEntryPoint.get().settings()
        settings.setLastForumId(59) // E-INK, which the forum closed.
        ActivityScenario.launch<MainScreenActivity>(Intent(context, MainScreenActivity::class.java)).use { scenario ->
            ShadowLooper.idleMainLooper()
            scenario.onActivity {
                assertEquals(settings.forums.first(), settings.lastForumId)
            }
        }
    }

    @Test
    fun flippingTheSwitchRestartsTheMainScreen() {
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use {
            compose.onNodeWithText("用户界面").performScrollTo().performClick()
            val switch = compose.onNode(hasText("使用新界面") and isToggleable())
            switch.performScrollTo().assertIsOn()
            switch.performClick()
            assertFalse(PreferenceManager.getDefaultSharedPreferences(context).getBoolean(HiSettingsHelper.PERF_NEW_MAIN_SCREEN, true))
            assertEquals(HiApplication.RESTART, HiApplication.getSettingStatus())
        }
    }
}
