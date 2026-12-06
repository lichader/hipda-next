package com.lichader.hipdanext.forum.http

import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.Charset
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Sends forum requests and returns the decoded response body.
 *
 * The functions are main-safe. OkHttp runs the call and reads the body on its own threads.
 * Cancelling the calling coroutine cancels the HTTP call. All failures are reported as
 * [ForumException].
 */
class ForumTransport(
    private val client: OkHttpClient,
    private val config: ForumConfig,
) {

    suspend fun get(url: String): String = fetch(url).body

    /** Like [get], with the URL the response came from after redirects. */
    suspend fun fetch(url: String): Fetched = execute(newRequest(url).get().build())

    /**
     * Posts [form] as `application/x-www-form-urlencoded`. Values are percent-encoded in
     * [ForumConfig.charset] (the forum expects GBK by default); names are sent as given.
     */
    suspend fun post(url: String, form: Map<String, String>): String = send(url, form.toList()).body

    /** Like [post], for a form whose names may repeat, with the URL the response came from after redirects. */
    suspend fun send(url: String, form: List<Pair<String, String>>): Fetched =
        execute(newRequest(url).post(formBody(form)).build())

    /**
     * Like [send], for a form that must reach the server at most once, such as a forum post. OkHttp does not send it
     * again by itself once it began to go out, as it may after a failure on a reused connection. A failure before any
     * of it was written is a [ForumException.Network] or [ForumException.Timeout] with `sent` false: the server cannot
     * have acted on it. Any later failure has `sent` true: the server may have.
     */
    suspend fun sendOnce(url: String, form: List<Pair<String, String>>): Fetched {
        val body = OnceBody(formBody(form))
        return execute(newRequest(url).post(body).build()) { body.started }
    }

    private fun formBody(form: List<Pair<String, String>>): FormBody {
        // URLEncoder.encode(String, Charset) needs API 33; the String overload exists on API 21.
        val charsetName = config.charset.name()
        return FormBody.Builder().apply {
            for ((name, value) in form) {
                addEncoded(name, URLEncoder.encode(value, charsetName))
            }
        }.build()
    }

    /** Posts [fields] and one file as `multipart/form-data`. */
    suspend fun upload(url: String, fields: Map<String, String>, file: FilePart): String {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM).apply {
            for ((name, value) in fields) addFormDataPart(name, value)
            addFormDataPart(file.name, file.fileName, file.bytes.toRequestBody(file.mimeType.toMediaTypeOrNull()))
        }.build()
        return execute(newRequest(url).post(body).build()).body
    }

    private fun newRequest(url: String): Request.Builder =
        Request.Builder()
            .url(url)
            .header("User-Agent", config.userAgent)
            .cacheControl(CacheControl.FORCE_NETWORK)

    /** Runs [request]; [sent] tells, after a failure, whether the request may have reached the server. */
    private suspend fun execute(request: Request, sent: () -> Boolean = { true }): Fetched {
        val call = client.newCall(request)
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(ForumException.from(e, sent()))
                }

                override fun onResponse(call: Call, response: Response) {
                    // The body is read here, on OkHttp's thread, so the response is always
                    // closed, even when the coroutine was cancelled in the meantime.
                    val body = try {
                        Fetched(response.request.url.toString(), response.use(::decode))
                    } catch (e: Throwable) {
                        // Anything else must still resume the caller, or it would wait forever.
                        continuation.resumeWithException(if (e is IOException) ForumException.from(e) else e)
                        return
                    }
                    continuation.resume(body)
                }
            })
        }
    }

    private fun decode(response: Response): String {
        if (!response.isSuccessful) {
            throw ForumException.Http(response.code, response.message)
        }
        val contentType = response.header("Content-Type").orEmpty().uppercase()
        val charset = when {
            "UTF" in contentType -> Charsets.UTF_8
            "GBK" in contentType -> GBK
            else -> config.charset
        }
        return String(response.body!!.bytes(), charset)
    }

    private companion object {
        val GBK: Charset = Charset.forName("GBK")
    }
}

/** [body], sent at most once, noting when it began to go out. */
private class OnceBody(private val body: RequestBody) : RequestBody() {

    @Volatile
    var started = false
        private set

    override fun contentType(): MediaType? = body.contentType()

    override fun contentLength(): Long = body.contentLength()

    // OkHttp does not retry a one-shot body once it began to write it.
    override fun isOneShot(): Boolean = true

    override fun writeTo(sink: BufferedSink) {
        started = true
        body.writeTo(sink)
    }
}

/** A response body and the URL it came from, after redirects. */
class Fetched(val url: String, val body: String)

/** A file to upload in the form field [name]. */
class FilePart(val name: String, val fileName: String, val mimeType: String, val bytes: ByteArray)
