package com.lichader.hipdanext.data.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Downloads from a local server standing in for the release that holds update.json and the APK. */
class UpdateDownloaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val apkBytes = ByteArray(200_000) { (it % 251).toByte() }
    private lateinit var dir: File

    @Before
    fun setUp() {
        server.start()
        dir = folder.newFolder("updates")
    }

    @After
    fun tearDown() = server.shutdown()

    private fun manifest(size: Long = apkBytes.size.toLong(), sha256: String = sha256(apkBytes)) = UpdateManifest(
        channel = "alpha", version = "2-alpha.1360", versionCode = 1360, commit = "abc1234", date = "2026-12-03",
        apk = "hipda-next-alpha.apk", size = size, sha256 = sha256, notes = emptyList(),
    )

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun serve(bytes: ByteArray, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(Buffer().write(bytes)))

    private fun download(manifest: UpdateManifest = manifest(), progress: MutableList<Long> = mutableListOf()): File {
        val downloader = UpdateDownloader(OkHttpClient(), dir) { channel, m -> server.url("/${channel.key}/${m.apk}").toString() }
        return runBlocking { downloader.download(UpdateChannel.ALPHA, manifest) { progress += it } }
    }

    private fun assertFails(reason: UpdateInstallException.Reason, manifest: UpdateManifest = manifest()) {
        try {
            download(manifest)
            fail("expected $reason")
        } catch (e: UpdateInstallException) {
            assertEquals(reason, e.reason)
        }
        assertEquals("a failed download leaves nothing behind", emptyList<String>(), dir.list()!!.toList())
    }

    @Test
    fun theApkIsNextToUpdateJson() {
        assertEquals(
            "https://github.com/lichader/hipda-next/releases/download/alpha/hipda-next-alpha.apk",
            UpdateChannel.ALPHA.apkUrl("hipda-next-alpha.apk"),
        )
        assertEquals(
            "https://github.com/lichader/hipda-next/releases/latest/download/hipda-next-2.apk",
            UpdateChannel.RELEASE.apkUrl("hipda-next-2.apk"),
        )
    }

    @Test
    fun aMatchingApkIsKeptAndItsProgressReported() {
        File(dir, "hipda-next-alpha-old.apk").writeText("an earlier download")
        serve(apkBytes)
        val progress = mutableListOf<Long>()

        val apk = download(progress = progress)

        assertArrayEquals(apkBytes, apk.readBytes())
        assertEquals(listOf("hipda-next-alpha.apk"), dir.list()!!.toList())
        assertEquals(apkBytes.size.toLong(), progress.last())
        assertTrue(progress.zipWithNext().all { (a, b) -> a < b })
        assertEquals("/alpha/hipda-next-alpha.apk", server.takeRequest().path)
    }

    @Test
    fun aMissingApkIsNotFound() {
        serve(ByteArray(0), code = 404)
        assertFails(UpdateInstallException.Reason.NOT_FOUND)
    }

    @Test
    fun aServerErrorIsANetworkProblem() {
        serve(ByteArray(0), code = 502)
        assertFails(UpdateInstallException.Reason.NETWORK)
    }

    @Test
    fun aShorterFileDoesNotMatch() {
        serve(apkBytes.copyOf(1000))
        assertFails(UpdateInstallException.Reason.MISMATCH)
    }

    @Test
    fun aLongerFileIsCutOff() {
        serve(apkBytes + ByteArray(10))
        assertFails(UpdateInstallException.Reason.MISMATCH)
    }

    @Test
    fun anotherChecksumDoesNotMatch() {
        serve(apkBytes)
        assertFails(UpdateInstallException.Reason.MISMATCH, manifest(sha256 = "0".repeat(64)))
    }

    @Test
    fun twoDownloadsAtOnceTakeTurns() {
        // Each starts by emptying the directory, so the second waits for the first to finish; the latest is kept.
        val downloader = UpdateDownloader(OkHttpClient(), dir) { channel, m -> server.url("/${channel.key}/${m.apk}").toString() }
        server.enqueue(MockResponse().setBody(Buffer().write(apkBytes)).throttleBody(64 * 1024, 100, TimeUnit.MILLISECONDS))
        serve(apkBytes)

        val second = runBlocking {
            val started = CompletableDeferred<Unit>()
            val one = async(Dispatchers.Default) { downloader.download(UpdateChannel.ALPHA, manifest()) { started.complete(Unit) } }
            started.await()
            val two = async(Dispatchers.Default) { downloader.download(UpdateChannel.ALPHA, manifest()) }
            one.await()
            two.await()
        }
        assertArrayEquals(apkBytes, second.readBytes())
        assertEquals(2, server.requestCount)
    }
}
