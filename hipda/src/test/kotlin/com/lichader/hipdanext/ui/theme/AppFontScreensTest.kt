package com.lichader.hipdanext.ui.theme

import android.app.Application
import android.content.Intent
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.lifecycle.Lifecycle
import androidx.preference.PreferenceManager
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.WorkManagerTestInitHelper
import com.lichader.hipdanext.TestSetup
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.fonts.FontCatalogue
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.SettingActivity
import com.lichader.hipdanext.ui.setting.NO_FONT
import com.lichader.hipdanext.ui.theme.AppFontTest.Companion.FONT
import com.lichader.hipdanext.ui.theme.AppFontTest.Companion.importFont
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/**
 * 自定义字体 on the screens: its page shows each font in itself, the dialogs still drawn with Views take the chosen
 * one, and a screen is made again in a new one.
 */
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

    /** 自定义字体's page, from the 外观与字号 page, once its fonts, read off the main thread, show in themselves. */
    private fun openFontsPage() {
        compose.onNode(hasText("外观与字号") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("字体库") and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasText(FONT) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() &&
                familyOf(FONT) != null
        }
    }

    /** The font family the text [text] is drawn in. */
    private fun familyOf(text: String): FontFamily? {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNode(hasText(text), useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        return layouts.single().layoutInput.style.fontFamily
    }

    @Test
    fun theFontsPageShowsEachFontInItselfTheLibraryAndImport() {
        val file = importFont()
        launch().use {
            openFontsPage()
            compose.onNode(hasText(NO_FONT) and hasClickAction()).assertIsSelected()
            assertEquals("the system's font", FontFamily.Default, familyOf(NO_FONT))
            compose.onNode(hasText(FONT) and hasClickAction()).assertIsNotSelected()
            assertSame("the font on the phone, in itself", AppFont.family(file), familyOf(FONT))
            compose.onNodeWithContentDescription("删除$FONT").assertExists()

            compose.onNodeWithText("字体库").performScrollTo()
            for (font in FontCatalogue.fonts) {
                compose.onNodeWithText(font.name).performScrollTo()
                compose.onNodeWithText("${font.style} · ${Utils.toSizeText(font.size)}").assertExists()
                compose.onNodeWithContentDescription("${font.name}预览").assertExists()
                compose.onNodeWithText("${font.author} · ${font.license} · ${font.version}").assertExists()
            }
            assertEquals(FontCatalogue.fonts.size, compose.onAllNodes(hasText("下载") and hasClickAction()).fetchSemanticsNodes().size)

            // 项目主页 opens the project's page in the browser; 导入字体 asks for a font file.
            compose.onAllNodes(hasText("项目主页") and hasClickAction())[0].performScrollTo().performClick()
            assertEquals(FontCatalogue.fonts[0].project, shadowOf(context).nextStartedActivity?.dataString)
            compose.onNode(hasText("导入字体") and hasClickAction()).performScrollTo().performClick()
            assertEquals(Intent.ACTION_GET_CONTENT, shadowOf(context).nextStartedActivity?.action)
        }
    }

    @Test
    fun choosingAFontMakesTheSettingsScreenAgainInIt() {
        val file = importFont()
        launch().use { scenario ->
            lateinit var before: SettingActivity
            scenario.onActivity { before = it }
            openFontsPage()
            // Before the font is chosen, the page's own text is in the system's font.
            assertNotSame(AppFont.family(file), familyOf("导入字体"))

            compose.onNode(hasText(FONT) and hasClickAction()).performScrollTo().performClick()
            compose.waitForIdle()
            assertEquals(FONT, PreferenceManager.getDefaultSharedPreferences(context).getString(HiSettingsHelper.PERF_FONT, null))
            assertEquals("no restart: each screen takes the font itself", HiApplication.IDLE, HiApplication.getSettingStatus())
            scenario.onActivity { assertNotSame("made again", before, it) }

            // Made again on the same page, in the font.
            compose.onNode(hasText(FONT) and hasClickAction()).assertIsSelected()
            assertSame(AppFont.family(file), familyOf("导入字体"))
            assertSame(AppFont.family(file), familyOf("自定义字体"))
            assertEquals("the system's font is still shown in itself", FontFamily.Default, familyOf(NO_FONT))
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
}
