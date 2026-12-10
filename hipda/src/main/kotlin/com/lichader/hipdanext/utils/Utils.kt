package com.lichader.hipdanext.utils

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.TextUtils
import android.view.WindowManager
import androidx.annotation.WorkerThread
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.core.text.isDigitsOnly
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.cache.DiskCache
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.ui.HiApplication
import okhttp3.OkHttpClient
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FileReader
import java.io.FileWriter
import java.io.FilenameFilter
import java.io.IOException
import java.io.InputStreamReader
import java.io.PrintWriter
import java.io.StringWriter
import java.io.UnsupportedEncodingException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Common utils
 */
object Utils {

    private var mScreenWidth = -1
    private var mScreenHeight = -1

    private var THIS_YEAR: String? = null
    private var TODAY: String? = null
    private var YESTERDAY: String? = null
    private var UPDATE_TIME: Long = 0

    const val URL_REGEX = "[(http(s)?):\\/\\/(www\\.)?a-zA-Z0-9@:%._\\+~#=]{2,256}\\.[a-z]{2,6}\\b([-a-zA-Z0-9@:%_\\+.~#?&//=]*)"
    const val REPLACE_URL_REGEX = "(" + URL_REGEX + ")"

    private const val SHARE_DIR = "share"

    @JvmStatic
    fun nullToText(text: CharSequence?): String {
        if (TextUtils.isEmpty(text)) {
            return ""
        }
        return text.toString()
    }

    @JvmStatic
    fun getWordCount(s: String?): Int {
        return s!!.replace(Regex("[^\\x00-\\xff]"), "**").length
    }

    @JvmStatic
    fun shortyTime(time: String?): String {
        if (time.isNullOrEmpty())
            return ""

        if (System.currentTimeMillis() - UPDATE_TIME > 10 * 60 * 1000 || THIS_YEAR == null) {
            val dayFormatter = SimpleDateFormat("yyyy-M-d", Locale.US)
            val yearFormatter = SimpleDateFormat("yyyy", Locale.US)
            val now = Date()
            THIS_YEAR = yearFormatter.format(now) + "-"
            TODAY = dayFormatter.format(now)
            YESTERDAY = dayFormatter.format(Date(now.time - 24 * 60 * 60 * 1000))
            UPDATE_TIME = System.currentTimeMillis()
        }

        val today = TODAY!!
        val yesterday = YESTERDAY!!
        val thisYear = THIS_YEAR!!
        return if (time.contains(today)) {
            time.replace(today, "今天")
        } else if (time.contains(yesterday)) {
            time.replace(yesterday, "昨天")
        } else if (time.contains(thisYear)) {
            time.replace(thisYear, "")
        } else {
            time
        }
    }

    @JvmStatic
    fun shortyTime(date: Date?): String {
        if (date == null)
            return " - "
        return shortyTime(formatDate(date, "yyyy-M-d HH:mm"))
    }

    @JvmStatic
    fun fromHtmlAndStrip(s: String?): CharSequence {
        return HtmlCompat.fromHtml(s).toString().replace(' ', ' ').replace('￼', ' ')
    }

    @JvmStatic
    @Throws(IOException::class)
    fun copy(src: File, dst: File) {
        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { out ->
                val buf = ByteArray(1024)
                var len: Int
                while (input.read(buf).also { len = it } > 0) {
                    out.write(buf, 0, len)
                }
            }
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun copy(src: Uri, dst: File) {
        val res = HiApplication.getAppContext().contentResolver
        res.openInputStream(src).use { input ->
            FileOutputStream(dst).use { out ->
                val buf = ByteArray(1024)
                var len: Int
                while (input!!.read(buf).also { len = it } > 0) {
                    out.write(buf, 0, len)
                }
            }
        }
    }

    @JvmStatic
    fun getImageFileName(prefix: String, mime: String): String {

        val formatter = SimpleDateFormat("yyMMdd_HHmmss", Locale.US)
        val filename = prefix + "_" + formatter.format(Date())

        val suffix = getImageFileSuffix(mime)
        return "$filename.$suffix"
    }

    @JvmStatic
    fun getImageFileSuffix(mime: String): String {
        var suffix = "jpg"
        if (mime.lowercase().contains("gif")) {
            suffix = "gif"
        } else if (mime.lowercase().contains("png")) {
            suffix = "png"
        } else if (mime.lowercase().contains("bmp")) {
            suffix = "bmp"
        }
        return suffix
    }

    @JvmStatic
    fun formatDate(date: Date): String {
        return formatDate(date, "yyyy-MM-dd HH:mm:ss")
    }

    @JvmStatic
    fun formatDate(date: Date, format: String): String {
        val formatter = SimpleDateFormat(format, Locale.US)
        return formatter.format(date)
    }

    @JvmStatic
    fun isInTimeRange(begin: String?, end: String?): Boolean {
        try {
            //format hh:mm
            val bPieces = begin!!.split(":")
            val bHour = bPieces[0].toInt()
            val bMinute = bPieces[1].toInt()

            val ePieces = end!!.split(":")
            val eHour = ePieces[0].toInt()
            val eMinute = ePieces[1].toInt()


            val now = Calendar.getInstance()
            val beginCal = Calendar.getInstance()
            val endCal = Calendar.getInstance()

            beginCal.set(Calendar.HOUR_OF_DAY, bHour)
            beginCal.set(Calendar.MINUTE, bMinute)
            beginCal.set(Calendar.SECOND, 0)
            beginCal.set(Calendar.MILLISECOND, 0)

            endCal.set(Calendar.HOUR_OF_DAY, eHour)
            endCal.set(Calendar.MINUTE, eMinute)
            endCal.set(Calendar.SECOND, 59)
            endCal.set(Calendar.MILLISECOND, 999)

            if (endCal.before(beginCal)) {
                endCal.add(Calendar.DATE, 1)
            }
            if (beginCal.after(now)) {
                beginCal.add(Calendar.DATE, -1)
                endCal.add(Calendar.DATE, -1)
            }

            return now.timeInMillis >= beginCal.timeInMillis && now.timeInMillis <= endCal.timeInMillis
        } catch (e: Exception) {
            Logger.e(e)
            return false
        }
    }

    @JvmStatic
    fun textToHtmlConvertingURLsToLinks(text: String?): String {
        return nullToText(text).replace(
            Regex("(\\A|\\s)((http|https):\\S+)(\\s|\\z)"),
            "\$1<a href=\"\$2\">\$2</a>\$4",
        )
    }

    @JvmStatic
    @Suppress("DEPRECATION")
    fun getScreenWidth(): Int {
        if (mScreenWidth <= 0) {
            val wm = HiApplication.getAppContext().getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val display = wm.defaultDisplay
            val size = Point()
            display.getSize(size)
            mScreenWidth = Math.min(size.x, size.y)
            mScreenHeight = Math.max(size.x, size.y)
        }
        return mScreenWidth
    }

    @JvmStatic
    @Suppress("DEPRECATION")
    fun getScreenHeight(): Int {
        if (mScreenHeight <= 0) {
            val wm = HiApplication.getAppContext().getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val display = wm.defaultDisplay
            val size = Point()
            display.getSize(size)
            mScreenWidth = Math.min(size.x, size.y)
            mScreenHeight = Math.max(size.x, size.y)
        }
        return mScreenHeight
    }

    /**
     * Where copies of images being shared go: the only cache directory the file provider shares
     * (provider_paths.xml, TD-04). Null if external storage is unavailable.
     */
    @JvmStatic
    fun getShareDir(): File? {
        val cache = HiApplication.getAppContext().externalCacheDir
            ?: return null
        val share = File(cache, SHARE_DIR)
        if (!share.exists())
            share.mkdirs()
        return share
    }

    /**
     * Deletes shared copies more than a day old. The app that received one may read it long after the
     * viewer closed, so newer copies stay (TD-39).
     */
    @JvmStatic
    fun cleanShareTempFiles() {
        val destFile = getShareDir()
        if (destFile != null && destFile.exists() && destFile.isDirectory && destFile.canWrite()) {
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000
            val files = destFile.listFiles(FilenameFilter { _, filename -> filename.startsWith(Constants.FILE_SHARE_PREFIX) })
            if (files != null) {
                for (f in files) {
                    if (f.lastModified() < cutoff)
                        f.delete()
                }
            }
        }
    }

    /**
     * Deletes what uploads left in the upload directory more than a day ago. An upload in progress
     * made its files moments ago, so they stay (TD-17).
     */
    @JvmStatic
    fun cleanTempUploadFiles() {
        try {
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000
            for (f in getUploadDir().listFiles()!!) {
                if (f.lastModified() < cutoff)
                    deleteDir(f)
            }
        } catch (ignored: Exception) {
        }
    }

    @JvmStatic
    fun cleanPictures() {
        try {
            val destFile = HiApplication.getAppContext().getExternalFilesDir("Pictures")
            if (destFile != null && destFile.exists() && destFile.isDirectory) {
                for (f in destFile.listFiles()!!) {
                    f.delete()
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

    @JvmStatic
    fun deleteDir(file: File?): Boolean {
        if (file != null) {
            if (file.isDirectory) {
                val children = file.list()!!
                for (aChildren in children) {
                    val success = deleteDir(File(file, aChildren))
                    if (!success) {
                        return false
                    }
                }
            }
            return file.delete()
        }
        return false
    }

    /**
     * Empties `client`'s HTTP cache through the cache itself, which stays usable; deleting its
     * directory under the open cache left the client with entries whose files were gone (TD-39).
     */
    @JvmStatic
    @Throws(IOException::class)
    fun clearOkhttpCache(client: OkHttpClient) {
        val cache = client.cache
        cache?.evictAll()
    }

    /**
     * Empties Glide's disk cache through Glide, and deletes what else is in the external cache, except Glide's folder,
     * which Glide keeps using, and the shared copies, which another app may still be reading.
     */
    @JvmStatic
    @WorkerThread
    fun clearExternalCache() {
        try {
            Glide.get(HiApplication.getAppContext()).clearDiskCache()
            ImageContainer.clear()
            HiApplication.getAppContext().externalCacheDir?.listFiles()?.forEach {
                if (it.name != DiskCache.Factory.DEFAULT_DISK_CACHE_DIR && it.name != SHARE_DIR) it.deleteRecursively()
            }
        } catch (ignored: Exception) {
        }
    }

    @JvmStatic
    fun isFromGooglePlay(context: Context): Boolean {
        try {
            @Suppress("DEPRECATION")
            val installer = context.packageManager
                .getInstallerPackageName(context.packageName)
            return "com.android.vending" == installer
        } catch (ignored: Throwable) {
        }
        return false
    }


    @JvmStatic
    fun toSizeText(fileSize: Long): String {
        val df = DecimalFormat("#.#")
        if (fileSize > 1024 * 1024) {
            return df.format(fileSize * 1.0 / 1024 / 1024) + " MB"
        }
        return df.format(fileSize * 1.0 / 1024) + " KB"
    }

    @JvmStatic
    fun toCountText(countText: String): String {
        if (countText.length > 5 &&
            countText.isDigitsOnly()
        ) {
            val count = countText.toLong()
            if (count > 99999) {
                val df = DecimalFormat("#.#")
                return df.format(count * 1.0 / 10000) + "万"
            }
        }
        return countText
    }

    @JvmStatic
    fun replaceUrlWithTag(content: String?): String? {
        if (!content.isNullOrEmpty() && !content.contains("[/")) {
            return content.replace(Regex(REPLACE_URL_REGEX), "[url]\$1[/url]")
        }
        return content
    }

    @JvmStatic
    fun getMiddleString(source: String, start: String, end: String?): String {
        var startIdx = source.indexOf(start)
        if (startIdx == -1)
            return ""
        startIdx += start.length
        var endIdx: Int
        if (end.isNullOrEmpty()) {
            endIdx = source.length
        } else {
            endIdx = source.indexOf(end, startIdx)
            if (endIdx == -1) {
                endIdx = source.length
            }
        }

        if (endIdx == -1 || endIdx <= startIdx) {
            return ""
        }
        return source.substring(startIdx, endIdx)
    }

    @Suppress("TrimLambda")
    @JvmStatic
    fun parseInt(s: String?): Int {
        return try {
            // As Java's String.trim(): control characters and spaces only. Kotlin's trim() would also take
            // no-break and other Unicode spaces, so "12 " would read as 12 instead of 0.
            s!!.trim { it <= ' ' }.toInt()
        } catch (e: Exception) {
            0
        }
    }

    @JvmStatic
    fun download(ctx: Context, okHttpHelper: OkHttpHelper, url: String?, filename: String?) {
        // Only the forum itself gets the login cookie (TD-01).
        val forumUrl = HiUtils.isForumUrl(url)
        val authCookie = if (forumUrl) okHttpHelper.getAuthCookie(url!!) else null

        if (url.isNullOrEmpty() || filename.isNullOrEmpty() ||
            (forumUrl && authCookie.isNullOrEmpty())
        ) {
            UIUtils.toast("下载信息不完整，无法进行下载")
            return
        }

        if (UIUtils.askForStoragePermission(ctx)) {
            return
        }

        if (DownloadManagerResolver.resolve(ctx)) {
            val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(url.toUri())
            req.addRequestHeader("User-agent", HiUtils.getUserAgent())
            if (forumUrl) {
                req.addRequestHeader("Cookie", "cdb_auth=$authCookie")
            }
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
            if (filename.lowercase().endsWith(".apk"))
                req.setMimeType("application/vnd.android.package-archive")
            dm.enqueue(req)
        }
    }

    @JvmStatic
    @Throws(IOException::class)
    fun readFromAssets(context: Context, filename: String): String {
        val reader = BufferedReader(InputStreamReader(context.assets.open(filename)))

        val sb = StringBuilder()
        var line = reader.readLine()
        while (line != null) {
            sb.append(line).append("\n")
            line = reader.readLine()
        }
        reader.close()
        return sb.toString()
    }

    @JvmStatic
    @Throws(IOException::class)
    fun readFileContent(file: File): String {
        BufferedReader(FileReader(file)).use { reader ->
            val sb = StringBuilder()
            var line = reader.readLine()
            while (line != null) {
                sb.append(line).append(System.lineSeparator())
                line = reader.readLine()
            }
            return sb.toString()
        }
    }

    @JvmStatic
    fun getDeviceInfo(): String {
        val sb = StringBuilder()
        sb.append("设备名称 : ")
        val manufacturer = Build.MANUFACTURER
        val model = Build.MODEL
        if (model.lowercase().startsWith(manufacturer.lowercase())) {
            sb.append(model)
        } else {
            sb.append(manufacturer).append(" ").append(model)
        }
        sb.append("\n")
        sb.append("内存限制 : ").append(toSizeText(Runtime.getRuntime().maxMemory())).append("\n")
        sb.append("系统版本 : ").append(Build.VERSION.RELEASE).append("\n")
        sb.append("客户端版本 : ").append(HiApplication.getAppVersion()).append("\n")
        return sb.toString()
    }

    @JvmStatic
    fun getRingtoneTitle(context: Context, uri: Uri?): String {
        try {
            if (uri == null || TextUtils.isEmpty(uri.toString())) {
                return "无"
            }
            val ringtone = RingtoneManager.getRingtone(context, uri)
            return ringtone.getTitle(context)
        } catch (e: Exception) {
            return "-"
        }
    }

    @JvmStatic
    @Throws(UnsupportedEncodingException::class, NoSuchAlgorithmException::class)
    fun md5(content: String): String {
        val hash: ByteArray = MessageDigest.getInstance("MD5").digest(content.toByteArray(Charsets.UTF_8))

        val hex = StringBuilder(hash.size * 2)
        for (b in hash) {
            if ((b.toInt() and 0xFF) < 0x10) {
                hex.append("0")
            }
            hex.append(Integer.toHexString(b.toInt() and 0xFF))
        }
        return hex.toString()
    }

    @JvmStatic
    fun isDestroyed(activity: Activity?): Boolean {
        if (activity == null)
            return true
        return activity.isDestroyed || activity.isFinishing
    }

    @JvmStatic
    fun getCircleBitmap(bitmap: Bitmap): Bitmap {
        val output: Bitmap
        val srcRect: Rect
        val dstRect: Rect
        val r: Float
        val width = bitmap.width
        val height = bitmap.height

        if (width > height) {
            output = createBitmap(height, height)
            val left = (width - height) / 2
            val right = left + height
            srcRect = Rect(left, 0, right, height)
            dstRect = Rect(0, 0, height, height)
            r = (height / 2).toFloat()
        } else {
            output = createBitmap(width, width)
            val top = (height - width) / 2
            val bottom = top + width
            srcRect = Rect(0, top, width, bottom)
            dstRect = Rect(0, 0, width, width)
            r = (width / 2).toFloat()
        }

        val canvas = Canvas(output)

        val color = 0xff424242.toInt()
        val paint = Paint()

        paint.isAntiAlias = true
        canvas.drawARGB(0, 0, 0, 0)
        paint.color = color
        canvas.drawCircle(r, r, r, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint)

        bitmap.recycle()

        return output
    }

    @JvmStatic
    fun getBitmapConfig(): Bitmap.Config {
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            Bitmap.Config.ARGB_8888
        } else {
            Bitmap.Config.HARDWARE
        }
    }

    @JvmStatic
    fun getStackTrace(e: Throwable): String {
        val sw = StringWriter()
        val pw = PrintWriter(sw)
        e.printStackTrace(pw)
        return sw.toString()
    }

    @JvmStatic
    fun getFilesSubDir(subDir: String): File {
        val filesDir = HiApplication.getAppContext().filesDir
        val subCacheDir = File(filesDir, subDir)
        if (!subCacheDir.exists()) {
            subCacheDir.mkdirs()
        }
        return subCacheDir
    }

    @JvmStatic
    fun getFontsDir(): File {
        return getFilesSubDir("fonts")
    }

    @JvmStatic
    fun getLogsDir(): File {
        return getFilesSubDir("logs")
    }

    @JvmStatic
    fun getUploadDir(): File {
        return getFilesSubDir("upload")
    }

    @JvmStatic
    fun saveCrashLog(t: Throwable?) {
        try {
            val dateTime = formatDate(Date(), "yyyyMMdd-HHmmss")
            val logFile = File(getLogsDir(), "crash-$dateTime.log")
            val writer = FileWriter(logFile)
            // CrashReport.parse reads these header lines back to fill in the crash form (docs/feedback.md).
            writer.write(
                getDeviceInfo() +
                    "构建号 : " + BuildConfig.VERSION_CODE + "\n" +
                    "渠道 : " + BuildConfig.CHANNEL + "\n" +
                    System.lineSeparator() + getStackTrace(t!!),
            )
            writer.close()
        } catch (e: Exception) {
            Logger.e(e)
        }
    }

}
