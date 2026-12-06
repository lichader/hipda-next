package com.lichader.hipdanext.okhttp

import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The download progress Glide's images report: the bytes read so far, the body's length, and done at the end. */
class ProgressResponseBodyTest {

    private val url = "https://img.example/forum/attachments/a.jpg"
    private val updates = mutableListOf<List<Any?>>()
    private val listener = ProgressListener { url, bytesRead, contentLength, done -> updates += listOf(url, bytesRead, contentLength, done) }

    /** A body of [bytes] that says its length is [length]. */
    private fun body(bytes: ByteArray, length: Long = bytes.size.toLong()) = object : ResponseBody() {
        private val source = Buffer().write(bytes)
        override fun contentType(): MediaType = "image/jpeg".toMediaType()
        override fun contentLength(): Long = length
        override fun source(): BufferedSource = source
    }

    @Test
    fun eachReadReportsTheTotalSoFarAndTheEndReportsDone() {
        val bytes = ByteArray(20_000) { it.toByte() }

        val read = ProgressResponseBody(url, body(bytes), listener).source().readByteArray()

        assertTrue(read.contentEquals(bytes))
        assertEquals(listOf(url, 20_000L, 20_000L, true), updates.last())
        val reads = updates.dropLast(1)
        assertTrue(reads.size > 1)
        reads.forEach { assertEquals(listOf(url, 20_000L, false), listOf(it[0], it[2], it[3])) }
        val totals = reads.map { it[1] as Long }
        assertEquals(totals.sorted(), totals)
        assertEquals(20_000L, totals.last())
    }

    @Test
    fun anEmptyBodyReportsOnlyDone() {
        ProgressResponseBody(url, body(ByteArray(0)), listener).source().readByteArray()

        assertTrue(updates.isNotEmpty())
        updates.forEach { assertEquals(listOf(url, 0L, 0L, true), it) }
    }

    @Test
    fun aLengthOverTwoGigabytesIsReportedWhole() {
        ProgressResponseBody(url, body(ByteArray(3), length = 5_000_000_000L), listener).source().readByteArray()

        assertEquals(listOf(url, 3L, 5_000_000_000L, true), updates.last())
    }

    @Test
    fun theTypeAndLengthAreTheWrappedBodys() {
        val body = ProgressResponseBody(url, body(ByteArray(7)), listener)

        assertEquals("image/jpeg".toMediaType(), body.contentType())
        assertEquals(7L, body.contentLength())
        assertSame(body.source(), body.source())
        assertEquals(emptyList<List<Any?>>(), updates)
    }
}
