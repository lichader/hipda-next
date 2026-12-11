package com.lichader.hipdanext.async

import android.graphics.Bitmap
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.utils.CursorUtils
import com.lichader.hipdanext.utils.Utils
import com.lichader.hipdanext.forum.ForumException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.random.Random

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
        var error: Exception? = null

        /** The forum's answer in place of an image ID, if set. */
        var answer: ImageUpload? = null

        /** The forum takes the request and never answers. */
        var silent = false
        override suspend fun editor(kind: EditorKind): EditorPage = throw UnsupportedOperationException()
        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray): ImageUpload {
            error?.let { throw it }
            sent += Sent(fileName, mimeType, bytes)
            if (silent) awaitCancellation()
            return answer ?: ImageUpload.Uploaded("900000${sent.size}")
        }
        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = throw UnsupportedOperationException()
    }

    /**
     * An image file of [format] ("jpg", "png" or "gif"), with the EXIF [orientation] tag if given. A [noisy] one is
     * random pixels, which no format makes small: a photo's file size.
     */
    private fun image(format: String, orientation: Int? = null, width: Int = 64, height: Int = 48, noisy: Boolean = false): File {
        val pixels = BufferedImage(width, height, if (format == "gif") BufferedImage.TYPE_BYTE_INDEXED else BufferedImage.TYPE_INT_RGB)
        val random = Random(1)
        for (x in 0 until width) for (y in 0 until height) {
            pixels.setRGB(x, y, if (noisy) random.nextInt(0x1000000) else if (x < width / 2) 0xff0000 else 0x0000ff)
        }
        val file = folder.newFile("source-${folder.root.list()!!.size}.$format")
        assertTrue(ImageIO.write(pixels, if (format == "jpg") "jpeg" else format, file))
        if (orientation != null) {
            ExifInterface(file).apply { setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()) }.saveAttributes()
        }
        return file
    }

    private fun upload(original: Boolean, vararg files: File): List<String?> = upload(original, true, *files)

    private val thumbnails = mutableListOf<Bitmap?>()

    /** What each image's result said, and its details. */
    private val messages = mutableListOf<String?>()
    private val details = mutableListOf<String?>()

    /** Uploads [files]; each must be uploaded if [succeeds], else each must fail. Returns the image IDs. */
    private fun upload(original: Boolean, succeeds: Boolean, vararg files: File): List<String?> {
        val results = mutableListOf<String?>()
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) = Unit
            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                assertEquals("$message $detail", succeeds, imgId != null)
                results += imgId
                thumbnails += thumbtail
                messages += message
                details += detail
            }
        }
        runBlocking {
            UploadImgHelper(
                ApplicationProvider.getApplicationContext(),
                SingletonEntryPoint.get().settings(),
                repository,
                ForumErrorFormatter { true },
                listener, "100001", "hash", files.map { Uri.fromFile(it) }.toTypedArray(), original,
            ).upload()
        }
        return results
    }

    private fun orientation(file: File) = CursorUtils.getImageFileInfo(file)!!.orientation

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
    fun compressingLeavesASmallImageAsItIs() {
        val png = image("png")
        upload(original = false, png)

        val sent = repository.sent.single()
        assertEquals("image/png", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi-"))
        assertArrayEquals(png.readBytes(), sent.bytes)
    }

    @Test
    fun theOriginalOptionUploadsALargeImageThatFitsTheLimitUnchanged() {
        val png = largePng()
        upload(original = true, png)

        val sent = repository.sent.single()
        assertEquals("image/png", sent.mimeType)
        assertArrayEquals(png.readBytes(), sent.bytes)
    }

    @Test
    fun theOriginalOptionStillCompressesAnImageOverTheLimit() {
        val png = largePng()
        SingletonEntryPoint.get().settings().maxUploadFileSize = (png.length() - 1).toInt()
        upload(original = true, png)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.bytes.size < png.length())
    }

    @Test
    fun theOriginalOptionUploadsAnUntaggedJpegUnchanged() {
        val jpeg = image("jpg")
        upload(original = true, jpeg)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertArrayEquals(jpeg.readBytes(), sent.bytes)
    }

    /** Tags [file] with where and with what it was taken, as a phone's camera does. */
    private fun tagWithPlace(file: File) = file.also {
        ExifInterface(it).apply {
            setLatLong(-37.8136, 144.9631)
            setAttribute(ExifInterface.TAG_MAKE, "Google")
            setAttribute(ExifInterface.TAG_MODEL, "Pixel 7")
        }.saveAttributes()
    }

    private fun exif(bytes: ByteArray) = ExifInterface(bytes.inputStream())

    @Test
    fun theOriginalOptionSendsAJpegWithoutWhereItWasTaken() {
        val jpeg = tagWithPlace(image("jpg", orientation = ExifInterface.ORIENTATION_NORMAL))
        upload(original = true, jpeg)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi-"))
        assertEquals(null, exif(sent.bytes).latLong)
        assertEquals(null, exif(sent.bytes).getAttribute(ExifInterface.TAG_MODEL))
        assertArrayEquals("the pixels are untouched", pixels(jpeg.readBytes()), pixels(sent.bytes))
    }

    @Test
    fun aSmallJpegLeftAsItIsGoesWithoutWhereItWasTaken() {
        val jpeg = tagWithPlace(image("jpg"))
        upload(original = false, jpeg)

        val sent = repository.sent.single()
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi-"))
        assertEquals(null, exif(sent.bytes).latLong)
    }

    @Test
    fun aMirroredJpegKeepsOnlyItsOrientation() {
        val jpeg = tagWithPlace(image("jpg", orientation = ExifInterface.ORIENTATION_FLIP_HORIZONTAL))
        upload(original = true, jpeg)

        val sent = exif(repository.sent.single().bytes)
        assertEquals(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, sent.getAttributeInt(ExifInterface.TAG_ORIENTATION, 0))
        assertEquals(null, sent.latLong)
    }

    private fun pixels(bytes: ByteArray): IntArray = ImageIO.read(bytes.inputStream()).let { it.getRGB(0, 0, it.width, it.height, null, 0, it.width) }

    @Test
    fun aRotatedJpegIsCompressedEvenWithTheOriginalOption() {
        val jpeg = image("jpg", orientation = ExifInterface.ORIENTATION_ROTATE_90)
        upload(original = true, jpeg)

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi_"))
        assertFalse(jpeg.readBytes().contentEquals(sent.bytes))
    }

    /** A PNG photo's size, larger than what 压缩 leaves as it is. */
    private fun largePng() = image("png", width = 400, height = 300, noisy = true).also {
        assertTrue(it.length() > UploadImgHelper.SMALL_IMAGE_SIZE)
    }

    @Test
    fun aCompressedPngIsSentAsJpeg() {
        upload(original = false, largePng())

        val sent = repository.sent.single()
        assertEquals("image/jpeg", sent.mimeType)
        assertTrue(sent.fileName, sent.fileName.startsWith("Hi_") && sent.fileName.endsWith(".jpg"))
        assertEquals(listOf(0xff.toByte(), 0xd8.toByte()), sent.bytes.take(2))
    }

    @Test
    fun eachImageInABatchIsDescribedByItsOwnFormat() {
        val gif = image("gif")
        upload(original = false, largePng(), gif)

        val (png, sentGif) = repository.sent
        assertEquals("image/jpeg", png.mimeType)
        assertTrue(png.fileName, png.fileName.startsWith("Hi_"))
        assertEquals("image/gif", sentGif.mimeType)
        assertTrue(sentGif.fileName, sentGif.fileName.startsWith("Hi-"))
        assertArrayEquals(gif.readBytes(), sentGif.bytes)
    }

    private val uploadDir get() = Utils.getUploadDir()

    private fun assertNothingLeftBehind() = assertEquals(emptyList<String>(), uploadDir.list()!!.toList())

    @Test
    fun aSuccessfulUploadLeavesNoFiles() {
        upload(original = false, image("png"), image("gif"))

        assertNothingLeftBehind()
    }

    @Test
    fun aFileThatIsNotAnImageLeavesNoFiles() {
        upload(original = false, succeeds = false, folder.newFile("notes.txt").apply { writeText("not an image") })

        assertNothingLeftBehind()
    }

    @Test
    fun anOversizedGifLeavesNoFiles() {
        SingletonEntryPoint.get().settings().maxUploadFileSize = 50
        upload(original = false, succeeds = false, image("gif"))

        assertNothingLeftBehind()
    }

    @Test
    fun anImageThatCantBeCompressedEnoughLeavesNoFiles() {
        SingletonEntryPoint.get().settings().maxUploadFileSize = 50
        upload(original = false, succeeds = false, image("png"))

        assertNothingLeftBehind()
    }

    @Test
    fun aFailedUploadLeavesNoFiles() {
        repository.error = ForumException.Http(413, "Too Large")
        upload(original = false, succeeds = false, image("png"))

        assertNothingLeftBehind()
    }

    @Test
    fun aFailedOrRefusedUploadSaysWhy() {
        repository.error = ForumException.Http(413, "Too Large")
        upload(original = false, succeeds = false, image("png"))
        repository.error = null
        repository.answer = ImageUpload.NoImageId("ERROR")
        upload(original = false, succeeds = false, image("png"))
        repository.answer = ImageUpload.Unrecognized("<html>")
        upload(original = false, succeeds = false, image("png"))

        assertEquals(listOf("错误代码 (413)", "无效上传图片ID", "无法获取图片ID"), messages)
    }

    @Test
    fun eachFailureSaysOnlyItsOwnDetails() {
        SingletonEntryPoint.get().settings().maxUploadFileSize = 50
        val notAnImage = folder.newFile("notes.txt").apply { writeText("not an image") }
        upload(original = false, succeeds = false, notAnImage, image("gif"))

        assertEquals("无法解析图片信息", messages[0])
        assertTrue(messages[1]!!, messages[1]!!.startsWith("GIF图片大小不能超过"))
        assertEquals("not the text file's", "", details[1])
    }

    @Test
    fun cancellingTheUploadStopsItsRequestAndTheImagesAfterIt() = runBlocking {
        repository.silent = true
        val completed = mutableListOf<Uri>()
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) = Unit
            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                completed += uri
            }
        }
        val uris = arrayOf(Uri.fromFile(image("png")), Uri.fromFile(image("png")))
        val upload = launch(Dispatchers.IO) {
            UploadImgHelper(
                ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings(), repository, ForumErrorFormatter { true },
                listener, "100001", "hash", uris, false,
            ).upload()
        }
        withTimeout(5000) { while (repository.sent.isEmpty()) delay(10) }

        assertNotNull("the upload stops", withTimeoutOrNull(5000) { upload.cancel(); upload.join() })
        assertEquals("the second image is not sent", 1, repository.sent.size)
        assertEquals(emptyList<Uri>(), completed)
        assertNothingLeftBehind()
    }

    @Test
    fun anEditorPageWithoutItsIdsSendsNothing() {
        val results = mutableListOf<String?>()
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) = Unit
            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                results += imgId
            }
        }

        runBlocking {
            UploadImgHelper(
                ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings(), repository, ForumErrorFormatter { true },
                listener, null, null, arrayOf(Uri.fromFile(image("png"))), false,
            ).upload()
        }

        assertEquals(listOf<String?>(null), results)
        assertTrue(repository.sent.isEmpty())
        assertNothingLeftBehind()
    }

    @Test
    fun theDailyCleanupKeepsWhatAnUploadInProgressJustMade() {
        val old = File(uploadDir, "old").apply { mkdirs(); File(this, "source").writeText("x") }
        old.setLastModified(System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000)
        val current = File(uploadDir, "current").apply { mkdirs(); File(this, "source").writeText("x") }

        Utils.cleanTempUploadFiles()

        assertFalse(old.exists())
        assertTrue(File(current, "source").exists())
    }

    @Test
    fun thumbnailsAreDecodedAtAReducedSize() {
        // A 4000 x 3000 photo is decoded at 1/8 for a 256-pixel thumbnail, not whole.
        assertEquals(8, UploadImgHelper.sampleSize(4000, 3000, 256))
        assertEquals(1, UploadImgHelper.sampleSize(256, 256, 256))
        assertEquals(1, UploadImgHelper.sampleSize(100, 5000, 256))
        assertEquals(2, UploadImgHelper.sampleSize(600, 520, 256))
    }

    @Test
    fun aLargeImageStillGetsAFullSizeThumbnail() {
        upload(original = true, image("png", width = 3000, height = 2000))

        val thumb = thumbnails.single()!!
        assertEquals(listOf(256, 256), listOf(thumb.width, thumb.height))
    }
}
