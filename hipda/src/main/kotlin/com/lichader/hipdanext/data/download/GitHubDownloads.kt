package com.lichader.hipdanext.data.download

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * GitHub, not the forum: update.json, the update's APK and the 字体库's fonts. A client of their own, without the
 * forum's cookies, HTTP cache, interceptors, response recorder and retries. It follows redirects, as release downloads
 * go on to GitHub's file servers. A slow network may pause a while between reads.
 */
internal object GitHubHttp {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}

/** The server answered with the error [code]. */
internal class HttpStatusException(val code: Int) : IOException("HTTP $code")

/** The file downloaded isn't the one expected: another size or SHA-256. */
internal class DownloadMismatchException(message: String) : Exception(message)

/**
 * Runs this call off the main thread and hands [block] its response. Cancelling cancels the call too, which a read
 * waiting for the network wouldn't notice by itself; the IOException that follows gives way to the cancellation.
 */
internal suspend fun <T> Call.await(block: suspend (Response) -> T): T = withContext(Dispatchers.IO) {
    val call = this@await
    val watch = launch(start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
    try {
        call.execute().use { block(it) }
    } catch (e: IOException) {
        ensureActive()
        throw e
    } finally {
        watch.cancel()
    }
}

/**
 * Downloads [url] with [client] into [file], reporting the bytes received so far, and checks that it is [size] bytes
 * with the SHA-256 [sha256]. Cancelling stops the request; nothing is retried. Throws [HttpStatusException] for an
 * error answer, [DownloadMismatchException] for another file, and another IOException when the connection or the
 * file fails; [file] may then hold part of the download.
 */
internal suspend fun downloadVerified(
    client: OkHttpClient,
    url: String,
    file: File,
    size: Long,
    sha256: String,
    onProgress: (Long) -> Unit,
) {
    val digest = MessageDigest.getInstance("SHA-256")
    client.newCall(Request.Builder().url(url).build()).await { response ->
        if (!response.isSuccessful) throw HttpStatusException(response.code)
        var received = 0L
        response.body!!.byteStream().use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    received += read
                    if (received > size) throw DownloadMismatchException("more than $size bytes")
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    onProgress(received)
                }
            }
        }
        if (received != size) throw DownloadMismatchException("$received bytes, not $size")
    }
    val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    if (actual != sha256) throw DownloadMismatchException("SHA-256 $actual, not $sha256")
}
