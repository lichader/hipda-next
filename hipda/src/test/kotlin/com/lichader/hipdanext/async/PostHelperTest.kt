package com.lichader.hipdanext.async

import android.os.SystemClock
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The post modes travel in intents and saved state, and posts are 30 seconds apart. */
class PostHelperTest {

    private var now = 1_000L

    @Before
    fun setUp() {
        PostHelper.clock = { now }
        PostHelper.forgetLastPost()
    }

    @After
    fun tearDown() {
        PostHelper.clock = SystemClock::elapsedRealtime
    }

    @Test
    fun theModesKeepTheirValues() {
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 7),
            listOf(
                PostHelper.MODE_REPLY_THREAD, PostHelper.MODE_REPLY_POST, PostHelper.MODE_QUOTE_POST, PostHelper.MODE_NEW_THREAD,
                PostHelper.MODE_QUICK_REPLY, PostHelper.MODE_EDIT_POST, PostHelper.MODE_QUICK_DELETE, PostHelper.MODE_VOTE_POLL,
            ),
        )
    }

    @Test
    fun theFirstPostNeedsNoWait() {
        // Even right after the phone started, when the monotonic clock is still small.
        now = 0
        assertEquals(0, PostHelper.getWaitTimeToPost())
    }

    @Test
    fun aPostStartsAThirtySecondWait() {
        PostHelper.markPosted()
        assertEquals(30, PostHelper.getWaitTimeToPost())

        now += 10_500
        assertEquals(20, PostHelper.getWaitTimeToPost())

        now += 19_500
        assertEquals(0, PostHelper.getWaitTimeToPost())
    }
}
