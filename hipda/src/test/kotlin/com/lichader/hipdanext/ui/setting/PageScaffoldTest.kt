package com.lichader.hipdanext.ui.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** A settings page's title, which sits on the window's background rather than in a card. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageScaffoldTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theTitleIsLightInTheDarkTheme() {
        compose.setContent {
            HiPdaTheme(darkTheme = true) {
                Box(Modifier.background(Color.Black)) {
                    PageScaffold("设置", onBack = null) {}
                }
            }
        }
        val pixels = compose.onNodeWithText("设置").captureToImage().toPixelMap()
        val brightest = (0 until pixels.width).maxOf { x -> (0 until pixels.height).maxOf { y -> pixels[x, y].luminance() } }
        assertTrue("the title's brightest pixel, $brightest, is too dark to read on black", brightest > 0.5f)
    }
}
