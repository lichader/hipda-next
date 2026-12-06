package com.lichader.hipdanext.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arguments a link opens a screen with: empty to begin with, and which kinds are pages of the main screen. */
class FragmentArgsTest {

    @Test
    fun newArgsAreEmpty() {
        val args = FragmentArgs()

        assertEquals(listOf(0, 0, 0, 0), listOf(args.type, args.fid, args.page, args.floor))
        assertEquals(listOf(null, null, null, null, null), listOf(args.tid, args.postId, args.uid, args.username, args.parentId))
        assertFalse(args.isSkipEnterAnim)
    }

    @Test
    fun theFieldsKeepWhatWasSet() {
        val args = FragmentArgs()
        args.type = FragmentArgs.TYPE_THREAD
        args.fid = 2
        args.tid = "123"
        args.postId = "456"
        args.page = 3
        args.floor = 7
        args.uid = "9"
        args.username = "name"
        args.isSkipEnterAnim = true
        args.parentId = "p"

        assertEquals(listOf(FragmentArgs.TYPE_THREAD, 2, 3, 7), listOf(args.type, args.fid, args.page, args.floor))
        assertEquals(listOf("123", "456", "9", "name", "p"), listOf(args.tid, args.postId, args.uid, args.username, args.parentId))
        assertTrue(args.isSkipEnterAnim)
        args.tid = null
        assertNull(args.tid)
    }

    @Test
    fun theTypeNumbersAreKept() {
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9),
            listOf(
                FragmentArgs.TYPE_FORUM, FragmentArgs.TYPE_THREAD, FragmentArgs.TYPE_USER_INFO, FragmentArgs.TYPE_SMS,
                FragmentArgs.TYPE_THREAD_NOTIFY, FragmentArgs.TYPE_SMS_DETAIL, FragmentArgs.TYPE_SEARCH,
                FragmentArgs.TYPE_FAVORITE, FragmentArgs.TYPE_NEW_THREAD, FragmentArgs.TYPE_NEW_POSTS,
            ),
        )
    }

    @Test
    fun onlyTheMainScreenKindsArePagesOfIt() {
        val pages = (0..9).filter { kind -> FragmentArgs().also { it.type = kind }.isMainScreenPage() }

        assertEquals(
            listOf(
                FragmentArgs.TYPE_SMS, FragmentArgs.TYPE_THREAD_NOTIFY, FragmentArgs.TYPE_SEARCH,
                FragmentArgs.TYPE_FAVORITE, FragmentArgs.TYPE_NEW_POSTS,
            ).sorted(),
            pages,
        )
    }
}
