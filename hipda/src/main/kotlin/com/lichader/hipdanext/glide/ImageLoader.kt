package com.lichader.hipdanext.glide

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.WorkerThread
import androidx.core.util.Consumer
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Downloads thread images into Glide's cache and records their size and type in [ImageContainer],
 * reporting through [ImageEvents], as the old `GlideImageJob` did. Up to five run at a time, so the forum's image
 * server never has more than five downloads from the app at once.
 */
@Singleton
class ImageLoader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: HiSettingsHelper,
) {

    // Shares the IO threads instead of keeping five of its own; still up to five downloads at a time, the others wait.
    private val queue = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(MAX_DOWNLOADS))

    /** Downloads [url] in the background, or with [networkFetch] false only reads Glide's cache. */
    fun load(url: String, networkFetch: Boolean) {
        if (networkFetch) ImageEvents.send(GlideImageEvent(url, 0, ImageInfo.IN_PROGRESS))
        queue.launch { download(url, networkFetch) }
    }

    private val _waiting = MutableStateFlow(0)

    /** How many downloads the user waits on ([downloadWithProgress]); the picture viewer shows 请稍候... meanwhile. */
    val waiting: StateFlow<Int> = _waiting.asStateFlow()

    /**
     * Downloads [url] for [activity] while [waiting] counts it, then calls [done] with the failure,
     * if any, as the old `FileDownTask` did. Nothing is called back once the screen is gone.
     */
    fun downloadWithProgress(activity: FragmentActivity, url: String, done: Consumer<Throwable?>) {
        _waiting.update { it + 1 }
        activity.lifecycleScope.launch {
            val error = try {
                withContext(Dispatchers.IO) {
                    try {
                        download(url, true)
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        e
                    }
                }
            } finally {
                // Also when the screen went meanwhile, so the next one doesn't wait on it.
                _waiting.update { it - 1 }
            }
            done.accept(error)
        }
    }

    @WorkerThread
    fun download(url: String, networkFetch: Boolean) {
        val imageInfo = ImageContainer.getImageInfo(url)
        // Glide's listener reports a failed download, which then throws here too: it is reported once.
        var failed = false
        try {
            Glide.with(context)
                .download(url)
                .listener(object : RequestListener<File> {
                    override fun onLoadFailed(e: GlideException?, model: Any?, target: Target<File>, isFirstResource: Boolean): Boolean {
                        if (networkFetch) {
                            failed = true
                            Logger.e(e)
                            imageInfo.setStatus(ImageInfo.FAIL)
                            val message = "url : " + url + "\n\nmessage : " + (e?.message ?: "NULL")
                            imageInfo.setMessage(message)
                            ImageEvents.send(GlideImageEvent(url, -1, ImageInfo.FAIL, message))
                        }
                        return false
                    }

                    override fun onResourceReady(resource: File, model: Any, target: Target<File>?, dataSource: DataSource, isFirstResource: Boolean): Boolean {
                        ready(url, imageInfo, resource)
                        return false
                    }
                })
                .onlyRetrieveFromCache(!networkFetch)
                .submit()
                .get()
        } catch (e: Exception) {
            if (networkFetch && !failed) {
                Logger.e(e)
                imageInfo.setStatus(ImageInfo.FAIL)
                var message = ""
                if (settings.isErrorReportMode) {
                    message = "url : $url\n\nmessage : " + if (e is ExecutionException && e.cause != null) e.cause!!.message else e.message
                }
                ImageEvents.send(GlideImageEvent(url, -1, ImageInfo.FAIL, message))
            }
        }
    }

    private fun ready(url: String, imageInfo: ImageInfo, cacheFile: File) {
        if (!imageInfo.isSuccess) {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // Reads only the size and type.
            BitmapFactory.decodeFile(cacheFile.path, options)
            var width = options.outWidth
            var height = options.outHeight
            val mime = Utils.nullToText(options.outMimeType)
            var orientation = 0
            val type = mime.lowercase()
            if ("jpeg" in type || "jpg" in type || "png" in type) {
                try {
                    orientation = ExifInterface(cacheFile.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
                } catch (e: Exception) {
                    Logger.e(e)
                }
            }
            if (orientation == ExifInterface.ORIENTATION_ROTATE_90 || orientation == ExifInterface.ORIENTATION_ROTATE_270) {
                width = options.outHeight
                height = options.outWidth
            }
            imageInfo.setStatus(ImageInfo.SUCCESS)
            imageInfo.setProgress(100)
            imageInfo.setPath(cacheFile.path)
            imageInfo.setWidth(width)
            imageInfo.setHeight(height)
            imageInfo.setMime(mime)
            imageInfo.setFileSize(cacheFile.length())
            if (orientation > 0) imageInfo.setOrientation(orientation)
            ImageContainer.markImageReady(url, imageInfo)
        }
        ImageEvents.send(GlideImageEvent(url, 100, ImageInfo.SUCCESS))
    }
}

/** The most images downloaded at a time. */
private const val MAX_DOWNLOADS = 5
