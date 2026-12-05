package com.lichader.hipdanext.ui.theme

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.R
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.setting.BlacklistActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

/** 字体大小: carrying over the old text sizes, and the size every screen takes, Compose and View alike. */
@RunWith(AndroidJUnit4::class)
class TextScaleTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        TestSetup.offline()
    }

    private fun migrated(post: String?, title: String?, spacing: String? = null, base: Int = 17): Int {
        prefs.edit {
            clear()
            post?.let { putString("PERF_TEXTSIZE_POST_ADJ", it) }
            title?.let { putString("PERF_TEXTSIZE_TITLE_ADJ", it) }
            spacing?.let { putString("PERF_POST_LINE_SPACING", it) }
        }
        return TextScale.percent(prefs, base)
    }

    @Test
    fun theOldSizesBecomeOne() {
        // Never changed, or only the line spacing, which is gone: the system's size.
        assertEquals(TextScale.FOLLOW_SYSTEM, migrated(null, null))
        assertEquals(TextScale.FOLLOW_SYSTEM, migrated("0", "0", spacing = "2"))
        // A changed post size becomes the same proportion, and wins over the title size.
        assertEquals(112, migrated("2", "0"))
        assertEquals(112, migrated("2", "5"))
        assertEquals(138, migrated("8", null, base = 21))
        // Else a changed title size.
        assertEquals(118, migrated(null, "3"))
        // Within the slider's range.
        assertEquals(TextScale.MIN_PERCENT, migrated("-3", null))
    }

    @Test
    fun theOldSizesAreCarriedOverOnce() {
        assertEquals(112, migrated("2", null, spacing = "1"))
        assertEquals(112, prefs.getInt(TextScale.KEY, -1))
        listOf("PERF_TEXTSIZE_POST_ADJ", "PERF_TEXTSIZE_TITLE_ADJ", "PERF_POST_LINE_SPACING").forEach { assertFalse(prefs.contains(it)) }
        // The user's choice from then on stands, following the system included.
        prefs.edit { putInt(TextScale.KEY, TextScale.FOLLOW_SYSTEM).putString("PERF_TEXTSIZE_POST_ADJ", "4") }
        assertEquals(TextScale.FOLLOW_SYSTEM, TextScale.percent(prefs, 17))
        assertEquals(TextScale.FOLLOW_SYSTEM, SingletonEntryPoint.get().settings().fontScale)
    }

    /** The font scale of a Compose screen's text, as its composition sees it. */
    private fun composeScale(): Float = ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use {
        compose.onNodeWithText("外观与字号").fetchSemanticsNode().layoutInfo.density.fontScale
    }

    @Test
    fun composeScreensTakeTheAppsSizeInPlaceOfTheSystems() {
        RuntimeEnvironment.setFontScale(1.3f)
        assertEquals(1.3f, composeScale())
        TextScale.set(context, 150)
        assertEquals(1.5f, composeScale())
        TextScale.set(context, 100)
        assertEquals(1f, composeScale())
    }

    /**
     * Text in a View screen, in pixels: a layout's 18sp text, as the screen's dialogs inflate it, and post text set to
     * 17sp in code, as the old thread screen set it.
     */
    private fun viewTextSizes(): List<Float> = ActivityScenario.launch<BlacklistActivity>(Intent(context, BlacklistActivity::class.java)).use { scenario ->
        var sizes = emptyList<Float>()
        scenario.onActivity { activity ->
            val dialog = LayoutInflater.from(activity).inflate(R.layout.item_simple_dialog, FrameLayout(activity), false)
            sizes = listOf(dialog.findViewById<TextView>(R.id.tv_dialog_title).textSize, TextView(activity).apply { textSize = 17f }.textSize)
        }
        sizes
    }

    @Test
    fun viewScreensTakeTheAppsSizeInPlaceOfTheSystems() {
        val system = viewTextSizes()
        assertEquals(listOf(18f, 17f), system)
        TextScale.set(context, 90)
        viewTextSizes().zip(system).forEach { (size, base) -> assertEquals(base * 0.9f, size, 1f) }
        TextScale.set(context, 150)
        // Android 14 makes large text grow less than small text, as it does at the system's own sizes.
        viewTextSizes().zip(system).forEach { (size, base) -> assertTrue(size > base * 1.2f) }
    }

    @Test
    fun everyScreenOfTheAppTakesItsSize() {
        // Each of the app's activities puts 字体大小 in place when it starts: it or a class it extends overrides
        // attachBaseContext. IntentActivity only passes links on. An alias is no class; its target is checked itself.
        val activities = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_ACTIVITIES).activities.orEmpty()
        val missing = activities.filter { it.targetActivity == null }.map { it.name }
            .filter { it.startsWith("com.lichader.hipdanext.") && !it.endsWith(".IntentActivity") }
            .filterNot { name ->
                generateSequence(Class.forName(name) as Class<*>?) { it.superclass }
                    .takeWhile { it != AppCompatActivity::class.java && it != Activity::class.java }
                    .any { type -> type.declaredMethods.any { it.name == "attachBaseContext" } }
            }
        assertEquals("screens that ignore 字体大小", emptyList<String>(), missing)
    }

    @Test
    fun aScreenTakesANewSizeWhenItShowsAgain() {
        ActivityScenario.launch<SettingActivity>(Intent(context, SettingActivity::class.java)).use { scenario ->
            scenario.moveToState(Lifecycle.State.STARTED)
            // Changed on another screen meanwhile.
            TextScale.set(context, 150)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            scenario.onActivity { assertEquals(1.5f, it.resources.configuration.fontScale) }
            assertEquals(1.5f, compose.onNodeWithText("外观与字号").fetchSemanticsNode().layoutInfo.density.fontScale)
        }
    }
}
