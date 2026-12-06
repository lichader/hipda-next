package com.lichader.hipdanext.bean

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Test
import org.junit.runner.RunWith

/** A search's terms: what a new one holds, its copy, and how two compare. Nothing stores it any more. */
@RunWith(AndroidJUnit4::class)
class SearchBeanTest {

    private fun search() = SearchBean().apply {
        query = "Android"
        author = "user_1"
        uid = "200001"
        forum = "6"
        searchId = "274"
        isFulltext = true
    }

    private fun fields(bean: SearchBean) = listOf(bean.query, bean.author, bean.uid, bean.forum, bean.searchId, bean.isFulltext)

    @Test
    fun aNewSearchIsEmptyInAllForums() {
        val bean = SearchBean()

        assertEquals(listOf("", "", "", "0", "", false), fields(bean))
    }

    @Test
    fun aCopyHasEveryTermAndIsEqual() {
        val bean = search()

        val copy = bean.newCopy()

        assertNotSame(bean, copy)
        assertEquals(listOf("Android", "user_1", "200001", "6", "274", true), fields(copy))
        assertEquals(bean, copy)
        assertEquals(bean.hashCode(), copy.hashCode())
    }

    @Test
    fun theCopyIsItsOwn() {
        val bean = search()
        val copy = bean.newCopy()

        copy.query = "Kotlin"

        assertEquals("Android", bean.query)
        assertNotEquals(bean, copy)
    }

    @Test
    fun eachTermCounts() {
        val changes = listOf<SearchBean.() -> Unit>(
            { query = "Kotlin" },
            { author = "user_2" },
            { uid = "200002" },
            { forum = "0" },
            { searchId = "275" },
            { isFulltext = false },
        )
        for (change in changes) {
            assertNotEquals(search(), search().apply(change))
        }
        assertFalse(search().equals(null))
        assertFalse(search().equals("Android"))
    }

    @Test
    fun theHashIsTheJavaOne() {
        var expected = "Android".hashCode()
        for (term in listOf("user_1", "200001", "6", "274")) expected = 31 * expected + term.hashCode()
        expected = 31 * expected + 1

        assertEquals(expected, search().hashCode())
        assertEquals(31 * (31 * (31 * (31 * (31 * "".hashCode() + 0) + 0) + "0".hashCode()) + 0) + 0, SearchBean().hashCode())
    }
}
