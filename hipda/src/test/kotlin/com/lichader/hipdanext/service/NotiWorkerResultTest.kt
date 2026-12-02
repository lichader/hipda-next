package com.lichader.hipdanext.service

import androidx.work.ListenableWorker.Result
import com.lichader.hipdanext.forum.ForumException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

/** TD-28: a failed background check tells WorkManager whether trying again could help. */
class NotiWorkerResultTest {

    @Test
    fun networkProblemsAndServerErrorsAreRetried() {
        assertEquals(Result.retry(), NotiWorker.resultOf(ForumException.Network(IOException("offline"))))
        assertEquals(Result.retry(), NotiWorker.resultOf(ForumException.Timeout(IOException("slow"))))
        assertEquals(Result.retry(), NotiWorker.resultOf(ForumException.Http(503, "Service Unavailable")))
    }

    @Test
    fun problemsThatWouldRepeatAreFailures() {
        assertEquals(Result.failure(), NotiWorker.resultOf(ForumException.NotLoggedIn()))
        assertEquals(Result.failure(), NotiWorker.resultOf(ForumException.Http(404, "Not Found")))
        assertEquals(Result.failure(), NotiWorker.resultOf(ForumException.Parse("changed page")))
        assertEquals(Result.failure(), NotiWorker.resultOf(IllegalStateException("bug")))
    }
}
