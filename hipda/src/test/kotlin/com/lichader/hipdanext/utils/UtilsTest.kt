package com.lichader.hipdanext.utils

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Point
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.text.SpannableString
import android.view.WindowManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.ui.HiApplication
import net.gotev.cookiestore.InMemoryCookieStore
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** The common helpers: text, numbers, sizes, times, files and the device. The expectations are the Java version's outputs. */
@RunWith(AndroidJUnit4::class)
class UtilsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun nullAndEmptyTextBecomeEmpty() {
        assertEquals("", Utils.nullToText(null))
        assertEquals("", Utils.nullToText(""))
        assertEquals(" ", Utils.nullToText(" "))
        assertEquals("文字", Utils.nullToText("文字"))
        assertEquals("styled", Utils.nullToText(SpannableString("styled")))
    }

    @Test
    fun aWordCountCountsEachNonLatinCharacterTwice() {
        assertEquals(0, Utils.getWordCount(""))
        assertEquals(5, Utils.getWordCount("hello"))
        assertEquals(4, Utils.getWordCount("中文"))
        assertEquals(6, Utils.getWordCount("a中b文"))
        assertEquals(2, Utils.getWordCount("Ā"))
        assertEquals(1, Utils.getWordCount("ÿ"))
        // A character outside the BMP is one match, two stars.
        assertEquals(2, Utils.getWordCount("😀"))
    }

    private fun day(date: Date) = SimpleDateFormat("yyyy-M-d", Locale.US).format(date)

    @Test
    fun aTimeTodayOrYesterdayIsNamedAndThisYearDropsTheYear() {
        val now = Date()
        val today = day(now)
        val yesterday = day(Date(now.time - 24 * 60 * 60 * 1000))
        val year = SimpleDateFormat("yyyy", Locale.US).format(now)

        assertEquals("今天 12:30", Utils.shortyTime("$today 12:30"))
        assertEquals("发表于 昨天 08:01", Utils.shortyTime("发表于 $yesterday 08:01"))
        // A day of this year that neither today's nor yesterday's date is a part of.
        val other = listOf("2-29", "3-30", "4-30", "5-31", "7-31")
            .map { "$year-$it" }
            .first { !it.contains(today) && !it.contains(yesterday) }
        assertEquals(other.removePrefix("$year-") + " 09:00", Utils.shortyTime("$other 09:00"))
        assertEquals("2001-5-6 10:00", Utils.shortyTime("2001-5-6 10:00"))
        assertEquals("", Utils.shortyTime(""))
        assertEquals("", Utils.shortyTime(null as String?))
    }

    private fun at(year: Int, month: Int, day: Int) = date(year, month, day, 12, 0, 0).time

    @Test
    fun onlyAWholeDateIsTodayOrYesterday() {
        // On the 1st, today's 2026-1-1 is the start of 2026-1-12 too.
        val newYear = at(2026, 1, 1)
        assertEquals("1-12 10:00", Utils.shortyTime("2026-1-12 10:00", newYear))
        assertEquals("今天 10:00", Utils.shortyTime("2026-1-1 10:00", newYear))
        assertEquals("今天", Utils.shortyTime("2026-1-1", newYear))
        assertEquals("昨天 23:00", Utils.shortyTime("2025-12-31 23:00", newYear))
        assertEquals("2025-12-3 23:00", Utils.shortyTime("2025-12-3 23:00", newYear))
        assertEquals("发表于 昨天 08:01", Utils.shortyTime("发表于 2026-1-1 08:01", at(2026, 1, 2)))
        assertEquals("1-21 10:00", Utils.shortyTime("2026-1-21 10:00", at(2026, 1, 2)))
        assertEquals("12026-1-1", Utils.shortyTime("12026-1-1", newYear))
    }

    @Test
    fun aDateIsShortenedTheSameWay() {
        val now = Date()
        assertEquals("今天 " + SimpleDateFormat("HH:mm", Locale.US).format(now), Utils.shortyTime(now))
        assertEquals(" - ", Utils.shortyTime(null as Date?))
        assertEquals("2001-5-6 07:08", Utils.shortyTime(date(2001, 5, 6, 7, 8, 9)))
    }

    private fun date(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int): Date =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, minute, second) }.time

    @Test
    fun datesAreFormattedWithLatinDigits() {
        val date = date(2024, 1, 2, 3, 4, 5)
        assertEquals("2024-01-02 03:04:05", Utils.formatDate(date))
        assertEquals("2024-1-2 03:04", Utils.formatDate(date, "yyyy-M-d HH:mm"))
        assertEquals("01-02 03:04", Utils.formatDate(date, "MM-dd HH:mm"))
        assertEquals("20240102-030405", Utils.formatDate(date, "yyyyMMdd-HHmmss"))
    }

    private fun hhmm(minutesFromNow: Int): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(System.currentTimeMillis() + minutesFromNow * 60_000L))

    @Test
    fun aTimeRangeIncludesNowOnlyWhenItSpansNow() {
        assertTrue(Utils.isInTimeRange(hhmm(-2), hhmm(2)))
        assertTrue(Utils.isInTimeRange("00:00", "23:59"))
        assertFalse(Utils.isInTimeRange(hhmm(60), hhmm(120)))
        assertFalse(Utils.isInTimeRange(hhmm(-120), hhmm(-60)))
        // Over midnight: from an hour ago until an hour ago, the next day.
        assertTrue(Utils.isInTimeRange(hhmm(-60), hhmm(-61)))
    }

    @Test
    fun aTimeRangeThatIsNotHoursAndMinutesIncludesNothing() {
        assertFalse(Utils.isInTimeRange("abc", "23:59"))
        assertFalse(Utils.isInTimeRange("10", "23:59"))
        assertFalse(Utils.isInTimeRange("00:00", ""))
    }

    @Test
    fun htmlIsStrippedAndItsSpacesAndObjectsBecomeSpaces() {
        assertEquals("a b c", Utils.fromHtmlAndStrip("a&nbsp;<b>b</b><img src=\"x.png\">c").toString())
        assertEquals("确认删除\n注意", Utils.fromHtmlAndStrip("确认删除<br><b>注意</b>").toString())
        assertEquals("", Utils.fromHtmlAndStrip("").toString())
    }

    @Test
    fun addressesInPlainTextBecomeLinks() {
        assertEquals(
            "see <a href=\"https://a.invalid/x?y=1\">https://a.invalid/x?y=1</a> now",
            Utils.textToHtmlConvertingURLsToLinks("see https://a.invalid/x?y=1 now"),
        )
        assertEquals("<a href=\"http://a.invalid\">http://a.invalid</a>", Utils.textToHtmlConvertingURLsToLinks("http://a.invalid"))
        // The space after a link is part of its match, so a link right after it stays text.
        assertEquals(
            "<a href=\"http://a.invalid\">http://a.invalid</a> http://b.invalid",
            Utils.textToHtmlConvertingURLsToLinks("http://a.invalid http://b.invalid"),
        )
        assertEquals("ftp://a.invalid", Utils.textToHtmlConvertingURLsToLinks("ftp://a.invalid"))
        assertEquals("xhttp://a.invalid", Utils.textToHtmlConvertingURLsToLinks("xhttp://a.invalid"))
        assertEquals("", Utils.textToHtmlConvertingURLsToLinks(null))
    }

    @Test
    fun addressesInAPostAreTagged() {
        assertEquals(
            "visit [url]https://www.example.com/p?a=1[/url] ok",
            Utils.replaceUrlWithTag("visit https://www.example.com/p?a=1 ok"),
        )
        assertEquals("[url]example.com[/url]", Utils.replaceUrlWithTag("example.com"))
        // A top-level domain of more than six letters is not one.
        assertEquals("https://www.example.invalid/p", Utils.replaceUrlWithTag("https://www.example.invalid/p"))
        assertEquals("a.b", Utils.replaceUrlWithTag("a.b"))
        assertEquals("已有 [url]x.com[/url] 标签", Utils.replaceUrlWithTag("已有 [url]x.com[/url] 标签"))
        assertEquals("[b]x.com[/b]", Utils.replaceUrlWithTag("[b]x.com[/b]"))
        assertEquals("", Utils.replaceUrlWithTag(""))
        assertNull(Utils.replaceUrlWithTag(null))
    }

    @Test
    fun sizesAreInKilobytesUpToAMegabyte() {
        assertEquals("0 KB", Utils.toSizeText(0))
        assertEquals("0.5 KB", Utils.toSizeText(512))
        assertEquals("1 KB", Utils.toSizeText(1024))
        assertEquals("1.5 KB", Utils.toSizeText(1536))
        // Halves round to even.
        assertEquals("0.2 KB", Utils.toSizeText(256))
        assertEquals("1.2 KB", Utils.toSizeText(1280))
        assertEquals("1024 KB", Utils.toSizeText(1024 * 1024))
        assertEquals("1 MB", Utils.toSizeText(1024 * 1024 + 1))
        assertEquals("5.3 MB", Utils.toSizeText(5L * 1024 * 1024 + 300 * 1024))
        assertEquals("4768.4 MB", Utils.toSizeText(5_000_000_000L))
        assertEquals("-0 KB", Utils.toSizeText(-1))
    }

    @Test
    fun largeCountsAreInTenThousands() {
        assertEquals("99999", Utils.toCountText("99999"))
        assertEquals("12345", Utils.toCountText("12345"))
        assertEquals("12.3万", Utils.toCountText("123456"))
        assertEquals("10万", Utils.toCountText("100000"))
        assertEquals("10万", Utils.toCountText("100050"))
        assertEquals("123.5万", Utils.toCountText("1234567"))
        assertEquals("100万", Utils.toCountText("1000000"))
        assertEquals("0000001", Utils.toCountText("0000001"))
        assertEquals("12345a7", Utils.toCountText("12345a7"))
        assertEquals("", Utils.toCountText(""))
        // Too large for a Long: shown as it is.
        assertEquals("99999999999999999999", Utils.toCountText("99999999999999999999"))
    }

    @Test
    fun theTextBetweenTwoMarks() {
        assertEquals("12", Utils.getMiddleString("forumdisplay.php?fid=12&page=3", "fid=", "&"))
        assertEquals("12", Utils.getMiddleString("forumdisplay.php?fid=12", "fid=", "&"))
        assertEquals("1", Utils.getMiddleString("a=1&b=2&a=3", "a=", "&"))
        assertEquals("9", Utils.getMiddleString("abcfid=9", "fid=", ""))
        assertEquals("9", Utils.getMiddleString("abcfid=9", "fid=", null))
        assertEquals("x", Utils.getMiddleString("x&y", "", "&"))
        assertEquals("3", Utils.getMiddleString("新帖 (3)", "(", ")"))
        assertEquals("", Utils.getMiddleString("tid=5", "fid=", "&"))
        assertEquals("", Utils.getMiddleString("fid=&x", "fid=", "&"))
        assertEquals("", Utils.getMiddleString("fid=", "fid=", "&"))
        assertEquals("", Utils.getMiddleString("", "fid=", "&"))
    }

    @Test
    fun aNumberThatIsNotAnIntIsZero() {
        assertEquals(12, Utils.parseInt("12"))
        assertEquals(12, Utils.parseInt(" 12 "))
        assertEquals(-5, Utils.parseInt("-5"))
        assertEquals(7, Utils.parseInt("+7"))
        assertEquals(2147483647, Utils.parseInt("2147483647"))
        assertEquals(0, Utils.parseInt("2147483648"))
        assertEquals(0, Utils.parseInt("1.5"))
        assertEquals(0, Utils.parseInt("abc"))
        assertEquals(0, Utils.parseInt(""))
        assertEquals(0, Utils.parseInt(null))
        // Only what String.trim() removes, control characters and spaces, not a no-break space.
        assertEquals(12, Utils.parseInt("\u0001\t12\n"))
        assertEquals(0, Utils.parseInt("12 "))
        assertEquals(0, Utils.parseInt("　12"))
    }

    @Test
    fun theImageSuffixFollowsTheMimeType() {
        assertEquals("gif", Utils.getImageFileSuffix("image/gif"))
        assertEquals("gif", Utils.getImageFileSuffix("IMAGE/GIF"))
        assertEquals("png", Utils.getImageFileSuffix("image/png"))
        assertEquals("png", Utils.getImageFileSuffix("Image/PNG"))
        assertEquals("bmp", Utils.getImageFileSuffix("image/bmp"))
        assertEquals("bmp", Utils.getImageFileSuffix("image/x-ms-bmp"))
        assertEquals("jpg", Utils.getImageFileSuffix("image/jpeg"))
        assertEquals("jpg", Utils.getImageFileSuffix("image/webp"))
        assertEquals("jpg", Utils.getImageFileSuffix(""))
        assertEquals("gif", Utils.getImageFileSuffix("gif png bmp"))
        assertEquals("png", Utils.getImageFileSuffix("png bmp"))
    }

    @Test
    fun anImageFileIsNamedByItsPrefixTimeAndType() {
        assertTrue(Utils.getImageFileName("Hi_IMG", "image/png").matches(Regex("Hi_IMG_\\d{6}_\\d{6}\\.png")))
        assertTrue(Utils.getImageFileName("Hi_Share_", "image/jpeg").matches(Regex("Hi_Share__\\d{6}_\\d{6}\\.jpg")))
    }

    @Test
    fun md5IsLowerCaseHexOfTheUtf8Bytes() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Utils.md5(""))
        assertEquals("66b5132b35419116c9d81242d67d3da3", Utils.md5("hipda"))
        assertEquals("a7bac2239fcdcb3a067903d8077c4a07", Utils.md5("中文"))
        assertEquals("9e107d9d372bb6826bd81d3542a419d6", Utils.md5("The quick brown fox jumps over the lazy dog"))
    }

    @Test
    fun aStackTraceIsWhatPrintStackTracePrints() {
        val error = IllegalStateException("坏了", RuntimeException("原因"))
        val trace = Utils.getStackTrace(error)

        assertTrue(trace, trace.startsWith("java.lang.IllegalStateException: 坏了" + System.lineSeparator() + "\tat "))
        assertTrue(trace, trace.contains("Caused by: java.lang.RuntimeException: 原因"))
    }

    @Test
    fun filesAreCopiedWhole() {
        for (size in listOf(0, 1, 1024, 1025, 5000)) {
            val bytes = ByteArray(size) { (it * 7).toByte() }
            val src = folder.newFile().apply { writeBytes(bytes) }

            val viaFile = folder.newFile()
            Utils.copy(src, viaFile)
            assertTrue("size $size", bytes.contentEquals(viaFile.readBytes()))

            val viaUri = folder.newFile()
            Utils.copy(Uri.fromFile(src), viaUri)
            assertTrue("size $size", bytes.contentEquals(viaUri.readBytes()))
        }
    }

    @Test
    fun aFileIsReadLineByLine() {
        val nl = System.lineSeparator()
        assertEquals("", Utils.readFileContent(folder.newFile().apply { writeText("") }))
        assertEquals("a${nl}b$nl", Utils.readFileContent(folder.newFile().apply { writeText("a\r\nb") }))
        assertEquals("中文$nl$nl", Utils.readFileContent(folder.newFile().apply { writeText("中文\n\n") }))
    }

    @Test
    fun anAssetIsReadLineByLine() {
        val expected = context.assets.open("release-notes.txt").bufferedReader().readLines().joinToString("") { it + "\n" }

        assertEquals(expected, Utils.readFromAssets(context, "release-notes.txt"))
    }

    @Test
    fun aDirectoryIsDeletedWithEverythingInIt() {
        val dir = folder.newFolder()
        File(dir, "a/b").mkdirs()
        File(dir, "a/b/c.txt").writeText("c")
        File(dir, "d.txt").writeText("d")

        assertTrue(Utils.deleteDir(dir))
        assertFalse(dir.exists())
        assertFalse(Utils.deleteDir(null))
        assertFalse(Utils.deleteDir(File(folder.root, "missing")))
    }

    @Test
    fun aDirectoryThatCannotBeListedIsNotDeletedAndDoesNotThrow() {
        val dir = folder.newFolder()
        File(dir, "a.txt").writeText("a")
        assertTrue(dir.setReadable(false))
        try {
            assertFalse(Utils.deleteDir(dir))
            assertTrue(dir.exists())
        } finally {
            dir.setReadable(true)
        }
    }

    @Test
    fun aCrashWithoutAnExceptionIsLoggedToo() {
        val before = Utils.getLogsDir().list().orEmpty().toSet()

        Utils.saveCrashLog(null)

        val log = Utils.getLogsDir().listFiles().orEmpty().single { it.name !in before }
        assertTrue(log.readText().contains("构建号 : "))
        log.delete()
    }

    @Test
    fun theAppsDirectoriesAreUnderItsFiles() {
        val files = context.filesDir
        for ((dir, name) in listOf(Utils.getFontsDir() to "fonts", Utils.getLogsDir() to "logs", Utils.getUploadDir() to "upload")) {
            assertEquals(File(files, name), dir)
            assertTrue(dir.isDirectory)
        }
        assertEquals(File(files, "x/y"), Utils.getFilesSubDir("x/y"))
        assertTrue(File(files, "x/y").isDirectory)
    }

    @Test
    fun cleaningPicturesEmptiesTheAppsPicturesDirectory() {
        val pictures = context.getExternalFilesDir("Pictures")!!
        File(pictures, "a.jpg").writeText("a")
        File(pictures, "b.png").writeText("b")

        Utils.cleanPictures()

        assertTrue(pictures.isDirectory)
        assertEquals(0, pictures.listFiles()!!.size)
    }

    @Test
    fun theDeviceInfoNamesTheDeviceOnce() {
        ShadowBuild.setManufacturer("Google")
        ShadowBuild.setModel("Pixel 9")
        val rest = "内存限制 : " + Utils.toSizeText(Runtime.getRuntime().maxMemory()) + "\n" +
            "系统版本 : " + Build.VERSION.RELEASE + "\n" +
            "客户端版本 : " + HiApplication.getAppVersion() + "\n"
        assertEquals("设备名称 : Google Pixel 9\n$rest", Utils.getDeviceInfo())

        ShadowBuild.setManufacturer("samsung")
        ShadowBuild.setModel("SAMSUNG-SM-G900")
        assertEquals("设备名称 : SAMSUNG-SM-G900\n$rest", Utils.getDeviceInfo())
    }

    @Test
    fun aMissingRingtoneIsNone() {
        assertEquals("无", Utils.getRingtoneTitle(context, null))
        assertEquals("无", Utils.getRingtoneTitle(context, Uri.EMPTY))
    }

    @Test
    @Suppress("DEPRECATION")
    fun theInstallerTellsAGooglePlayInstall() {
        assertFalse(Utils.isFromGooglePlay(context))
        context.packageManager.setInstallerPackageName(context.packageName, "com.android.vending")
        assertTrue(Utils.isFromGooglePlay(context))
        context.packageManager.setInstallerPackageName(context.packageName, "com.example.store")
        assertFalse(Utils.isFromGooglePlay(context))
    }

    @Test
    fun aFinishingOrDestroyedActivityIsDestroyed() {
        assertTrue(Utils.isDestroyed(null))

        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        assertFalse(Utils.isDestroyed(activity))
        activity.finish()
        assertTrue(Utils.isDestroyed(activity))

        val destroyed = Robolectric.buildActivity(Activity::class.java).setup().pause().stop().destroy().get()
        assertTrue(Utils.isDestroyed(destroyed))
        controller.pause().stop().destroy()
    }

    @Test
    fun aCircleBitmapIsTheCentredSquareAndTheOriginalIsRecycled() {
        val wide = Bitmap.createBitmap(100, 60, Bitmap.Config.ARGB_8888)
        val circle = Utils.getCircleBitmap(wide)
        assertEquals(listOf(60, 60, Bitmap.Config.ARGB_8888), listOf(circle.width, circle.height, circle.config))
        assertTrue(wide.isRecycled)

        val tall = Bitmap.createBitmap(40, 90, Bitmap.Config.ARGB_8888)
        val circle2 = Utils.getCircleBitmap(tall)
        assertEquals(listOf(40, 40), listOf(circle2.width, circle2.height))
        assertTrue(tall.isRecycled)
    }

    @Test
    fun bitmapsAreHardwareFromOreo() {
        assertEquals(Bitmap.Config.HARDWARE, Utils.getBitmapConfig())
    }

    @Test
    @Config(sdk = [24])
    fun bitmapsAreArgbBeforeOreo() {
        assertEquals(Bitmap.Config.ARGB_8888, Utils.getBitmapConfig())
    }

    @Test
    fun theScreenSizeIsItsShortAndLongSide() {
        // Both are kept once read, by whichever test read them first.
        for (name in listOf("mScreenWidth", "mScreenHeight")) {
            Utils::class.java.getDeclaredField(name).apply { isAccessible = true }.setInt(null, -1)
        }
        @Suppress("DEPRECATION")
        val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
        val size = Point().also { @Suppress("DEPRECATION") display.getSize(it) }

        assertEquals(minOf(size.x, size.y), Utils.getScreenWidth())
        assertEquals(maxOf(size.x, size.y), Utils.getScreenHeight())
    }

    private fun installDownloadManager() {
        val provider = "com.android.providers.downloads"
        shadowOf(context.packageManager).installPackage(
            PackageInfo().apply { packageName = provider; applicationInfo = ApplicationInfo().apply { packageName = provider } })
    }

    private val okHttp = OkHttpHelper(OkHttpClient(), InMemoryCookieStore("test"))

    @Test
    fun aDownloadWithoutAnAddressOrNameIsRefused() {
        installDownloadManager()
        val manager = shadowOf(context.getSystemService(DownloadManager::class.java))

        Utils.download(context, okHttp, "https://example.invalid/a.zip", "")
        assertEquals("下载信息不完整，无法进行下载", ShadowToast.getTextOfLatestToast())
        ShadowToast.reset()
        Utils.download(context, okHttp, "", "a.zip")
        assertEquals("下载信息不完整，无法进行下载", ShadowToast.getTextOfLatestToast())
        ShadowToast.reset()
        // A forum attachment needs the login cookie.
        Utils.download(context, okHttp, "https://www.4d4y.com/forum/attachment.php?aid=1", "a.zip")
        assertEquals("下载信息不完整，无法进行下载", ShadowToast.getTextOfLatestToast())

        assertEquals(0, manager.requestCount)
    }

    @Test
    fun aDownloadGoesToDownloadsWithTheAppsUserAgent() {
        installDownloadManager()
        val manager = shadowOf(context.getSystemService(DownloadManager::class.java))

        Utils.download(context, okHttp, "https://example.invalid/a.zip", "a.zip")
        Utils.download(context, okHttp, "https://example.invalid/b.apk", "B.APK")

        assertEquals(2, manager.requestCount)
        val zip = shadowOf(manager.getRequest(0))
        assertEquals(Uri.parse("https://example.invalid/a.zip"), zip.uri)
        assertEquals(listOf("User-agent" to "hipda-next"), zip.requestHeaders.map { it.first to it.second })
        assertEquals(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED, zip.notificationVisibility)
        assertEquals(
            Uri.fromFile(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "a.zip")).toString(),
            zip.destination.toString(),
        )
        assertNull(zip.mimeType)
        assertEquals("application/vnd.android.package-archive", shadowOf(manager.getRequest(1)).mimeType?.toString())
    }
}
