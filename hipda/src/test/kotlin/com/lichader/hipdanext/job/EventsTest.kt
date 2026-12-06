package com.lichader.hipdanext.job

import org.junit.Assert.assertEquals
import org.junit.Test

/** The events' fields start empty: zero, or null for text and results. */
class EventsTest {

    @Test
    fun aNewPostEventIsEmpty() {
        val event = PostEvent()

        assertEquals(
            listOf(0, null, null, null, null, 0),
            listOf(event.mStatus, event.mMessage, event.mDetail, event.mSessionId, event.mPostResult, event.mMode),
        )
    }

    @Test
    fun aNewThreadUpdatedEventIsEmpty() {
        val event = ThreadUpdatedEvent()

        assertEquals(
            listOf(0, null, null, null, 0, null, null, 0),
            listOf(event.mStatus, event.mMessage, event.mDetail, event.mSessionId, event.mFid, event.mTid, event.mTitle, event.mReplyCount),
        )
    }
}
