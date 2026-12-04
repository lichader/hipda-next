package com.lichader.hipdanext.ui.theme

import android.content.Context
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The redesign's theme carries the values the design specifies. */
@RunWith(AndroidJUnit4::class)
class HiPdaThemeTest {

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun themed(darkTheme: Boolean = false, black: Boolean = false, wallpaperColors: Boolean = false): Theme {
        lateinit var theme: Theme
        compose.setContent {
            HiPdaTheme(darkTheme = darkTheme, black = black, wallpaperColors = wallpaperColors) {
                theme = Theme(MaterialTheme.colorScheme, MaterialTheme.typography, MaterialTheme.shapes, MaterialTheme.motionScheme)
            }
        }
        compose.waitForIdle()
        return theme
    }

    private class Theme(val colors: ColorScheme, val type: Typography, val shapes: Shapes, val motion: MotionScheme)

    @Test
    fun lightIsHiPdaBlue() {
        val colors = themed().colors
        assertEquals(Color(0xFF186584), colors.primary)
        assertEquals(Color(0xFFC1E8FF), colors.primaryContainer)
        assertEquals(Color(0xFF004D67), colors.onPrimaryContainer)
        assertEquals(Color(0xFFD1E6F3), colors.secondaryContainer)
        assertEquals(Color(0xFFE5DEFF), colors.tertiaryContainer)
        assertEquals(Color(0xFFF6FAFE), colors.surface)
        assertEquals(Color(0xFFF0F4F8), colors.surfaceContainerLow)
        assertEquals(Color(0xFFEAEEF2), colors.surfaceContainer)
        assertEquals(Color(0xFFE5E9ED), colors.surfaceContainerHigh)
        assertEquals(Color(0xFF40484C), colors.onSurfaceVariant)
        assertEquals(Color(0xFFC0C7CD), colors.outlineVariant)
    }

    @Test
    fun darkIsHiPdaBlue() {
        val colors = themed(darkTheme = true).colors
        assertEquals(Color(0xFF8DCFF2), colors.primary)
        assertEquals(Color(0xFF003548), colors.onPrimary)
        assertEquals(Color(0xFF004D67), colors.primaryContainer)
        assertEquals(Color(0xFF0F1417), colors.surface)
        assertEquals(Color(0xFF0A0F12), colors.surfaceContainerLowest)
        assertEquals(Color(0xFF1B2023), colors.surfaceContainer)
        assertEquals(Color(0xFF313539), colors.surfaceContainerHighest)
    }

    @Test
    fun blackHasTrueBlackSurfaces() {
        val colors = themed(darkTheme = true, black = true).colors
        assertEquals(Color.Black, colors.background)
        assertEquals(Color.Black, colors.surface)
        assertEquals(Color.Black, colors.surfaceContainerLowest)
        assertEquals(Color(0xFF0A0F12), colors.surfaceContainerLow)
        assertEquals(Color(0xFF121719), colors.surfaceContainer)
        assertEquals(Color(0xFF1B2023), colors.surfaceContainerHigh)
        assertEquals(Color(0xFF262B2E), colors.surfaceContainerHighest)
        assertEquals("the rest is the dark scheme", Color(0xFF8DCFF2), colors.primary)
    }

    @Test
    fun blackIsOnlyForTheDarkTheme() {
        assertEquals(LightColors, themed(black = true).colors)
    }

    @Test
    fun wallpaperColoursOnAndroid12AndLater() {
        // ColorScheme has no equals of its own; its text lists every role.
        assertEquals(dynamicLightColorScheme(context).toString(), colorScheme(context, false, false, true).toString())
        val wallpaperDark = dynamicDarkColorScheme(context)
        val black = colorScheme(context, dark = true, black = true, wallpaperColors = true)
        assertEquals(Color.Black, black.surface)
        assertEquals(wallpaperDark.surfaceContainerLowest, black.surfaceContainerLow)
        assertEquals(wallpaperDark.primary, black.primary)
        assertNotEquals(BlackColors.primary, black.primary)
    }

    @Test
    @Config(sdk = [30])
    fun hiPdaBlueBeforeAndroid12() {
        assertEquals(LightColors, colorScheme(context, false, false, true))
        assertEquals(BlackColors, colorScheme(context, true, true, true))
    }

    @Test
    fun type() {
        val type = themed().type
        assertEquals("quotes", 15.sp, type.bodyMedium.fontSize)
        assertEquals(22.sp, type.bodyMedium.lineHeight)
        assertEquals("no spacing between Han characters", 0.sp, type.bodyLarge.letterSpacing)
        assertEquals("authors", 650, type.titleSmallEmphasized.fontWeight?.weight)
        assertEquals("the forum's name", 620, type.displaySmallEmphasized.fontWeight?.weight)
        assertEquals(17.sp, PostBody.fontSize)
        assertEquals(26.sp, PostBody.lineHeight)
    }

    @Test
    fun cornerScale() {
        val shapes = themed().shapes
        assertEquals(RoundedCornerShape(4.dp), shapes.extraSmall)
        assertEquals("chips, tags", RoundedCornerShape(8.dp), shapes.small)
        assertEquals("cards, quotes, polls", RoundedCornerShape(12.dp), shapes.medium)
        assertEquals("FAB, selected list item", RoundedCornerShape(16.dp), shapes.large)
        assertEquals(RoundedCornerShape(20.dp), shapes.largeIncreased)
        assertEquals("drawer", RoundedCornerShape(28.dp), shapes.extraLarge)
        assertEquals(RoundedCornerShape(32.dp), shapes.extraLargeIncreased)
        assertEquals(RoundedCornerShape(48.dp), shapes.extraExtraLarge)
    }

    @Test
    fun expressiveSprings() {
        val motion = themed().motion
        assertSpring(0.6f, 800f, motion.fastSpatialSpec())
        assertSpring(0.8f, 380f, motion.defaultSpatialSpec())
        assertSpring(0.8f, 200f, motion.slowSpatialSpec())
        assertSpring(1f, 3800f, motion.fastEffectsSpec())
        assertSpring(1f, 1600f, motion.defaultEffectsSpec())
        assertSpring(1f, 800f, motion.slowEffectsSpec())
    }

    private fun assertSpring(damping: Float, stiffness: Float, spec: FiniteAnimationSpec<Float>) {
        val spring = spec as SpringSpec<Float>
        assertEquals(damping, spring.dampingRatio)
        assertEquals(stiffness, spring.stiffness)
    }

    @Test
    fun aUserKeepsTheirAvatarColours() {
        lateinit var colors: List<AvatarColors>
        compose.setContent {
            HiPdaTheme {
                avatarShape("100001")
                colors = listOf("100001", "100001", "1", "2", "3").map { avatarColors(it) }
            }
        }
        compose.waitForIdle()
        assertEquals(colors[0], colors[1])
        assertEquals("three users, three colours", 3, colors.drop(2).toSet().size)
        // "3".hashCode() is 51, which picks the first of the three on every device.
        assertEquals(AvatarColors(LightColors.primaryContainer, LightColors.onPrimaryContainer), colors[4])
    }
}
