package com.lichader.hipdanext.async

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Bitmap.CompressFormat
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.net.Uri
import androidx.annotation.WorkerThread
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.utils.CursorUtils
import com.lichader.hipdanext.utils.ImageFileInfo
import com.lichader.hipdanext.utils.ImageMetadata
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import id.zelory.compressor.Compressor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Prepares a batch of images and uploads them one by one. Open, as the editor's tests stand in for an upload. */
open class UploadImgHelper @AssistedInject constructor(
    @ApplicationContext private val context: Context,
    settings: HiSettingsHelper,
    private val repository: PostRepository,
    private val errors: ForumErrorFormatter,
    @Assisted private val listener: UploadImgListener,
    @Assisted("uid") private val uid: String?,
    @Assisted("hash") private val hash: String?,
    @Assisted private val uris: Array<Uri>,
    @Assisted private val original: Boolean,
) {

    private var maxUploadSize = 2048 * 1024

    private var message: String = ""
    private var detail: String = ""
    private var thumb: Bitmap? = null
    private var total = 0
    private var current = 0

    // This image's own directory for its copy and compressed versions, deleted when it is done.
    private lateinit var workDir: File
    private lateinit var tempFile: File
    private var compressedFile: File? = null

    /** Creates an [UploadImgHelper] for one batch of images. */
    @AssistedFactory
    fun interface Factory {
        fun create(
            listener: UploadImgListener,
            @Assisted("uid") uid: String?,
            @Assisted("hash") hash: String?,
            uris: Array<Uri>,
            original: Boolean,
        ): UploadImgHelper
    }

    init {
        val maxUploadSize = settings.maxUploadFileSize
        if (maxUploadSize > 0) {
            this.maxUploadSize = maxUploadSize
        }
    }

    interface UploadImgListener {
        fun updateProgress(total: Int, current: Int, percentage: Int)

        fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?)
    }

    /**
     * Prepares and sends each image in turn; reads and compresses them blocking, so call it on a worker thread.
     * Cancelling it stops the request going on, and no further image is sent.
     */
    @WorkerThread
    open suspend fun upload() {
        total = uris.size

        var i = 0
        for (uri in uris) {
            currentCoroutineContext().ensureActive()
            current = i++
            listener.updateProgress(total, current, -1)
            val imgId = uploadImage(uri)
            listener.itemComplete(uri, total, current, message, detail, imgId, thumb)
        }
    }

    private suspend fun uploadImage(uri: Uri): String? {
        thumb = null
        message = ""
        detail = ""
        compressedFile = null
        // Every file this image needs goes in its own directory, removed however the upload ends (TD-17).
        workDir = File(Utils.getUploadDir(), getRandonTempFilename(uri))
        tempFile = File(workDir, "source")
        try {
            return prepareAndPost(uri)
        } finally {
            Utils.deleteDir(workDir)
        }
    }

    private suspend fun prepareAndPost(uri: Uri): String? {
        try {
            if (!workDir.mkdirs())
                throw IOException("Can't create $workDir")
            Utils.copy(uri, tempFile)
        } catch (e: Exception) {
            message = "无法读取选择的图片文件"
            detail = "\n" + uri.toString() +
                "\n" + Utils.getStackTrace(e)
            Logger.e(e)
            return null
        }

        val imageFileInfo = CursorUtils.getImageFileInfo(tempFile)
        if (imageFileInfo == null) {
            message = "无法解析图片信息"
            detail = "\n" + uri.toString()
            return null
        }

        if (imageFileInfo.isGif &&
            imageFileInfo.fileSize > maxUploadSize
        ) {
            message = "GIF图片大小不能超过" + Utils.toSizeText(maxUploadSize.toLong())
            return null
        }

        val bytes: ByteArray
        val mime: String
        try {
            val uploadPath: String
            // Never null for a picture read from a file.
            val sourcePath = imageFileInfo.filePath.orEmpty()
            // An image sent as it is goes without the metadata that can say where it was taken. One that can't be
            // read for that is compressed instead, which keeps none.
            val asIs = if (isDirectUploadable(imageFileInfo)) ImageMetadata.strip(readFile(sourcePath), imageFileInfo.mime) else null
            if (asIs != null) {
                mime = imageFileInfo.mime
                uploadPath = sourcePath
            } else {
                val compressed = compressImageFile(imageFileInfo)
                compressedFile = compressed
                if (compressed == null) {
                    message = "无法压缩图片至指定大小 " + Utils.toSizeText(maxUploadSize.toLong())
                    detail = "\n" + uri.toString() +
                        "\n文件类型 : " + imageFileInfo.mime +
                        "\n原始大小 : " + Utils.toSizeText(imageFileInfo.fileSize)
                    return null
                }
                // The compressor always writes JPEG, whatever the source was.
                mime = COMPRESSED_MIME
                uploadPath = compressed.absolutePath
            }
            thumb = thumbnail(uploadPath)
            if (thumb == null) {
                message = "无法解码图片"
                detail = "\n" + uri.toString() +
                    "\n文件类型 : " + imageFileInfo.mime
                return null
            }
            bytes = asIs ?: readFile(uploadPath)
        } catch (e: Exception) {
            message = "处理图片发生错误"
            detail = "\n" + uri.toString() +
                "\n" + Utils.getStackTrace(e)
            return null
        }

        var imgId: String? = null
        try {
            imgId = postImage(mime, bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e(e)
            message = errors.format(e)
            detail = "原图限制：" + Utils.toSizeText(maxUploadSize.toLong()) +
                "\n实际大小：" + Utils.toSizeText(bytes.size.toLong()) +
                "\n" + e.message
        }
        return imgId
    }

    /** Uploads the prepared bytes, which are in the format [mime], and waits for the forum's answer. */
    private suspend fun postImage(mime: String, bytes: ByteArray): String? {
        val formatter = SimpleDateFormat("yyMMdd_HHmmss", Locale.US)
        val fileName = "Hi" + (if (compressedFile != null) "_" else "-") + formatter.format(Date()) + "." + Utils.getImageFileSuffix(mime)
        // As before, an editor page without these fails the upload, with no request.
        val response = when (val upload = repository.uploadImage(uid!!, hash!!, fileName, mime, bytes)) {
            is ImageUpload.Uploaded -> return upload.imageId
            is ImageUpload.NoImageId -> {
                message = "无效上传图片ID"
                upload.response
            }
            is ImageUpload.Unrecognized -> {
                message = "无法获取图片ID"
                upload.response
            }
        }
        detail = "原图限制：" + Utils.toSizeText(maxUploadSize.toLong()) +
            "\n实际大小：" + Utils.toSizeText(bytes.size.toLong()) +
            "\n" + response
        return null
    }

    @Throws(Exception::class)
    private fun compressImageFile(imageFileInfo: ImageFileInfo): File? {
        var maxDimension = maxOf(imageFileInfo.width, imageFileInfo.height)
        maxDimension = minOf(maxDimension, MAX_DIMENSION)
        val compressedFilename = "compressed.jpg"
        for (i in 0 until 5) {
            val dimension = (maxDimension * (5 - i) * 0.1).toInt()
            val compressedFile = Compressor(context)
                .setMaxWidth(dimension)
                .setMaxHeight(dimension)
                .setQuality(MAX_QUALITY)
                .setCompressFormat(CompressFormat.JPEG)
                .setDestinationDirectoryPath(workDir.absolutePath)
                .compressToFile(tempFile, compressedFilename)
            if (compressedFile.length() <= maxUploadSize) {
                return compressedFile
            }
        }
        return null
    }

    /**
     * Whether the image goes as it is: it must fit the forum's limit, need no rotation and be of a format the forum
     * takes. With [original] (原图) that is enough; otherwise (压缩) only GIFs, very long images and small files go as
     * they are, as compressing them would spoil them or gain little.
     */
    private fun isDirectUploadable(imageFileInfo: ImageFileInfo): Boolean {
        val w = imageFileInfo.width
        val h = imageFileInfo.height

        return (
            original || imageFileInfo.isGif || (maxOf(w, h) * 1.0 / minOf(w, h) >= 3) ||
                imageFileInfo.fileSize <= SMALL_IMAGE_SIZE
            ) &&
            imageFileInfo.orientation <= 0 &&
            isMimeSupported(imageFileInfo.mime) &&
            imageFileInfo.fileSize <= maxUploadSize
    }

    private fun isMimeSupported(mime: String?): Boolean {
        return !mime.isNullOrEmpty() &&
            (
                mime.contains("jpg") ||
                    mime.contains("jpeg") ||
                    mime.contains("png") ||
                    mime.contains("gif") ||
                    mime.contains("bmp")
                )
    }

    companion object {
        private const val MAX_QUALITY = 80
        private const val MAX_DIMENSION = 2560
        private const val THUMB_SIZE = 256
        private const val COMPRESSED_MIME = "image/jpeg"

        /** 压缩 leaves an image file this small as it is: compressing it would gain little. */
        internal const val SMALL_IMAGE_SIZE = 300 * 1024

        private fun getRandonTempFilename(uri: Uri): String {
            return try {
                Utils.md5(uri.toString() + System.currentTimeMillis())
            } catch (e: Exception) {
                System.currentTimeMillis().toString()
            }
        }

        /**
         * The image's thumbnail, decoded at a reduced size: a photo of many megapixels is never decoded
         * whole just to make a thumbnail (TD-32). Null if the image can't be decoded.
         */
        private fun thumbnail(path: String): Bitmap? {
            val options = BitmapFactory.Options()
            options.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, options)
            options.inSampleSize = sampleSize(options.outWidth, options.outHeight, THUMB_SIZE)
            options.inJustDecodeBounds = false
            val bitmap = BitmapFactory.decodeFile(path, options) ?: return null
            return ThumbnailUtils.extractThumbnail(bitmap, THUMB_SIZE, THUMB_SIZE, ThumbnailUtils.OPTIONS_RECYCLE_INPUT)
        }

        /** The largest power of two that keeps both sides of the decoded image at least [target] pixels. */
        internal fun sampleSize(width: Int, height: Int, target: Int): Int {
            var sample = 1
            while (width / (sample * 2) >= target && height / (sample * 2) >= target)
                sample *= 2
            return sample
        }

        /** The file's bytes, read once into an array of its size. */
        @Throws(IOException::class)
        private fun readFile(path: String): ByteArray {
            val file = File(path)
            val bytes = ByteArray(file.length().toInt())
            DataInputStream(FileInputStream(file)).use { input -> input.readFully(bytes) }
            return bytes
        }
    }
}
