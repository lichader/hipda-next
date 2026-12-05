package com.lichader.hipdanext.utils

import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/** Reading a picked image's size, type and rotation, decoded with Robolectric's native graphics. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CursorUtilsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun image(name: String, format: String, width: Int = 64, height: Int = 48): File {
        val file = folder.newFile(name)
        assertTrue(ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, file))
        return file
    }

    @Test
    fun anImageFileIsDescribed() {
        val file = image("source.png", "png", width = 64, height = 48)

        val info = CursorUtils.getImageFileInfo(file)!!

        assertEquals(file.absolutePath, info.filePath)
        assertEquals("source.png", info.fileName)
        assertEquals("image/png", info.mime)
        assertEquals(file.length(), info.fileSize)
        assertEquals(64, info.width)
        assertEquals(48, info.height)
        assertEquals(0, info.orientation)
    }

    @Test
    fun aJpegsExifRotationIsRead() {
        val file = image("source.jpg", "jpeg")
        ExifInterface(file).apply { setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_270.toString()) }
            .saveAttributes()

        val info = CursorUtils.getImageFileInfo(file)!!

        assertEquals("image/jpeg", info.mime)
        assertEquals(270, info.orientation)
    }

    @Test
    fun aMissingFileHasNoInfo() {
        assertNull(CursorUtils.getImageFileInfo(File(folder.root, "missing.jpg")))
    }

    @Test
    fun aFileThatIsNotAnImageHasNoInfo() {
        val file = folder.newFile("notes.txt").apply { writeText("not an image") }

        assertNull(CursorUtils.getImageFileInfo(file))
    }
}
