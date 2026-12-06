package com.lichader.hipdanext.glide

import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.model.GlideUrl
import com.bumptech.glide.util.ContentLengthInputStream
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.utils.HiUtils
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.IOException
import java.io.InputStream

/**
 * From glide-okhttp-integration-1.3.1.jar
 * Fetches an [InputStream] using the okhttp library.
 */
class ImageStreamFetcher(private val client: OkHttpClient, private val url: GlideUrl) : DataFetcher<InputStream> {
    private var stream: InputStream? = null
    private var responseBody: ResponseBody? = null
    // The request in flight, for cancel(), which Glide calls from another thread (TD-26).
    @Volatile
    private var call: Call? = null

    private val stringUrl: String = url.toStringUrl()

    override fun getDataClass(): Class<InputStream> {
        return InputStream::class.java
    }

    override fun getDataSource(): DataSource {
        return DataSource.REMOTE
    }

    override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
        val request = getRequest()
        try {
            val c = client.newCall(request)
            call = c
            val response = c.execute()
            val body = response.body
            responseBody = body
            if (!response.isSuccessful) {
                throw IOException(OkHttpHelper.ERROR_CODE_PREFIX + response.code)
            }
            val contentLength = body!!.contentLength()
            val s = ContentLengthInputStream.obtain(body.byteStream(), contentLength)
            stream = s
            callback.onDataReady(s)
        } catch (e: Exception) {
            callback.onLoadFailed(e)
        }
    }

    private fun getRequest(): Request {
        val requestBuilder = Request.Builder()
            .url(forumOverHttps(stringUrl))

        for ((key, value) in url.headers) {
            requestBuilder.addHeader(key, value)
        }

        //hack, replace User-Agent
        if (stringUrl.contains("." + HiUtils.CookieDomain + "/")) {
            requestBuilder.removeHeader("User-Agent")
            requestBuilder.header("User-Agent", HiUtils.getUserAgent())
        }

        return requestBuilder.build()
    }

    override fun cleanup() {
        val s = stream
        if (s != null) {
            try {
                s.close()
            } catch (e: IOException) {
                // Ignored
            }
        }
        responseBody?.close()
    }

    /** Stops the download when Glide no longer needs it, for example when its view went away. */
    override fun cancel() {
        call?.cancel()
    }

    companion object {
        /**
         * [url] over HTTPS if it is on the forum, which allows no plain HTTP
         * (network_security_config.xml); old posts still link some forum images over HTTP (TD-05).
         */
        internal fun forumOverHttps(url: String): String {
            val parsed = url.toHttpUrlOrNull()
            if (parsed == null || parsed.isHttps)
                return url
            val host = parsed.host
            if (host != HiUtils.CookieDomain && !host.endsWith("." + HiUtils.CookieDomain))
                return url
            return parsed.newBuilder().scheme("https").build().toString()
        }
    }
}
