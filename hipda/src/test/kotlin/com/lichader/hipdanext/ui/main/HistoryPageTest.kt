package com.lichader.hipdanext.ui.main

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.history.DefaultHistoryRepository
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.HistoryRepository
import com.lichader.hipdanext.di.SingletonEntryPoint
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** 浏览记录's grouping, search and labels, its view model and where it reads the history. */
// Robolectric, for the dates' shorter forms (TextUtils) and the history's database.
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class HistoryPageTest {

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance().apply { set(year, month - 1, day, hour, minute, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis

    private fun entry(tid: String, title: String = "帖子 $tid", author: String = "骑行老张", visitTime: Long = 0) =
        HistoryEntry(tid, 2, "Discovery", title, "100001", author, "2020-1-2", visitTime)

    @Test
    fun theSearchFindsTitlesAndAuthorsWhateverTheCase() {
        val entries = listOf(entry("1", title = "Router 每天重启"), entry("2", author = "小王"), entry("3"))
        assertEquals(listOf("1"), filterHistory(entries, " router ").map { it.tid })
        assertEquals(listOf("2"), filterHistory(entries, "小王").map { it.tid })
        assertEquals("a blank search is no search", entries, filterHistory(entries, "  "))
        assertEquals(emptyList<HistoryEntry>(), filterHistory(entries, "没有的"))
    }

    @Test
    fun entriesGroupByTheDayTheyWereOpened() {
        val now = at(2026, 12, 5, 10)
        val entries = listOf(
            entry("1", visitTime = at(2026, 12, 5, 0)),
            entry("2", visitTime = at(2026, 12, 4, 23, 59)),
            entry("3", visitTime = at(2026, 12, 4, 0)),
            entry("4", visitTime = at(2026, 12, 3, 23, 59)),
            entry("5", visitTime = at(2025, 1, 1, 9)),
        )
        val groups = groupHistory(entries, now)
        assertEquals(listOf(HistoryGroup.Today, HistoryGroup.Yesterday, HistoryGroup.Earlier), groups.keys.toList())
        assertEquals(listOf("1"), groups.getValue(HistoryGroup.Today).map { it.tid })
        assertEquals(listOf("2", "3"), groups.getValue(HistoryGroup.Yesterday).map { it.tid })
        assertEquals(listOf("4", "5"), groups.getValue(HistoryGroup.Earlier).map { it.tid })
        assertEquals("empty groups are left out", listOf(HistoryGroup.Earlier), groupHistory(listOf(entries[4]), now).keys.toList())
    }

    @Test
    fun theVisitShowsItsTimeOrItsDay() {
        assertEquals("看过 08:05", visitLabel(at(2026, 12, 5, 8, 5), HistoryGroup.Today))
        assertEquals("看过 23:59", visitLabel(at(2026, 12, 4, 23, 59), HistoryGroup.Yesterday))
        assertEquals("看过 2024-3-4", visitLabel(at(2024, 3, 4, 8), HistoryGroup.Earlier))
    }

    @Test
    fun theViewModelReadsTheHistoryAgainEachTime() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        try {
            var entries = listOf(entry("1"))
            val viewModel = HistoryViewModel(object : HistoryRepository {
                override suspend fun entries() = entries
            })
            assertNull("nothing until it is read", viewModel.entries.value)
            viewModel.load()
            advanceUntilIdle()
            assertEquals(listOf("1"), viewModel.entries.value?.map { it.tid })
            entries = listOf(entry("2"), entry("1"))
            viewModel.load()
            advanceUntilIdle()
            assertEquals(listOf("2", "1"), viewModel.entries.value?.map { it.tid })
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun theRepositoryReadsTheDevicesHistory() = runTest {
        val dao = SingletonEntryPoint.get().historyDao()
        dao.saveHistoryInBackground("3000001", "2", "第一个", "200001", "作者甲", "2026-12-1 09:00").get()
        Thread.sleep(5) // Visits a moment apart, so their order is certain.
        dao.saveHistoryInBackground("3000002", "", "第二个", "200002", "作者乙", "2026-12-2").get()
        val entries = DefaultHistoryRepository(dao).entries()
        assertEquals(listOf("3000002", "3000001"), entries.map { it.tid })
        val first = entries[1]
        assertEquals(2, first.fid)
        assertEquals("Discovery", first.forum)
        assertEquals("作者甲", first.author)
        assertEquals("200001", first.uid)
        assertEquals("the day only", "2026-12-1", first.postTime)
        assertEquals("a thread without its forum", 0, entries[0].fid)
        assertEquals("", entries[0].forum)
    }
}
