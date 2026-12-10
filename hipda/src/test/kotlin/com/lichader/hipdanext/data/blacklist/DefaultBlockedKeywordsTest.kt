package com.lichader.hipdanext.data.blacklist

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Calendar

@RunWith(AndroidJUnit4::class)
class DefaultBlockedKeywordsTest {

    private val settings = SingletonEntryPoint.get().settings()
    private var time = at(2026, 12, 10, 9)
    private val keywords = DefaultBlockedKeywords(ApplicationProvider.getApplicationContext(), settings).also { it.now = { time } }

    private data class Thread(val tid: String?, val title: String)

    private fun filter(vararg threads: Thread) = keywords.filter(threads.toList(), { it.tid }, { it.title }).map { it.tid }

    @Before
    fun setUp() {
        settings.username = "test_user"
    }

    @Test
    fun keywordsAreTrimmedLatestFirstAndAddedOnceIgnoringCase() {
        assertTrue(keywords.add(" 代购 "))
        assertTrue(keywords.add("iPhone"))
        assertFalse(keywords.add("IPHONE"))
        assertFalse(keywords.add("  "))

        assertEquals(listOf("iPhone", "代购"), keywords.keywords().map { it.word })
    }

    @Test
    fun titlesWithAKeywordAreLeftOutIgnoringCase() {
        keywords.add("iphone")

        assertEquals(listOf("2"), filter(Thread("1", "出 IPhone 15"), Thread("2", "出 iPad")))
    }

    @Test
    fun eachThreadCountsOnceADayForEachOfItsKeywords() {
        keywords.add("代购")
        keywords.add("砍一刀")
        keywords.add("抽奖")

        filter(Thread("1", "代购砍一刀"), Thread("2", "代购"))
        filter(Thread("1", "代购砍一刀"))

        assertEquals(
            listOf(BlockedKeyword("抽奖", 0), BlockedKeyword("砍一刀", 1), BlockedKeyword("代购", 2)),
            keywords.keywords(),
        )
    }

    @Test
    fun theCountsStartAgainTheNextDay() {
        keywords.add("代购")
        filter(Thread("1", "代购"))

        time = at(2026, 12, 11, 0)
        assertEquals(0, keywords.keywords().single().filteredToday)
        filter(Thread("1", "代购"))
        assertEquals(1, keywords.keywords().single().filteredToday)
    }

    @Test
    fun theCountsOutliveTheProcess() {
        keywords.add("代购")
        filter(Thread("1", "代购"))

        val again = DefaultBlockedKeywords(ApplicationProvider.getApplicationContext(), settings).also { it.now = { time } }
        assertEquals(listOf(BlockedKeyword("代购", 1)), again.keywords())
    }

    @Test
    fun aRemovedKeywordNoLongerFilters() {
        keywords.add("代购")
        filter(Thread("1", "代购"))
        keywords.remove("代购")

        assertEquals(emptyList<BlockedKeyword>(), keywords.keywords())
        assertEquals(listOf("1"), filter(Thread("1", "代购")))
        keywords.add("代购")
        assertEquals("its count went with it", 0, keywords.keywords().single().filteredToday)
    }

    @Test
    fun eachAccountHasItsOwnKeywords() {
        keywords.add("代购")

        settings.username = "other_user"
        assertEquals(emptyList<BlockedKeyword>(), keywords.keywords())
        assertEquals(listOf("1"), filter(Thread("1", "代购")))

        settings.username = "Test_User"
        assertEquals(listOf("代购"), keywords.keywords().map { it.word })
    }

    @Test
    fun keywordsAddedWithoutAnAccountGoToTheNextAheadOfItsOwn() {
        keywords.add("砍一刀")
        settings.username = ""
        keywords.add("代购")
        keywords.add("抽奖")
        keywords.add("砍一刀")

        keywords.adoptPending()
        assertEquals("no account takes them", listOf("砍一刀", "抽奖", "代购"), keywords.keywords().map { it.word })
        settings.username = "test_user"
        keywords.adoptPending()

        assertEquals(listOf("抽奖", "代购", "砍一刀"), keywords.keywords().map { it.word })
        settings.username = ""
        assertEquals(emptyList<BlockedKeyword>(), keywords.keywords())
    }

    private fun at(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance().apply { clear(); set(year, month - 1, day, hour, 0) }.timeInMillis
}
