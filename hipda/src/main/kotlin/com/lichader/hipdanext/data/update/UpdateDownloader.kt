package com.lichader.hipdanext.data.update

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/** Why an update couldn't be downloaded or installed. Each is worth trying again later. */
class UpdateInstallException(val reason: Reason, message: String, cause: Throwable? = null) : Exception(message, cause) {

    enum class Reason {
        /** GitHub couldn't be reached, or answered with an error. */
        NETWORK,

        /** The APK isn't there, for example while a newer build replaces it. */
        NOT_FOUND,

        /** The file isn't the build update.json describes: another size, SHA-256, package or version. */
        MISMATCH,

        /** The APK is signed with another key than the installed app, so Android would refuse it. */
        SIGNER,

        /** Android's installer didn't take the APK. */
        INSTALLER,
    }
}

/**
 * Downloads an update's APK into the app's cache and checks its size and SHA-256 against update.json
 * (docs/update-channels.md). Only the latest download is kept.
 */
@Singleton
class UpdateDownloader internal constructor(
    client: OkHttpClient,
    private val dir: File,
    private val apkUrl: (UpdateChannel, UpdateManifest) -> String,
) {

    @Inject
    constructor(client: OkHttpClient, @ApplicationContext context: Context) :
        this(client, File(context.cacheDir, "updates"), { channel, manifest -> channel.apkUrl(manifest.apk) })

    // GitHub, not the forum: no cookies, and no HTTP cache for a file this size.
    private val client = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).cache(null).build()

    /** Downloads [manifest]'s APK, reporting the bytes received so far, and returns it once it matches [manifest]. */
    suspend fun download(channel: UpdateChannel, manifest: UpdateManifest, onProgress: (Long) -> Unit = {}): File =
        withContext(Dispatchers.IO) {
            dir.listFiles()?.forEach { it.delete() }
            dir.mkdirs()
            val part = File(dir, manifest.apk + ".part")
            val digest = MessageDigest.getInstance("SHA-256")
            try {
                val request = Request.Builder().url(apkUrl(channel, manifest)).build()
                client.newCall(request).execute().use { response ->
                    if (response.code == 404) throw UpdateInstallException(UpdateInstallException.Reason.NOT_FOUND, "HTTP 404")
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    var received = 0L
                    response.body!!.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                received += read
                                if (received > manifest.size) throw mismatch("more than ${manifest.size} bytes")
                                digest.update(buffer, 0, read)
                                output.write(buffer, 0, read)
                                onProgress(received)
                            }
                        }
                    }
                    if (received != manifest.size) throw mismatch("$received bytes, not ${manifest.size}")
                }
                val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                if (sha256 != manifest.sha256) throw mismatch("SHA-256 $sha256, not ${manifest.sha256}")
                File(dir, manifest.apk).also { apk ->
                    if (!part.renameTo(apk)) throw IOException("can't rename $part")
                }
            } catch (e: Throwable) {
                part.delete()
                throw if (e is IOException) UpdateInstallException(UpdateInstallException.Reason.NETWORK, e.message.orEmpty(), e) else e
            }
        }

    private fun mismatch(message: String) = UpdateInstallException(UpdateInstallException.Reason.MISMATCH, message)
}
