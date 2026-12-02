package com.lichader.hipdanext.async

import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.utils.CursorUtils
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * TD-07 and TD-16: which images are uploaded unchanged, and what an upload says its format is.
 * Real image files, decoded and compressed with Robolectric's native graphics.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UploadImgHelperTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val repository = RecordingPostRepository()

    private class Sent(val fileName: String, val mimeType: String, val bytes: ByteArray)

    private class RecordingPostRepository : PostRepository {
        val sent = mutableListOf<Sent>()
        override suspend fun editor(kind: EditorKind): EditorPage = throw UnsupportedOperationException()
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray): ImageUpload {
            sent += Sent(fileName, mimeType, bytes)
            return ImageUpload.Uploaded("900000${sent.size}")
        }
        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = throw UnsupportedOperationException()
    }

    /** An image file of [format] ("jpg", "png" or "gif"), with the EXIF [orientation] tag if given. */
    private fun image(format: String, orientation: Int? = null, width: Int = 64, height: Int = 48): File {
        val pixels = BufferedImage(width, height, if (format == "gif") BufferedImage.TYPE_BYTE_INDEXED else BufferedImage.TYPE_INT_RGB)
        for (x in 0 until width) for (y in 0 until height) pixels.setRGB(x, y, if (x < width / 2) 0xff0000 else 0x0000ff)
        val file = folder.newFile("source-${folder.root.list()!!.size}.$format")
        assertTrue(ImageIO.write(pixels, if (format == "jpg") "jpeg" else format, file))
        if (orientation != null) {
            ExifInterface(file).apply { setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()) }.saveAttributes()
        }
        return file
    }

    private fun upload(original: Boolean, vararg files: File): List<String?> {
        val results = mutableListOf<String?>()
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) = Unit
            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                assertTrue("$message $detail", imgId != null)
                results += imgId
            }
        }
        UploadImgHelper(
            ApplicationProvider.getApplicationContext(),
            SingletonEntryPoint.get().settings(),
            EditorBridge(repository),
            ForumErrorFormatter { true },
            listener, "100001", "hash", files.map { Uri.fromFile(it) }.toTypedArray(), original,
        ).upload()
        return results
    }

    private fun orientation(file: File) = CursorUtils.getImageFileInfo(file).orientation

    @Test
    fun orientationIsTheRotationTheCompressorApplies() {
        assertEquals(90, orientation(image("jpg", ExifInterface.ORIENTATION_ROTATE_90)))
        assertEquals(180, orientation(image("jpg", ExifInterface.ORIENTATION_ROTATE_180)))
        assertEquals(270, orientation(image("jpg", ExifInterface.ORIENTATION_ROTATE_270)))
    }

    @Test
    fun imagesThatNeedNoRotationHaveOrientationZero() {
        assertEquals(0, orientation(image("jpg", ExifInterface.ORIENTATION_NORMAL)))
        assertEquals(0, orientation(image("jpg")))
        assertEquals(0, orientation(image("png")))
        assertEquals(0, orientation(image("gif")))
        // The compressor can't flip, so mirrored images count as needing no rotation.
        assertEquals(0, orientation(image("jpg", ExifInterface.ORIENTATION_FLIP_HORIZONTAL)))
        assertEquals(0, orientation(image("jpg", ExifInterface.ORIENTATION_TRANSPOSE)))
    }

    @Test
    fun aGifUnderTheLimitIsUploadedUnchanged() {
        val gif = image("gif")
        upload(original = false, gif)

        val sent = repository.sent.single()
        assertEquals("image/gif", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi-") && sent.fileName.endsWith(".gif"))
        assertArrayEquals(gif.readBytes(), sent.bytes)
    }

    @Test
    fun theOriginalOptionUploadsAnUntaggedJpegUnchanged() {
        val jpeg = image("jpg")
        upload(original = true, jpeg)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertArrayEquals(jpeg.readBytes(), sent.bytes)
    }

    @Test
    fun theOriginalOptionUploadsANormallyOrientedJpegUnchanged() {
        val jpeg = image("jpg", orientation = ExifInterface.ORIENTATION_NORMAL)
        upload(original = true, jpeg)

        assertArrayEquals(jpeg.readBytes(), repository.sent.single().bytes)
    }

    @Test
    fun aRotatedJpegIsCompressedEvenWithTheOriginalOption() {
        val jpeg = image("jpg", orientation = ExifInterface.ORIENTATION_ROTATE_90)
        upload(original = true, jpeg)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi_"))
        assertFalse(jpeg.readBytes().contentEquals(sent.bytes))
    }

    @Test
    fun aCompressedPngIsSentAsJpeg() {
        upload(original = false, image("png"))

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi_") && sent.fileName.endsWith(".jpg"))
        assertEquals(listOf(0xff.toByte(), 0xd8.toByte()), sent.bytes.take(2))
    }

    @Test
    fun eachImageInABatchIsDescribedByItsOwnFormat() {
        val gif = image("gif")
        upload(original = false, image("png"), gif)

        val (png, sentGif) = repository.sent
        assertEquals("image/jpeg", png.mimeType)
        assertTrue(png.fileName, png.fileName.startsWith("Hi_"))
        assertEquals("image/gif", sentGif.mimeType)
        assertTrue(sentGif.fileName, sentGif.fileName.startsWith("Hi-"))
        assertArrayEquals(gif.readBytes(), sentGif.bytes)
    }
}
