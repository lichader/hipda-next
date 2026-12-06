package com.lichader.hipdanext.glide

import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.data.DataFetcher
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

class AvatarStreamFetcher(private val client: OkHttpClient, model: AvatarModel) : DataFetcher<InputStream> {
    private var responseBody: ResponseBody? = null
    // The request in flight, for cancel(), which Glide calls from another thread (TD-26).
    @Volatile
    private var call: Call? = null
    // The stream handed to Glide, which leaves closing it to cleanup() (TD-29).
    private var stream: InputStream? = null

    private val stringUrl: String = model.url
    private val defaultWhenMissing: Boolean = model.isDefaultWhenMissing

    override fun getDataClass(): Class<InputStream> {
        return InputStream::class.java
    }

    override fun getDataSource(): DataSource {
        return DataSource.REMOTE
    }

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        try {
            val f = GlideHelper.getAvatarFile(stringUrl)
                ?: throw IOException("cannot get avatar file")
            if (refetch(f)) {
                if (!f.exists() || f.delete()) {
                    val request = getRequest()
                    val c = client.newCall(request)
                    call = c
                    val response = c.execute()
                    responseBody = response.body

                    if (!response.isSuccessful) {
                        if (response.code == 404) {
                            if (!f.createNewFile())
                                Logger.e("create file failed : " + f.name)
                        }
                    } else {
                        saveAvatar(response, f)
                    }
                }
            }
            if (!f.exists()) {
                //network error, retry next time
                callback.onDataReady(null)
            } else if (f.length() == 0L) {
                //avatar not found, cache with zero length file
                if (!defaultWhenMissing) {
                    callback.onLoadFailed(FileNotFoundException("No avatar: $stringUrl"))
                    return
                }
                val s = FileInputStream(GlideHelper.DEFAULT_AVATAR_FILE)
                stream = s
                callback.onDataReady(s)
            } else {
                val s = FileInputStream(f)
                stream = s
                callback.onDataReady(s)
            }
        } catch (e: Exception) {
            callback.onLoadFailed(e)
        }
    }

    /** Writes the avatar to a temporary file, then moves it into place, so no partial avatar is cached. */
    private fun saveAvatar(response: Response, f: File) {
        val temp = File(f.path + ".part")
        try {
            response.body!!.byteStream().use { `is` ->
                BufferedInputStream(`is`).use { input ->
                    FileOutputStream(temp).use { output ->
                        var count: Int
                        val data = ByteArray(4096)
                        while (input.read(data).also { count = it } != -1) {
                            output.write(data, 0, count)
                        }
                        output.flush()
                    }
                }
            }
        } catch (e: Exception) {
            temp.delete()
            return
        }
        if (!temp.renameTo(f))
            temp.delete()
    }

    private fun getRequest(): Request {
        val requestBuilder = Request.Builder()
            .url(stringUrl)

        //hack, replace User-Agent
        requestBuilder.removeHeader("User-Agent")
        requestBuilder.header("User-Agent", HiUtils.getUserAgent())

        return requestBuilder.build()
    }

    private fun refetch(f: File): Boolean {
        //cache avatar for 3 days, cache not found avatar for 1 day
        return !f.exists()
            || (f.length() > 0 && f.lastModified() < System.currentTimeMillis() - GlideHelper.AVATAR_CACHE_MILLS)
            || (f.length() == 0L && f.lastModified() < System.currentTimeMillis() - GlideHelper.AVATAR_404_CACHE_MILLS)
    }

    override fun cleanup() {
        val s = stream
        if (s != null) {
            try {
                s.close()
            } catch (ignored: IOException) {
            }
        }
        responseBody?.close()
    }

    /** Stops the download when Glide no longer needs it, for example when its view went away. */
    override fun cancel() {
        call?.cancel()
    }
}
