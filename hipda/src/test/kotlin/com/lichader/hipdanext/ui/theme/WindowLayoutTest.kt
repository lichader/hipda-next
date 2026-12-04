package com.lichader.hipdanext.ui.theme

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The design's layouts by window size: compact under 840 dp, expanded from 840, large from 1200, and tabletop. */
@RunWith(AndroidJUnit4::class)
class WindowLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun byWidth() {
        assertEquals(WindowLayout.Compact, windowLayout(411f, tabletop = false))
        assertEquals("no two panes below 840 dp", WindowLayout.Compact, windowLayout(839f, tabletop = false))
        assertEquals(WindowLayout.Expanded, windowLayout(840f, tabletop = false))
        assertEquals(WindowLayout.Expanded, windowLayout(1199f, tabletop = false))
        assertEquals(WindowLayout.Large, windowLayout(1200f, tabletop = false))
    }

    @Test
    fun halfFoldedIsTabletopAtAnyWidth() {
        assertEquals(WindowLayout.Tabletop, windowLayout(411f, tabletop = true))
        assertEquals(WindowLayout.Tabletop, windowLayout(880f, tabletop = true))
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp")
    fun aPhone() = assertEquals(WindowLayout.Compact, layoutOfThisWindow())

    @Test
    @Config(qualifiers = "w880dp-h840dp")
    fun anUnfoldedPhone() = assertEquals(WindowLayout.Expanded, layoutOfThisWindow())

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun aTablet() = assertEquals(WindowLayout.Large, layoutOfThisWindow())

    private fun layoutOfThisWindow(): WindowLayout {
        lateinit var layout: WindowLayout
        compose.setContent { layout = currentWindowLayout() }
        compose.waitForIdle()
        return layout
    }
}
