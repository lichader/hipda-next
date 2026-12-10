package com.lichader.hipdanext.data.fonts

import com.lichader.hipdanext.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Downloads from a local server standing in for a font project's release on GitHub. */
class FontLibraryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val fontBytes = ByteArray(300_000) { (it % 251).toByte() }
    private lateinit var fontsDir: File
    private lateinit var partDir: File

    @Before
    fun setUp() {
        server.start()
        fontsDir = folder.newFolder("fonts")
        partDir = folder.newFolder("font-downloads")
    }

    @After
    fun tearDown() = server.shutdown()

    private fun font(
        bytes: ByteArray = fontBytes,
        sha256: String = sha256(bytes),
        size: Long = bytes.size.toLong(),
        zipEntry: String? = null,
        fileSize: Long = size,
    ) = LibraryFont(
        name = "测试楷体", style = "楷体", file = "TestKai-Regular.ttf", url = server.url("/download/v1/TestKai-Regular.ttf").toString(),
        size = size, sha256 = sha256, version = "v1", preview = R.drawable.font_preview_lxgw_wenkai_lite, author = "作者",
        license = "SIL OFL 1.1", project = "https://example.invalid/project", zipEntry = zipEntry, fileSize = fileSize,
    )

    /** How many bytes the phone has room for; null for what this disk has. */
    private var room: Long? = null

    private fun library(font: LibraryFont) = FontLibrary(listOf(font), fontsDir, partDir) { room ?: it.usableSpace }

    private fun serve(bytes: ByteArray) = server.enqueue(MockResponse().setBody(Buffer().write(bytes)))

    private fun download(font: LibraryFont = font(), progress: MutableList<Long> = mutableListOf()): File =
        runBlocking { library(font).download(font) { progress += it } }

    /** A download of [font] that fails for [reason], leaving nothing behind. */
    private fun assertFails(reason: FontDownloadException.Reason, font: LibraryFont = font()) {
        try {
            download(font)
            fail("expected $reason")
        } catch (e: FontDownloadException) {
            assertEquals(reason, e.reason)
        }
        assertNothingLeft()
    }

    private fun assertNothingLeft() {
        assertEquals("no font", emptyList<String>(), fontsDir.list()!!.toList())
        assertEquals("no part of one", emptyList<String>(), partDir.list()!!.toList())
    }

    @Test
    fun aMatchingFontMovesIntoTheFontsDirectory() {
        File(partDir, "TestKai-Regular.ttf.download").writeText("what an interrupted download left")
        serve(fontBytes)
        val progress = mutableListOf<Long>()

        val file = download(progress = progress)

        assertEquals(File(fontsDir, "TestKai-Regular.ttf"), file)
        assertArrayEquals(fontBytes, file.readBytes())
        assertEquals(emptyList<String>(), partDir.list()!!.toList())
        assertEquals(fontBytes.size.toLong(), progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> a < b })
        assertEquals(1, server.requestCount)
        assertEquals("/download/v1/TestKai-Regular.ttf", server.takeRequest().path)
    }

    @Test
    fun aFontInAZipIsTakenOutOfIt() {
        val zip = ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { out ->
                out.putNextEntry(ZipEntry("OFL.txt"))
                out.write("SIL Open Font License".toByteArray())
                out.putNextEntry(ZipEntry("TestKai-Regular.ttf"))
                out.write(fontBytes)
            }
        }.toByteArray()
        serve(zip)

        val file = download(font(zip, zipEntry = "TestKai-Regular.ttf", fileSize = fontBytes.size.toLong()))

        assertEquals(listOf("TestKai-Regular.ttf"), fontsDir.list()!!.toList())
        assertArrayEquals(fontBytes, file.readBytes())
        assertEquals(emptyList<String>(), partDir.list()!!.toList())
    }

    @Test
    fun aZipWithoutTheFontDoesNotMatch() {
        val zip = ByteArrayOutputStream().also { bytes ->
            ZipOutputStream(bytes).use { out ->
                out.putNextEntry(ZipEntry("Other.ttf"))
                out.write(fontBytes)
            }
        }.toByteArray()
        serve(zip)
        assertFails(FontDownloadException.Reason.MISMATCH, font(zip, zipEntry = "TestKai-Regular.ttf"))
    }

    @Test
    fun aReleaseDownloadIsRedirectedToItsFile() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/release-assets/123"))
        serve(fontBytes)

        assertArrayEquals(fontBytes, download().readBytes())
        assertEquals(2, server.requestCount)
        assertEquals("/download/v1/TestKai-Regular.ttf", server.takeRequest().path)
        assertEquals("/release-assets/123", server.takeRequest().path)
    }

    @Test
    fun anotherChecksumLeavesNothingAndIsNotTriedAgain() {
        serve(fontBytes)
        assertFails(FontDownloadException.Reason.MISMATCH, font(sha256 = "0".repeat(64)))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aShorterOrLongerFileDoesNotMatch() {
        serve(fontBytes.copyOf(1000))
        assertFails(FontDownloadException.Reason.MISMATCH)
        serve(fontBytes + ByteArray(10))
        assertFails(FontDownloadException.Reason.MISMATCH)
    }

    @Test
    fun aConnectionThatBreaksOffLeavesNothingAndIsNotTriedAgain() {
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        assertFails(FontDownloadException.Reason.NETWORK)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aConnectionTheServerClosedMeanwhileIsNotTriedAgain() {
        val font = font()
        val library = library(font)
        // The server closes the first download's connection once it is done, while the client keeps it for the next.
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).setSocketPolicy(SocketPolicy.DISCONNECT_AT_END))
        serve(fontBytes)
        runBlocking { library.download(font) }
        File(fontsDir, font.file).delete()

        // OkHttp would send the request again on a new connection, unasked; the user taps 重试 instead.
        try {
            runBlocking { library.download(font) }
            fail("expected a network failure")
        } catch (e: FontDownloadException) {
            assertEquals(FontDownloadException.Reason.NETWORK, e.reason)
        }
        assertNothingLeft()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun anErrorFromTheServerIsANetworkFailure() {
        server.enqueue(MockResponse().setResponseCode(404))
        assertFails(FontDownloadException.Reason.NETWORK)
    }

    @Test
    fun aFontThePhoneHasNoRoomForIsNotDownloaded() {
        room = fontBytes.size - 1L
        assertFails(FontDownloadException.Reason.NO_SPACE)
        // A ZIP needs room for the font taken out of it as well.
        room = fontBytes.size * 2 - 1L
        assertFails(FontDownloadException.Reason.NO_SPACE, font(zipEntry = "TestKai-Regular.ttf", fileSize = fontBytes.size.toLong()))
        assertEquals(0, server.requestCount)

        room = fontBytes.size.toLong()
        serve(fontBytes)
        assertArrayEquals(fontBytes, download().readBytes())
    }

    @Test
    fun cancellingStopsTheRequestAndLeavesNothing() {
        // A slow network: a part of the file every 3 seconds.
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).throttleBody(16 * 1024, 3, TimeUnit.SECONDS))
        val font = font()
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val download = launch(Dispatchers.Default) { library(font).download(font) { started.complete(Unit) } }
            started.await()
            // Sooner than the next part arrives: the request stops, not only the reading after it.
            withTimeout(2_000) { download.cancelAndJoin() }
        }
        assertNothingLeft()
        assertEquals(1, server.requestCount)
    }

    @Test
    fun twoDownloadsAtOnceTakeTurnsAndBothArrive() {
        // 字体库 and an imported settings file's font share the part directory: the second waits for the first.
        val first = font()
        val second = first.copy(name = "测试宋体", file = "TestSong-Regular.ttf")
        val library = FontLibrary(listOf(first, second), fontsDir, partDir)
        server.enqueue(MockResponse().setBody(Buffer().write(fontBytes)).throttleBody(64 * 1024, 100, TimeUnit.MILLISECONDS))
        serve(fontBytes)

        runBlocking {
            val started = CompletableDeferred<Unit>()
            val one = async(Dispatchers.Default) { library.download(first) { started.complete(Unit) } }
            started.await()
            val two = async(Dispatchers.Default) { library.download(second) }
            assertArrayEquals(fontBytes, one.await().readBytes())
            assertArrayEquals(fontBytes, two.await().readBytes())
        }
        assertEquals(listOf("TestKai-Regular.ttf", "TestSong-Regular.ttf"), fontsDir.list()!!.sorted())
        assertEquals("no part of one", emptyList<String>(), partDir.list()!!.toList())
    }

    @Test
    fun aFontThatCannotBeSavedIsNoNetworkFailure() {
        serve(fontBytes)
        val font = font()
        // The fonts directory is gone, so the downloaded font can't move into it.
        val library = FontLibrary(listOf(font), File(fontsDir, "gone"), partDir)
        try {
            runBlocking { library.download(font) }
            fail("expected a storage failure")
        } catch (e: FontDownloadException) {
            assertEquals(FontDownloadException.Reason.STORAGE, e.reason)
        }
        assertEquals("no part of one", emptyList<String>(), partDir.list()!!.toList())
    }

    @Test
    fun theFontsOnThePhoneAreListedAndDeleted() {
        File(fontsDir, "b.ttf").writeText("b")
        File(fontsDir, "a.otf").writeText("a")
        val library = library(font())

        assertEquals(listOf("a.otf", "b.ttf"), library.installed().map { it.name })
        assertTrue(library.delete("a.otf"))
        assertEquals(listOf("b.ttf"), library.installed().map { it.name })
    }

    private companion object {
        fun sha256(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
