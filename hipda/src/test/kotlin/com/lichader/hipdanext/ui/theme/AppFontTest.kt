package com.lichader.hipdanext.ui.theme

import android.app.Application
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.post.PostTextBox
import com.lichader.hipdanext.utils.Utils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 自定义字体 in the theme and the post text box. Native graphics read the font file as a phone does. The test font,
 * `wide-x.ttf`, was made for these tests with fontTools: it has only a space and an "x", a box two em wide where a
 * usual font draws "x" about half an em wide, so text that measures so is in it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppFontTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    /** The theme's typography, "x" in body text in ems, and the face Compose draws authors' names in. */
    private class Themed(val typography: Typography, val bodyX: Float, val authors: Typeface)

    private fun themed(): Themed {
        lateinit var typography: Typography
        lateinit var resolver: FontFamily.Resolver
        compose.setContent {
            HiPdaTheme {
                typography = MaterialTheme.typography
                resolver = LocalFontFamilyResolver.current
                Text("x", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("body"))
            }
        }
        compose.waitForIdle()
        val authors = typography.titleSmallEmphasized
        return Themed(typography, xInEms("body"), resolver.resolve(authors.fontFamily, authors.fontWeight!!).value as Typeface)
    }

    private fun xInEms(tag: String): Float {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        val layout = layouts.single()
        return layout.size.width / with(layout.layoutInput.density) { layout.layoutInput.style.fontSize.toPx() }
    }

    /** Each of [typography]'s text styles, by name. */
    private fun styles(typography: Typography): Map<String, TextStyle> =
        Typography::class.java.methods
            .filter { it.parameterCount == 0 && it.returnType == TextStyle::class.java }
            .associate { it.name to it.invoke(typography) as TextStyle }

    @Test
    fun theFontFileIsReadAsAFont() {
        val typeface = AppFont.load(importFont())
        assertNotNull(typeface)
        assertEquals(2f, xInEms(typeface), 0.01f)
        assertTrue("a system font's x is narrow", xInEms(Typeface.DEFAULT) < 1f)
    }

    @Test
    fun withoutAFontTheTypeScaleStays() {
        importFont()
        choose("")
        val themed = themed()
        assertEquals(HiPdaTypography, themed.typography)
        assertTrue(themed.bodyX < 1f)
        assertNull(AppFont.typeface(context))
    }

    @Test
    fun aChosenFontIsEveryTextStylesFamily() {
        importFont()
        choose(FONT)
        val family = AppFont.family(context)
        assertNotNull(family)
        val themed = themed()
        val chosen = styles(themed.typography)
        val base = styles(HiPdaTypography)
        assertEquals("the type scale's styles", 30, chosen.size)
        for ((name, style) in chosen) {
            assertSame(name, family, style.fontFamily)
            // Only the family changes: sizes, weights, spacing and line heights stay.
            assertEquals(name, base.getValue(name), style.copy(fontFamily = base.getValue(name).fontFamily))
        }
        assertEquals("the text is drawn in it", 2f, themed.bodyX, 0.1f)
        // The font has no bold face: Compose makes one from it.
        assertEquals(2f, xInEms(themed.authors), 0.01f)
        assertEquals(650, themed.authors.weight)
    }

    @Test
    fun aMissingFontFileLeavesTheSystemFont() {
        choose("gone.ttf")
        assertEquals(HiPdaTypography, themed().typography)
        assertNull(AppFont.typeface(context))
    }

    @Test
    fun aFileThatIsNoFontLeavesTheSystemFont() {
        File(Utils.getFontsDir(), "broken.ttf").writeText("not a font")
        choose("broken.ttf")
        assertEquals(HiPdaTypography, themed().typography)
        assertNull(AppFont.typeface(context))
    }

    @Test
    fun aFontIsReadAgainOnlyOnceItsFileChanged() {
        val file = importFont()
        val first = AppFont.load(file)
        assertSame(first, AppFont.load(file))
        file.setLastModified(file.lastModified() + 60_000)
        val second = AppFont.load(file)
        assertNotNull(second)
        assertNotSame(first, second)
        file.delete()
        assertNull(AppFont.load(file))
    }

    @Test
    fun thePostTextBoxTakesTheFont() {
        importFont()
        assertTrue(xInEms(PostTextBox(context).typeface) < 1f)
        choose(FONT)
        val box = PostTextBox(context)
        assertSame(AppFont.typeface(context), box.typeface)
        assertEquals(2f, xInEms(box.typeface), 0.01f)
    }

    private fun choose(name: String) = choose(context, name)

    companion object {
        const val FONT = "wide-x.ttf"

        /** The test font, imported as [FONT]. */
        fun importFont(): File = File(Utils.getFontsDir(), FONT).also { file ->
            // Beside this class: a fonts folder at the top of the test classpath would hide the system fonts.
            AppFontTest::class.java.getResourceAsStream("wide-x.ttf")!!.use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
        }

        /** 自定义字体 set to [name], as the settings set it. */
        fun choose(context: Application, name: String) =
            PreferenceManager.getDefaultSharedPreferences(context).edit { putString(HiSettingsHelper.PERF_FONT, name) }

        /** How wide [typeface] draws "x", in ems. */
        fun xInEms(typeface: Typeface?) = Paint().apply {
            this.typeface = typeface
            textSize = 100f
        }.measureText("x") / 100f
    }
}
