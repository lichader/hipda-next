package com.lichader.hipdanext.ui.main

import com.lichader.hipdanext.forum.lists.ListItem
import org.junit.Assert.assertEquals
import org.junit.Test

/** 收藏与关注's reading of the lists' latest posts, and its search. */
class SavedPageTest {

    @Test
    fun theLatestPosterComesApartFromTheTime() {
        // As the 收藏 and 关注 pages give them: with a space, and run together.
        assertEquals("user_1" to "2026-6-30 09:51", lastPost("user_1 2026-6-30 09:51"))
        assertEquals("user_1" to "2022-12-28 21:00", lastPost("user_12022-12-28 21:00"))
        assertEquals("a name that ends in a digit", "abc2" to "2022-12-28 21:00", lastPost("abc22022-12-28 21:00"))
        assertEquals(null to "2022-12-28 21:00", lastPost("2022-12-28 21:00"))
        assertEquals("anything else is the time", null to "昨天", lastPost("昨天"))
        assertEquals(null to "", lastPost(null))
    }

    @Test
    fun theSearchFindsTitlesForumsAndPostersWhateverTheCase() {
        val items = listOf(
            ListItem(tid = "1", title = "Router 每天重启", time = "user_1 2026-6-30 09:51", forum = "Discovery"),
            ListItem(tid = "2", title = "出显示器", time = "小王2025-11-11 17:11", forum = "Buy & Sell"),
        )
        assertEquals(listOf("1"), filterSaved(items, " router ").map { it.tid })
        assertEquals(listOf("2"), filterSaved(items, "buy").map { it.tid })
        assertEquals(listOf("2"), filterSaved(items, "小王").map { it.tid })
        assertEquals("the time is not searched", emptyList<ListItem>(), filterSaved(items, "2026"))
        assertEquals(items, filterSaved(items, ""))
    }
}
