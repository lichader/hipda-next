package com.lichader.hipdanext.ui.theme

import android.app.Application
import android.content.Intent
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.theme.AppFontTest.Companion.FONT
import com.lichader.hipdanext.ui.theme.AppFontTest.Companion.importFont
import com.lichader.hipdanext.utils.UIUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** 自定义字体 on the screens: the dialogs still drawn with Views take it, and a screen is made again in a new one. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFontScreensTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        TestSetup.offline()
    }

    @After
    fun tearDown() = HiApplication.setSettingStatus(HiApplication.IDLE)

    private fun launch(): ActivityScenario<SettingActivity> = ActivityScenario.launch(Intent(context, SettingActivity::class.java))

    /** The test font, imported: what its text is drawn in. */
    private fun importedFont(): Typeface = AppFont.load(importFont())!!

    /** Every text View under [view]. */
    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun shownDialog(): AlertDialog = ShadowDialog.getShownDialogs().filterIsInstance<AlertDialog>().last { it.isShowing }

    /** The texts [dialog] shows, each with whether it is in [font], in its own weight. */
    private fun inFont(dialog: AlertDialog, font: Typeface): Map<String, Boolean> =
        texts(dialog.window!!.decorView).filter { it.isShown && it.text.isNotEmpty() }
            .associate { it.text.toString() to (it.typeface == Typeface.create(font, it.typeface.style)) }

    @Test
    fun theDialogsStillDrawnWithViewsTakeTheFont() {
        val font = importedFont()
        AppFontTest.choose(context, FONT)
        launch().use { scenario ->
            // A plain alert, as the feedback dialogs are, and the app's message dialog with its own layout.
            scenario.onActivity { AlertDialog.Builder(it).setTitle("提示").setMessage("说明").setPositiveButton("好", null).show() }
            ShadowLooper.idleMainLooper()
            val alert = inFont(shownDialog(), font)
            assertEquals(mapOf("提示" to true, "说明" to true, "好" to true), alert)

            scenario.onActivity { UIUtils.showMessageDialog(it, "标题", "内容", false) }
            ShadowLooper.idleMainLooper()
            val message = inFont(shownDialog(), font)
            assertEquals(message.toString(), true, message["标题"])
            assertEquals(message.toString(), true, message["内容"])
            assertEquals(message.toString(), emptyMap<String, Boolean>(), message.filterValues { !it })
        }
    }

    /** 自定义字体's dialog, from the 用户界面 page. */
    private fun openFontDialog() {
        compose.onNode(hasText("自定义字体") and hasClickAction()).performScrollTo().performClick()
        ShadowLooper.idleMainLooper()
    }

    @Test
    fun choosingAFontMakesTheSettingsScreenAgainInIt() {
        val font = importedFont()
        launch().use { scenario ->
            lateinit var before: SettingActivity
            scenario.onActivity { before = it }
            compose.onNode(hasText("用户界面") and hasClickAction()).performScrollTo().performClick()
            openFontDialog()
            val dialog = shownDialog()
            val shown = inFont(dialog, font)
            assertEquals(shown.toString(), true, shown[FONT])
            // Before the font is chosen, the rest is in the system's font.
            assertEquals(shown.toString(), false, shown["自定义字体"])
            assertEquals(shown.toString(), false, shown[NO_FONT])

            texts(dialog.window!!.decorView).single { it.text.toString() == FONT }.performClick()
            ShadowLooper.idleMainLooper()
            compose.waitForIdle()
            assertEquals(FONT, PreferenceManager.getDefaultSharedPreferences(context).getString(HiSettingsHelper.PERF_FONT, null))
            assertEquals("no restart: each screen takes the font itself", HiApplication.RELOAD, HiApplication.getSettingStatus())
            scenario.onActivity { assertNotSame("made again", before, it) }

            // Made again on the same page.
            openFontDialog()
            val again = inFont(shownDialog(), font)
            assertEquals(again.toString(), true, again["自定义字体"])
            assertEquals(again.toString(), true, again[NO_FONT])
            assertEquals(again.toString(), emptyMap<String, Boolean>(), again.filterValues { !it })
        }
    }

    @Test
    fun aScreenTakesANewFontWhenItShowsAgain() {
        importFont()
        launch().use { scenario ->
            lateinit var before: SettingActivity
            scenario.onActivity { before = it }
            scenario.moveToState(Lifecycle.State.STARTED)
            // Chosen on another screen meanwhile.
            AppFontTest.choose(context, FONT)
            scenario.moveToState(Lifecycle.State.RESUMED)
            compose.waitForIdle()
            scenario.onActivity { assertNotSame("made again", before, it) }
        }
    }

    private companion object {
        const val NO_FONT = "不使用自定义字体"
    }
}
