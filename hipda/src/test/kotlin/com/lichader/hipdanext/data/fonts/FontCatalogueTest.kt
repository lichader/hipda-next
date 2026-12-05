package com.lichader.hipdanext.data.fonts

import android.app.Application
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.ui.setting.fontDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The 字体库's catalogue: each font pinned to one download, with a preview that is there and small. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontCatalogueTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Test
    fun eachFontIsPinnedToOneDownload() {
        val fonts = FontCatalogue.fonts
        assertEquals(listOf("楷体", "宋体", "仿宋"), fonts.map { it.style })
        assertEquals("one file each", fonts.size, fonts.map { it.file }.toSet().size)
        val fontsDir = folder.newFolder("fonts")
        for (font in fonts) {
            val name = font.name
            assertTrue(name, font.url.startsWith("https://github.com/"))
            assertTrue("$name: a release, not a branch", font.version.isNotBlank() && font.version.substringBefore(' ') in font.url)
            assertTrue(name, font.size in 1_000_000..30_000_000)
            assertTrue(name, font.fileSize in 1_000_000..30_000_000)
            assertTrue(name, font.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue(name, font.project.startsWith("https://github.com/") && font.url.startsWith(font.project + "/"))
            assertEquals(name, "SIL OFL 1.1", font.license)
            assertTrue(name, font.author.isNotBlank())
            assertTrue(name, font.file.endsWith(".ttf") || font.file.endsWith(".otf"))
            // The file a download is saved as is a plain name in the fonts directory, as an import's would be.
            assertEquals(name, File(fontsDir, font.file), fontDestination(fontsDir, font.file))
            if (font.zipEntry == null) {
                assertEquals(name, font.size, font.fileSize)
                assertTrue(name, font.url.endsWith("/" + font.file))
            } else {
                assertTrue(name, font.url.endsWith(".zip"))
            }
        }
    }

    @Test
    fun eachPreviewIsASmallPictureOfText() {
        for (font in FontCatalogue.fonts) {
            val bytes = context.resources.openRawResource(font.preview).use { it.readBytes() }
            assertTrue("${font.name}: ${bytes.size} bytes", bytes.size in 1..8 * 1024)
            val preview = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertNotNull(font.name, preview)
            // One line of text, drawn 72 px high, as the page shows it at 24 dp on a 3x screen.
            assertEquals(font.name, 72, preview.height)
            assertTrue(font.name, preview.width in 400..1000)
            assertTrue(font.name, preview.hasAlpha())
        }
    }
}
