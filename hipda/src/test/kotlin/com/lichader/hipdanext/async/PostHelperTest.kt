package com.lichader.hipdanext.async

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The post modes travel in intents and saved state, and posts are 30 seconds apart. */
class PostHelperTest {

    private val lastPostTime = PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }

    @Before
    fun setUp() = lastPostTime.setLong(null, 0)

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
        assertEquals(0, PostHelper.getWaitTimeToPost())
    }

    @Test
    fun aPostStartsAThirtySecondWait() {
        PostHelper.markPosted()
        assertTrue(PostHelper.getWaitTimeToPost() in 29..30)

        lastPostTime.setLong(null, System.currentTimeMillis() - 10_500)
        assertTrue(PostHelper.getWaitTimeToPost() in 19..20)

        lastPostTime.setLong(null, System.currentTimeMillis() - 30_000)
        assertEquals(0, PostHelper.getWaitTimeToPost())
    }
}
