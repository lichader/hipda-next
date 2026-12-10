package com.lichader.hipdanext.data.fonts

import android.content.Context
import android.os.Build
import android.os.storage.StorageManager
import com.lichader.hipdanext.data.download.DownloadMismatchException
import com.lichader.hipdanext.data.download.GitHubHttp
import com.lichader.hipdanext.data.download.downloadVerified
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

/** Why a library font wasn't downloaded. */
class FontDownloadException(val reason: Reason, message: String, cause: Throwable? = null) : Exception(message, cause) {

    enum class Reason {
        /** GitHub couldn't be reached, answered with an error, or the connection broke off. */
        NETWORK,

        /** The file isn't the one the catalogue pins: another size or SHA-256. */
        MISMATCH,

        /** The phone hasn't room for it. */
        NO_SPACE,

        /** It downloaded, but couldn't be saved among the fonts. */
        STORAGE,
    }
}

/**
 * The fonts on the phone, imported or downloaded, in [fontsDir], and downloading the [catalogue]'s with [client]. A
 * download is written in [partDir] and moves into [fontsDir] only once its size and SHA-256 match, so the fonts
 * directory never holds part of one. [room] tells how many bytes a directory has room for.
 */
@Singleton
class FontLibrary internal constructor(
    val catalogue: List<LibraryFont>,
    private val fontsDir: File,
    private val partDir: File,
    private val client: OkHttpClient = GitHubHttp.client,
    private val room: (File) -> Long = { it.usableSpace },
) {

    @Inject
    constructor(@ApplicationContext context: Context) :
        this(FontCatalogue.fonts, Utils.getFontsDir(), File(context.cacheDir, "font-downloads"), room = { roomIn(context, it) })

    // One download at a time, as 字体库 and an imported settings file's font share [partDir].
    private val lock = Mutex()

    /** The font files on the phone. */
    fun installed(): List<File> = fontsDir.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }

    /** Deletes the font file named [name]; returns whether it is gone. */
    fun delete(name: String): Boolean = File(fontsDir, name).let { it.delete() || !it.exists() }

    /**
     * Downloads [font], reporting the bytes received so far, and returns its file in the fonts directory once it
     * matches the catalogue. A second download waits for the one under way. Cancelling stops the request. Nothing is
     * retried.
     */
    suspend fun download(font: LibraryFont, onProgress: (Long) -> Unit = {}): File = lock.withLock {
        withContext(Dispatchers.IO) {
            partDir.mkdirs()
            clearParts()
            val download = File(partDir, font.file + ".download")
            try {
                val needed = font.size + if (font.zipEntry != null) font.fileSize else 0
                if (room(partDir) < needed) {
                    throw FontDownloadException(FontDownloadException.Reason.NO_SPACE, "needs $needed bytes")
                }
                downloadVerified(client, font.url, download, font.size, font.sha256, onProgress)
                val file = if (font.zipEntry == null) download else unzip(download, font.zipEntry, File(partDir, font.file))
                File(fontsDir, font.file).also {
                    if (!file.renameTo(it)) throw FontDownloadException(FontDownloadException.Reason.STORAGE, "can't move $file to $it")
                }
            } catch (e: DownloadMismatchException) {
                throw mismatch(e.message.orEmpty())
            } catch (e: IOException) {
                // A cancelled download's call fails as it is cancelled: that is no failure to report.
                ensureActive()
                val reason = if (e.message.orEmpty().contains("ENOSPC")) {
                    FontDownloadException.Reason.NO_SPACE
                } else {
                    FontDownloadException.Reason.NETWORK
                }
                throw FontDownloadException(reason, e.message.orEmpty(), e)
            } finally {
                clearParts()
            }
        }
    }

    /** Takes [entry] out of the ZIP [zip], checked already, into [destination]. */
    private fun unzip(zip: File, entry: String, destination: File): File {
        ZipFile(zip).use { archive ->
            val found = archive.getEntry(entry) ?: throw mismatch("no $entry in the ZIP")
            archive.getInputStream(found).use { input -> destination.outputStream().use { input.copyTo(it) } }
        }
        return destination
    }

    private fun clearParts() {
        partDir.listFiles()?.forEach { it.delete() }
    }

    private fun mismatch(message: String) = FontDownloadException(FontDownloadException.Reason.MISMATCH, message)
}

/** The bytes [dir] has room for, counting from Android 8 the cached files Android would clear to make room. */
private fun roomIn(context: Context, dir: File): Long {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return dir.usableSpace
    return try {
        val storage = context.getSystemService(StorageManager::class.java)
        storage.getAllocatableBytes(storage.getUuidForPath(dir))
    } catch (e: IOException) {
        dir.usableSpace
    }
}
