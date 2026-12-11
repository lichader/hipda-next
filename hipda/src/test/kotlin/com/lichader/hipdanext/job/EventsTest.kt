package com.lichader.hipdanext.job

import com.lichader.hipdanext.utils.Constants
import org.junit.Assert.assertEquals
import org.junit.Test

/** A post in progress has no result yet: no message, post, draft or doubt about whether it went. */
class EventsTest {

    @Test
    fun aPostInProgressHasNoResult() {
        val event = PostEvent(1, "session", Constants.STATUS_IN_PROGRESS)

        assertEquals(
            listOf(null, null, false, null, null, null),
            listOf(event.message, event.postResult, event.sessionExpired, event.draft, event.maybeSentId, event.maybeSentCause),
        )
    }
}
