package com.lichader.hipdanext.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** TD-18 and TD-19: drafts and history are written off the main thread, on connections nobody closes mid-use. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val history = HistoryDao(HistoryDBHelper(context))
    private val drafts = ContentDao(ContentDBHelper(context), SingletonEntryPoint.get().settings())

    @Test
    fun historyIsSavedWithoutTheMainThread() {
        // The main looper is paused: anything posted to it would not run.
        history.saveHistoryInBackground("3000001", "2", "主题 1", "200001", "user_1", "2026-12-02 10:00").get(5, TimeUnit.SECONDS)

        assertEquals(listOf("3000001"), history.histories.map { it.tid })
    }

    @Test
    fun theOpenedThreadsAreKnownByTheirIds() {
        history.saveHistoryInBackground("3000011", "2", "主题 11", "", "", "").get(5, TimeUnit.SECONDS)
        history.saveHistoryInBackground("3000012", "6", "主题 12", "", "", "").get(5, TimeUnit.SECONDS)

        assertTrue(history.tids.containsAll(setOf("3000011", "3000012")))
        assertFalse(history.tids.contains("3000013"))
    }

    @Test
    fun savedDraftsAreReadInTheBackgroundAndHandedToTheMainThread() {
        drafts.saveContentInBackground("session-1", "草稿").get(5, TimeUnit.SECONDS)
        var received: Array<Content>? = null
        var onMain = false

        drafts.getSavedContentsInBackground("session-2") {
            received = it
            onMain = Looper.myLooper() == Looper.getMainLooper()
        }
        // Waits for the read, then runs what it posted to the main thread.
        drafts.saveContentInBackground("session-3", "").get(5, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(onMain)
        assertEquals(listOf("草稿"), received!!.map { it.content })
    }

    @Test
    fun concurrentWritesAndReadsDontCloseEachOthersConnection() {
        val pool = Executors.newFixedThreadPool(8)
        try {
            val tasks = (1..80).map { i ->
                pool.submit<Unit> {
                    history.saveHistoryInBackground("${3000000 + i}", "2", "主题 $i", "", "", "").get(10, TimeUnit.SECONDS)
                    history.histories
                    history.cleanup()
                }
            }
            tasks.forEach { it.get(30, TimeUnit.SECONDS) }
        } finally {
            pool.shutdownNow()
        }

        assertEquals(80, history.histories.size)
    }

    @Test
    fun aVersion1DraftsDatabaseIsUpgradedWithoutLosingDrafts() {
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE Contents (session_id TEXT PRIMARY KEY, time NUMERIC, content TEXT)")
            db.execSQL("INSERT INTO Contents VALUES ('old', 1, '旧草稿')")
            db.version = 1
        }

        val upgraded = ContentDao(ContentDBHelper(context), SingletonEntryPoint.get().settings())

        assertEquals(listOf("旧草稿"), upgraded.getSavedContents("other").map { it.content })
        upgraded.saveContentInBackground("new", "新草稿").get(5, TimeUnit.SECONDS)
        assertEquals(2, upgraded.getSavedContents("other").size)
    }
}
