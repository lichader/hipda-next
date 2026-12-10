package com.lichader.hipdanext.data.update

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.lichader.hipdanext.data.download.DownloadMismatchException
import com.lichader.hipdanext.data.download.GitHubHttp
import com.lichader.hipdanext.data.download.HttpStatusException
import com.lichader.hipdanext.data.download.downloadVerified
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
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
    constructor(@ApplicationContext context: Context) :
        this(GitHubHttp.client, File(context.cacheDir, "updates"), { channel, manifest -> channel.apkUrl(manifest.apk) })

    // GitHub, not the forum: no cookies, and no HTTP cache for a file this size.
    private val client = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).cache(null).build()

    // One download at a time: each starts by emptying the directory.
    private val lock = Mutex()

    /** Downloads [manifest]'s APK, reporting the bytes received so far, and returns it once it matches [manifest]. */
    suspend fun download(channel: UpdateChannel, manifest: UpdateManifest, onProgress: (Long) -> Unit = {}): File =
        lock.withLock {
            withContext(Dispatchers.IO) {
                dir.listFiles()?.forEach { it.delete() }
                dir.mkdirs()
                val part = File(dir, manifest.apk + ".part")
                try {
                    downloadVerified(client, apkUrl(channel, manifest), part, manifest.size, manifest.sha256, onProgress)
                    File(dir, manifest.apk).also { apk ->
                        if (!part.renameTo(apk)) throw IOException("can't rename $part")
                    }
                } catch (e: Throwable) {
                    part.delete()
                    throw when {
                        e is HttpStatusException && e.code == 404 ->
                            UpdateInstallException(UpdateInstallException.Reason.NOT_FOUND, "HTTP 404")
                        e is DownloadMismatchException -> mismatch(e.message.orEmpty())
                        e is IOException -> UpdateInstallException(UpdateInstallException.Reason.NETWORK, e.message.orEmpty(), e)
                        else -> e
                    }
                }
            }
        }

    private fun mismatch(message: String) = UpdateInstallException(UpdateInstallException.Reason.MISMATCH, message)
}
