package com.lichader.hipdanext.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What 浏览记录 and 恢复输入内容 read back of what was saved, including rows with columns left empty. */
@RunWith(AndroidJUnit4::class)
class DaoRoundTripTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val historyHelper = HistoryDBHelper(context)
    private val history = HistoryDao(historyHelper)
    private val draftsHelper = ContentDBHelper(context)
    private val drafts = ContentDao(draftsHelper, settings)

    private fun save(tid: String?, fid: String?, title: String?, uid: String?, username: String?, postTime: String?) =
        history.saveHistoryInBackground(tid, fid, title, uid, username, postTime).get(5, TimeUnit.SECONDS)

    @Test
    fun aVisitedThreadComesBackWithItsDetailsAndTheDayItStarted() {
        val before = System.currentTimeMillis()
        save("3100001", "2", "主题 1", "200001", "作者甲", "2026-12-2 10:00")

        val entry = history.histories.single()
        assertEquals("3100001", entry.tid)
        assertEquals("2", entry.fid)
        assertEquals("主题 1", entry.title)
        assertEquals("200001", entry.uid)
        assertEquals("作者甲", entry.username)
        assertEquals("2026-12-2", entry.postTime)
        assertTrue(entry.visitTime in before..System.currentTimeMillis())
    }

    @Test
    fun aStartTimeWithoutBothDayAndHourIsKeptWhole() {
        save("3100011", "2", "主题 11", "", "", "10:00")
        save("3100012", "2", "主题 12", "", "", "2026-12-2")

        assertEquals(setOf("10:00", "2026-12-2"), history.histories.map { it.postTime }.toSet())
    }

    @Test
    fun aLaterVisitWithoutDetailsKeepsTheKnownOnes() {
        save("3100021", "2", "主题 21", "200001", "作者甲", "2026-12-2 10:00")
        save("3100021", "", null, "", null, "")

        val entry = history.histories.single()
        assertEquals(listOf("2", "主题 21", "200001", "作者甲", "2026-12-2"), listOf(entry.fid, entry.title, entry.uid, entry.username, entry.postTime))
    }

    @Test
    fun emptyColumnsAreReadAsEmptyText() {
        historyHelper.writableDatabase.execSQL("INSERT INTO History (tid, title, visit_time) VALUES ('3100031', '主题 31', 5)")

        val entry = history.histories.single()
        assertEquals(listOf("3100031", "", "主题 31", "", "", ""), listOf(entry.tid, entry.fid, entry.title, entry.uid, entry.username, entry.postTime))
        assertEquals(5L, entry.visitTime)
    }

    @Test
    fun aThreadWithoutATitleIsKnownButNotListed() {
        save("3100041", "2", "", "", "", "")

        assertTrue(history.histories.isEmpty())
        assertEquals(setOf("3100041"), history.seenReplies.keys)
    }

    @Test
    fun aThreadWithoutAValidIdIsNotSaved() {
        save(null, "2", "主题", "", "", "")
        save("", "2", "主题", "", "", "")
        save("0", "2", "主题", "", "", "")
        save("abc", "2", "主题", "", "", "")

        assertTrue(history.seenReplies.isEmpty())
    }

    @Test
    fun theLastVisitedComeFirstAndTheLast100AreKept() {
        val db = historyHelper.writableDatabase
        for (i in 1..105) db.execSQL("INSERT INTO History (tid, title, visit_time) VALUES ('${3200000 + i}', '主题 $i', $i)")

        assertEquals("listed", 100, history.histories.size)
        assertEquals("3200105", history.histories.first().tid)
        assertEquals("3200006", history.histories.last().tid)
        assertEquals("kept before the clean-up", 105, history.seenReplies.size)

        history.cleanup()
        assertEquals((6..105).map { "${3200000 + it}" }.toSet(), history.seenReplies.keys)
    }

    @Test
    fun aPlaceWithoutAFurthestFloorIsAlsoTheFurthest() {
        save("3100051", "2", "主题 51", "", "", "")
        history.saveReadFloorInBackground("3100051", 6).get(5, TimeUnit.SECONDS)

        assertEquals(6, history.getSeenFloorInBackground("3100051").get(5, TimeUnit.SECONDS))
        assertNull(history.getSeenFloorInBackground(null).get(5, TimeUnit.SECONDS))
        assertNull(history.getReadFloorInBackground(null).get(5, TimeUnit.SECONDS))
    }

    @Test
    fun aDraftKeepsItsAuthorAndWhenItWasWritten() {
        val username = settings.username
        settings.username = "作者甲"
        try {
            val before = System.currentTimeMillis()
            drafts.saveContentInBackground("session-1", "草稿 ab").get(5, TimeUnit.SECONDS)

            val draft = drafts.getSavedContents("session-2")!!.single()
            assertEquals("session-1", draft.sessionId)
            assertEquals("作者甲", draft.username)
            assertEquals("草稿 ab", draft.content)
            assertTrue(draft.time in before..System.currentTimeMillis())
            assertTrue(draft.desc, draft.desc.startsWith("<作者甲> 输入于 "))
            assertTrue(draft.desc, draft.desc.endsWith("，共 7 字"))
        } finally {
            settings.username = username
        }
    }

    @Test
    fun aDraftWithoutAnAuthorSaysOnlyWhenItWasWritten() {
        draftsHelper.writableDatabase.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('session-1', 1, '草稿')")

        val draft = drafts.getSavedContents("session-2")!!.single()
        assertNull(draft.username)
        assertTrue(draft.desc, draft.desc.startsWith("输入于 "))
    }

    @Test
    fun theTenNewestDraftsOfOtherPostsAreOffered() {
        val db = draftsHelper.writableDatabase
        for (i in 1..12) db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('s$i', $i, '草稿 $i')")
        db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('current', 100, '这一帖')")
        db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('empty', 101, '')")
        db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('none', 102, NULL)")

        assertEquals((12 downTo 3).map { "s$it" }, drafts.getSavedContents("current")!!.map { it.sessionId })
    }

    @Test
    fun anEmptyDraftDeletesTheSavedOne() {
        drafts.saveContentInBackground("session-1", "草稿").get(5, TimeUnit.SECONDS)
        drafts.saveContentInBackground("session-1", "").get(5, TimeUnit.SECONDS)
        drafts.saveContentInBackground("session-2", "草稿").get(5, TimeUnit.SECONDS)
        drafts.saveContentInBackground("session-2", null).get(5, TimeUnit.SECONDS)

        assertEquals(0, drafts.getSavedContents("other")!!.size)
    }

    @Test
    fun theCleanUpKeepsTheTenNewestDraftsThatBelongToAPost() {
        val db = draftsHelper.writableDatabase
        for (i in 1..12) db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('s$i', $i, '草稿 $i')")
        db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES ('', 0, '无主')")
        db.execSQL("INSERT INTO Contents (session_id, time, content) VALUES (NULL, 0, '无主')")

        drafts.cleanup()

        db.rawQuery("SELECT session_id FROM Contents ORDER BY time DESC", null).use { cursor ->
            val left = mutableListOf<String?>()
            while (cursor.moveToNext()) left += cursor.getString(0)
            assertEquals((12 downTo 3).map { "s$it" }, left)
        }
    }
}
