package com.lichader.hipdanext.utils

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the upload reads about a picked image file. */
@RunWith(AndroidJUnit4::class)
class ImageFileInfoTest {

    @Test
    fun aNewInfoHasNoFileAndAnUnknownOrientation() {
        val info = ImageFileInfo()

        assertNull(info.filePath)
        assertNull(info.fileName)
        assertEquals(-1, info.orientation)
        assertEquals(0L, info.fileSize)
        assertEquals("", info.mime)
        assertEquals(0, info.width)
        assertEquals(0, info.height)
        assertFalse(info.isGif)
    }

    @Test
    fun theFieldsReadBackWhatWasSet() {
        val info = ImageFileInfo()
        info.filePath = "/data/upload/source"
        info.orientation = 90
        info.fileSize = 3_000_000_000L
        info.width = 4000
        info.height = 3000

        assertEquals("/data/upload/source", info.filePath)
        assertEquals(90, info.orientation)
        assertEquals(3_000_000_000L, info.fileSize)
        assertEquals(4000, info.width)
        assertEquals(3000, info.height)
    }

    @Test
    fun theMimeTypeIsReadInLowerCaseAndNullReadsEmpty() {
        val info = ImageFileInfo()

        info.setMime("IMAGE/JPEG")
        assertEquals("image/jpeg", info.mime)
        assertFalse(info.isGif)

        info.setMime("Image/GIF")
        assertEquals("image/gif", info.mime)
        assertTrue(info.isGif)

        info.setMime(null)
        assertEquals("", info.mime)
    }

    @Test
    fun theFileNameIsThePathsLastPart() {
        val info = ImageFileInfo()

        info.filePath = "/data/upload/source.jpg"
        assertEquals("source.jpg", info.fileName)

        info.filePath = "source.jpg"
        assertEquals("source.jpg", info.fileName)

        info.filePath = "/data/upload/"
        assertEquals("", info.fileName)
    }
}
