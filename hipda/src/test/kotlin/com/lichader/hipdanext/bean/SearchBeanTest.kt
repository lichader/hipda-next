package com.lichader.hipdanext.bean

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** A search's terms: what a new one holds, and how two compare. Nothing stores it. */
class SearchBeanTest {

    private val search = SearchBean("Android", "user_1", "200001", "6", "274", true)

    @Test
    fun aNewSearchIsEmptyInAllForums() {
        val bean = SearchBean()

        assertEquals(listOf("", "", "", "0", "", false), listOf(bean.query, bean.author, bean.uid, bean.forum, bean.searchId, bean.isFulltext))
    }

    @Test
    fun eachTermCounts() {
        assertEquals(SearchBean("Android", "user_1", "200001", "6", "274", true), search)
        for (changed in listOf(
            search.copy(query = "Kotlin"),
            search.copy(author = "user_2"),
            search.copy(uid = "200002"),
            search.copy(forum = "0"),
            search.copy(searchId = "275"),
            search.copy(isFulltext = false),
        )) {
            assertNotEquals(search, changed)
        }
    }
}
