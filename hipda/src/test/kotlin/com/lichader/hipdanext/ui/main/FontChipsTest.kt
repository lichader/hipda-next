package com.lichader.hipdanext.ui.main

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FontChipsTest {

    private fun fonts(vararg files: String) = files.map { FontOption(File(it), it) }

    private fun FontChips.files() = fonts.map { it.file.name }

    @Test
    fun aFewFontsAreAllShownThenMoreFonts() {
        val chips = fontChips(fonts("a.ttf", "b.ttf", "c.ttf"), chosen = "b.ttf", recent = listOf("c.ttf"))
        assertEquals(listOf("a.ttf", "b.ttf", "c.ttf"), chips.files())
        assertEquals(null, chips.all)
    }

    @Test
    fun manyFontsShowTheChosenAndTheMostRecentThenAll() {
        val chips = fontChips(fonts("a.ttf", "b.ttf", "c.ttf", "d.ttf", "e.ttf"), chosen = "d.ttf", recent = listOf("b.ttf", "e.ttf", "a.ttf"))
        assertEquals(listOf("d.ttf", "b.ttf", "e.ttf"), chips.files())
        assertEquals(5, chips.all)
    }

    @Test
    fun withTheSystemsFontTheRecentOnesFillTheRow() {
        val chips = fontChips(fonts("a.ttf", "b.ttf", "c.ttf", "d.ttf"), chosen = "", recent = listOf("c.ttf"))
        // After the recent ones, the others fill the row in order.
        assertEquals(listOf("c.ttf", "a.ttf", "b.ttf"), chips.files())
        assertEquals(4, chips.all)
    }

    @Test
    fun recentFontsNoLongerOnThePhoneAreSkipped() {
        val chips = fontChips(fonts("a.ttf", "b.ttf", "c.ttf", "d.ttf"), chosen = "b.ttf", recent = listOf("gone.ttf", "d.ttf"))
        assertEquals(listOf("b.ttf", "d.ttf", "a.ttf"), chips.files())
    }

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun installedFontsAreNamedByTheLibraryOrByTheirFiles() {
        val dir = folder.newFolder("fonts")
        File(dir, "mine.otf").writeText("")
        File(dir, "LXGWWenKaiLite-Regular.ttf").writeText("")
        File(dir, "part").mkdir()
        val installed = installedFonts(dir)
        assertEquals(listOf("LXGWWenKaiLite-Regular.ttf", "mine.otf"), installed.map { it.file.name })
        assertEquals(listOf("霞鹜文楷 轻便版", "mine.otf"), installed.map { it.name })
    }
}
