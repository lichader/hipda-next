package com.lichader.hipdanext.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.data.thread.HistoryReadingPositions
import com.lichader.hipdanext.data.thread.ReadingPosition
import com.lichader.hipdanext.di.SingletonEntryPoint
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/** TD-18 and TD-19: drafts and history are written off the main thread, on connections nobody closes mid-use. */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val history = HistoryDao(HistoryDBHelper(context))
    private val drafts = ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), SingletonEntryPoint.get().settings())

    /** A reply to thread [tid] with [content]. */
    private fun reply(tid: String, content: String) =
        Draft(PostHelper.MODE_REPLY_THREAD, 2, tid, null, 1, 0, null, null, "", content, null, emptyList())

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

        assertTrue(history.seenReplies.keys.containsAll(setOf("3000011", "3000012")))
        assertFalse(history.seenReplies.containsKey("3000013"))
        assertNull("not known yet", history.seenReplies["3000011"])
    }

    @Test
    fun theRepliesSeenOnlyGrow() {
        history.saveHistoryInBackground("3000021", "2", "主题 21", "", "", "", 12).get(5, TimeUnit.SECONDS)
        history.saveHistoryInBackground("3000021", "2", "主题 21", "", "", "", 10).get(5, TimeUnit.SECONDS)
        history.saveHistoryInBackground("3000021", "2", "主题 21", "", "", "").get(5, TimeUnit.SECONDS)
        assertEquals(12, history.seenReplies["3000021"])

        history.saveHistoryInBackground("3000021", "2", "主题 21", "", "", "", 15).get(5, TimeUnit.SECONDS)
        assertEquals(15, history.seenReplies["3000021"])
    }

    @Test
    fun anOlderHistoryKeepsItsThreadsAndGainsTheReplies() {
        // The history as version 1 of the app's database left it.
        context.openOrCreateDatabase("history.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE History (tid TEXT PRIMARY KEY, fid TEXT, title TEXT, uid TEXT, username TEXT, post_time TEXT, visit_time NUMERIC)")
            db.execSQL("INSERT INTO History (tid, title, visit_time) VALUES ('3000031', '主题 31', 1)")
            db.version = 1
        }
        val upgraded = HistoryDao(HistoryDBHelper(context))

        assertEquals(mapOf("3000031" to null), upgraded.seenReplies)
        upgraded.saveHistoryInBackground("3000031", "2", "主题 31", "", "", "", 4).get(5, TimeUnit.SECONDS)
        assertEquals(4, upgraded.seenReplies["3000031"])
        assertEquals(listOf("主题 31"), upgraded.histories.map { it.title })
    }

    @Test
    fun whereTheReaderLeftAThreadIsKeptWithItsHistory() {
        history.saveHistoryInBackground("3000041", "2", "主题 41", "", "", "")
        history.saveReadFloorInBackground("3000041", 120)
        history.saveReadFloorInBackground("3000042", 7) // Not in the history.

        assertEquals("read after the writes before it", 120, history.getReadFloorInBackground("3000041").get(5, TimeUnit.SECONDS))
        assertNull(history.getReadFloorInBackground("3000042").get(5, TimeUnit.SECONDS))
        history.saveHistoryInBackground("3000041", "2", "主题 41", "", "", "", 130).get(5, TimeUnit.SECONDS)
        assertEquals("a visit keeps it", 120, history.getReadFloorInBackground("3000041").get(5, TimeUnit.SECONDS))
    }

    @Test
    fun theFloorsPageComesFromTheForumsPageSize() = runBlocking {
        val settings = SingletonEntryPoint.get().settings()
        settings.maxPostsInPage = 50
        val positions = HistoryReadingPositions(history, settings)
        history.saveHistoryInBackground("3000051", "2", "主题 51", "", "", "")
        history.saveHistoryInBackground("3000052", "2", "主题 52", "", "", "")
        history.saveHistoryInBackground("3000053", "2", "主题 53", "", "", "")
        positions.save("3000051", 50, 50)
        positions.save("3000052", 51, 51)
        positions.save("3000053", 1, 1)

        assertEquals(ReadingPosition(1, 50), positions.lastRead("3000051"))
        assertEquals(ReadingPosition(2, 51), positions.lastRead("3000052"))
        assertNull("the first floor is the thread's start", positions.lastRead("3000053"))
        assertNull("never read", positions.lastRead("3000054"))
    }

    @Test
    fun aVersion2HistoryGainsTheReadFloor() {
        context.openOrCreateDatabase("history.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE History (tid TEXT PRIMARY KEY, fid TEXT, title TEXT, uid TEXT, username TEXT, post_time TEXT, visit_time NUMERIC, reply_count INTEGER)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count) VALUES ('3000061', '主题 61', 1, 8)")
            db.version = 2
        }
        val upgraded = HistoryDao(HistoryDBHelper(context))

        assertEquals(mapOf("3000061" to 8), upgraded.seenReplies)
        assertNull(upgraded.getReadFloorInBackground("3000061").get(5, TimeUnit.SECONDS))
        upgraded.saveReadFloorInBackground("3000061", 9)
        assertEquals(9, upgraded.getReadFloorInBackground("3000061").get(5, TimeUnit.SECONDS))
    }

    @Test
    fun theFurthestFloorOnlyGrowsAndIsSavedWithTheReadFloor() {
        history.saveHistoryInBackground("3000071", "2", "主题 71", "", "", "")
        assertNull("not read yet", history.getSeenFloorInBackground("3000071").get(5, TimeUnit.SECONDS))

        history.saveReadFloorInBackground("3000071", 10, 14)
        history.saveReadFloorInBackground("3000071", 4, 9) // Back up: the furthest stays.
        assertEquals(14, history.getSeenFloorInBackground("3000071").get(5, TimeUnit.SECONDS))
        assertEquals("the place follows the reader", 4, history.getReadFloorInBackground("3000071").get(5, TimeUnit.SECONDS))
        history.saveReadFloorInBackground("3000071", 20, 25)
        history.saveHistoryInBackground("3000071", "2", "主题 71", "", "", "", 30).get(5, TimeUnit.SECONDS)
        assertEquals("a visit keeps it", 25, history.getSeenFloorInBackground("3000071").get(5, TimeUnit.SECONDS))

        history.saveReadFloorInBackground("3000072", 7, 9) // Not in the history.
        assertNull(history.getSeenFloorInBackground("3000072").get(5, TimeUnit.SECONDS))
    }

    @Test
    fun aVersion3HistoryGainsTheFurthestFloorFromWhatItKnew() {
        context.openOrCreateDatabase("history.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE History (tid TEXT PRIMARY KEY, fid TEXT, title TEXT, uid TEXT, username TEXT, post_time TEXT, visit_time NUMERIC, reply_count INTEGER, read_floor INTEGER)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor) VALUES ('3000081', '主题 81', 1, 8, 3)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor) VALUES ('3000082', '主题 82', 2, 8, 20)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor) VALUES ('3000083', '主题 83', 3, NULL, 12)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor) VALUES ('3000084', '主题 84', 4, 0, NULL)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor) VALUES ('3000085', '主题 85', 5, NULL, NULL)")
            db.version = 3
        }
        val upgraded = HistoryDao(HistoryDBHelper(context))

        fun seen(tid: String) = upgraded.getSeenFloorInBackground(tid).get(5, TimeUnit.SECONDS)
        assertEquals("the last floor, 8 replies on", 9, seen("3000081"))
        assertEquals("where the reader left, past it", 20, seen("3000082"))
        assertEquals("only where they left", 12, seen("3000083"))
        assertEquals("the starter's post", 1, seen("3000084"))
        assertNull("nothing known", seen("3000085"))
        assertEquals("the rows are kept", listOf("主题 85", "主题 84", "主题 83", "主题 82", "主题 81"), upgraded.histories.map { it.title })
        assertEquals(3, upgraded.getReadFloorInBackground("3000081").get(5, TimeUnit.SECONDS))
        assertEquals(8, upgraded.seenReplies["3000081"])
    }

    @Test
    fun aVersion4HistoryGainsTheLatestRepliesFromTheSeenOnes() {
        context.openOrCreateDatabase("history.db", Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE History (tid TEXT PRIMARY KEY, fid TEXT, title TEXT, uid TEXT, username TEXT, post_time TEXT, visit_time NUMERIC, reply_count INTEGER, read_floor INTEGER, seen_floor INTEGER)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor, seen_floor) VALUES ('3000091', '主题 91', 1, 8, 3, 9)")
            db.execSQL("INSERT INTO History (tid, title, visit_time, reply_count, read_floor, seen_floor) VALUES ('3000092', '主题 92', 2, NULL, 12, 12)")
            db.version = 4
        }
        val upgraded = HistoryDao(HistoryDBHelper(context))

        val histories = upgraded.histories.associateBy { it.tid }
        assertEquals(8, histories.getValue("3000091").latestReplies)
        assertEquals(9, histories.getValue("3000091").seenFloor)
        assertNull(histories.getValue("3000092").latestReplies)
        upgraded.saveLatestRepliesInBackground(mapOf("3000092" to 20)).get(5, TimeUnit.SECONDS)
        assertEquals(20, upgraded.histories.single { it.tid == "3000092" }.latestReplies)
    }

    @Test
    fun savedDraftsAreReadInTheBackgroundAndHandedToTheMainThread() {
        drafts.saveDraftInBackground(reply("3000001", "草稿")).get(5, TimeUnit.SECONDS)
        var received: Array<Content>? = null
        var onMain = false

        drafts.getSavedContentsInBackground("session-2") {
            received = it
            onMain = Looper.myLooper() == Looper.getMainLooper()
        }
        // Waits for the read, then runs what it posted to the main thread.
        drafts.deleteDraftInBackground("session-3").get(5, TimeUnit.SECONDS)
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

        val upgraded = ContentDao(ContentDBHelper(context, SingletonEntryPoint.get().settings()), SingletonEntryPoint.get().settings())

        assertEquals(listOf("旧草稿"), upgraded.getSavedContents("other")!!.map { it.content })
        upgraded.saveDraftInBackground(reply("3000001", "新草稿")).get(5, TimeUnit.SECONDS)
        assertEquals(2, upgraded.getSavedContents("other")!!.size)
    }

    /** The columns of [table] in [db], by name. */
    private fun columns(db: SQLiteDatabase, table: String): Set<String> = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
        buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
    }

    @Test
    fun aVersion2DraftsDatabaseKeepsItsDraftsAndGainsWhatADraftIsAbout() {
        // The drafts as version 2, the one before complete drafts, left them: the text alone, under a session ID.
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE Contents (session_id TEXT PRIMARY KEY, username TEXT, time NUMERIC, content TEXT)")
            db.execSQL("INSERT INTO Contents VALUES ('6f1c0d2e-old', '作者甲', ${System.currentTimeMillis()}, '旧草稿')")
            db.version = 2
        }

        val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
        val upgraded = ContentDao(helper, SingletonEntryPoint.get().settings())

        // 恢复输入内容 still offers its text, which it adds to the post.
        val old = upgraded.getSavedContents(reply("3000001", "").key)!!.single()
        assertEquals(listOf("6f1c0d2e-old", "作者甲", "旧草稿"), listOf(old.sessionId, old.username, old.content))
        // A complete draft is saved and read back beside it.
        val draft = reply("3000001", "新草稿").copy(images = listOf(DraftImage("9000001", null)))
        upgraded.saveDraftInBackground(draft).get(5, TimeUnit.SECONDS)
        assertEquals(listOf("新草稿", "9000001"), runBlocking { upgraded.draft(draft.key) }!!.let { listOf(it.content, it.images.single().id) })
        assertEquals(listOf("新草稿", "旧草稿"), upgraded.getSavedContents("other")!!.map { it.content })

        // The upgraded tables have the columns of those a new install makes.
        SQLiteDatabase.create(null).use { fresh ->
            helper.onCreate(fresh)
            for (table in listOf("Contents", "DraftImages")) assertEquals(table, columns(fresh, table), columns(helper.readableDatabase, table))
        }
    }

    @Test
    fun aVersion3DraftsDatabaseKeepsItsDraftsAndGainsTheOutbox() {
        // The drafts as version 3, complete drafts without the outbox, left them.
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE Contents (session_id TEXT PRIMARY KEY, username TEXT,time NUMERIC, content TEXT, subject TEXT, " +
                    "mode INTEGER, fid INTEGER, tid TEXT, pid TEXT, page INTEGER, floor INTEGER, floor_author TEXT, quote TEXT, type_id TEXT);",
            )
            db.execSQL("CREATE TABLE DraftImages (session_id TEXT NOT NULL, position INTEGER NOT NULL, image_id TEXT NOT NULL, thumbnail BLOB, PRIMARY KEY (session_id, image_id));")
            db.execSQL(
                "INSERT INTO Contents VALUES ('reply:3000001', '', ${System.currentTimeMillis()}, '草稿', '', ${PostHelper.MODE_REPLY_THREAD}, 2, '3000001', NULL, 1, 0, NULL, NULL, NULL)",
            )
            db.execSQL("INSERT INTO DraftImages VALUES ('reply:3000001', 0, '9000001', NULL)")
            db.version = 3
        }

        val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
        val upgraded = ContentDao(helper, SingletonEntryPoint.get().settings())
        val outbox = OutboxDao(helper)

        assertEquals(listOf("草稿", "9000001"), runBlocking { upgraded.draft("reply:3000001") }!!.let { listOf(it.content, it.images.single().id) })
        val id = outbox.add("", reply("3000001", "草稿"), com.lichader.hipdanext.forum.post.PostTarget.Reply("3000001"), com.lichader.hipdanext.forum.post.PostForm("f", "草稿"), 1)
        assertEquals(listOf(id), outbox.entries("").map { it.id })
        SQLiteDatabase.create(null).use { fresh ->
            helper.onCreate(fresh)
            for (table in listOf("Contents", "DraftImages", "Outbox")) assertEquals(table, columns(fresh, table), columns(helper.readableDatabase, table))
        }
    }

    @Test
    fun aVersion4DraftsDatabaseKeepsItsDraftsAndGainsThePoll() {
        // The drafts as version 4, with the outbox but without polls, left them.
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE Contents (session_id TEXT PRIMARY KEY, username TEXT,time NUMERIC, content TEXT, subject TEXT, " +
                    "mode INTEGER, fid INTEGER, tid TEXT, pid TEXT, page INTEGER, floor INTEGER, floor_author TEXT, quote TEXT, type_id TEXT);",
            )
            db.execSQL("CREATE TABLE DraftImages (session_id TEXT NOT NULL, position INTEGER NOT NULL, image_id TEXT NOT NULL, thumbnail BLOB, PRIMARY KEY (session_id, image_id));")
            db.execSQL(
                "CREATE TABLE Outbox (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, username TEXT, time INTEGER NOT NULL, " +
                    "state TEXT NOT NULL, reason TEXT, draft TEXT NOT NULL, request TEXT NOT NULL);",
            )
            db.execSQL(
                "INSERT INTO Contents VALUES ('reply:3000001', '', ${System.currentTimeMillis()}, '草稿', '', ${PostHelper.MODE_REPLY_THREAD}, 2, '3000001', NULL, 1, 0, NULL, NULL, NULL)",
            )
            db.version = 4
        }

        val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
        val upgraded = ContentDao(helper, SingletonEntryPoint.get().settings())

        assertEquals(listOf("草稿", null), runBlocking { upgraded.draft("reply:3000001") }!!.let { listOf(it.content, it.poll) })
        val thread = reply("3000001", "投个票").copy(
            mode = PostHelper.MODE_NEW_THREAD, tid = null, poll = com.lichader.hipdanext.ui.PollInput(listOf("面", "饭")),
        )
        upgraded.saveDraftInBackground(thread).get(5, TimeUnit.SECONDS)
        assertEquals(thread.poll, runBlocking { upgraded.draft(thread.key) }!!.poll)
        SQLiteDatabase.create(null).use { fresh ->
            helper.onCreate(fresh)
            for (table in listOf("Contents", "DraftImages", "Outbox")) assertEquals(table, columns(fresh, table), columns(helper.readableDatabase, table))
        }
    }

    @Test
    fun aVersion5DraftsDatabaseKeepsItsDraftsAndGainsTheirThreadAndForum() {
        // The drafts as version 5, with polls but without the thread's title and the forum's name, left them.
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE Contents (session_id TEXT PRIMARY KEY, username TEXT,time NUMERIC, content TEXT, subject TEXT, " +
                    "mode INTEGER, fid INTEGER, tid TEXT, pid TEXT, page INTEGER, floor INTEGER, floor_author TEXT, quote TEXT, type_id TEXT, poll TEXT);",
            )
            db.execSQL("CREATE TABLE DraftImages (session_id TEXT NOT NULL, position INTEGER NOT NULL, image_id TEXT NOT NULL, thumbnail BLOB, PRIMARY KEY (session_id, image_id));")
            db.execSQL(
                "CREATE TABLE Outbox (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, username TEXT, time INTEGER NOT NULL, " +
                    "state TEXT NOT NULL, reason TEXT, draft TEXT NOT NULL, request TEXT NOT NULL);",
            )
            db.execSQL(
                "INSERT INTO Contents VALUES ('reply-post:4000001', '', ${System.currentTimeMillis()}, '草稿', '', ${PostHelper.MODE_REPLY_POST}, 2, " +
                    "'3000001', '4000001', 1, 5, 'user_5', '内容 5', NULL, NULL)",
            )
            db.execSQL("INSERT INTO DraftImages VALUES ('reply-post:4000001', 0, '9000001', NULL)")
            db.version = 5
        }

        val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
        val upgraded = ContentDao(helper, SingletonEntryPoint.get().settings())

        // The old draft is kept, without a title or forum, and is still the thread's unsent reply.
        val old = runBlocking { upgraded.draft("reply-post:4000001") }!!
        assertEquals(listOf<Any?>("草稿", 5, "9000001", null, null), listOf(old.content, old.floor, old.images.single().id, old.threadTitle, old.forumName))
        assertEquals("reply-post:4000001", runBlocking { upgraded.latestReply("3000001") }!!.key)
        val titled = reply("3000002", "新草稿").copy(threadTitle = "主题 2", forumName = "Discovery")
        upgraded.saveDraftInBackground(titled).get(5, TimeUnit.SECONDS)
        assertEquals(listOf("主题 2", "Discovery"), runBlocking { upgraded.draft(titled.key) }!!.let { listOf(it.threadTitle, it.forumName) })
        SQLiteDatabase.create(null).use { fresh ->
            helper.onCreate(fresh)
            for (table in listOf("Contents", "DraftImages", "Outbox")) assertEquals(table, columns(fresh, table), columns(helper.readableDatabase, table))
        }
    }

    @Test
    fun aVersion6DraftsDatabaseKeepsEveryDraftEachForItsAccount() {
        // The drafts as version 6 left them: one per post, whatever the account, with the account if it was recorded.
        val file = context.getDatabasePath("content.db").apply { parentFile!!.mkdirs(); delete() }
        val now = System.currentTimeMillis()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE Contents (session_id TEXT PRIMARY KEY, username TEXT,time NUMERIC, content TEXT, subject TEXT, " +
                    "mode INTEGER, fid INTEGER, tid TEXT, pid TEXT, page INTEGER, floor INTEGER, floor_author TEXT, quote TEXT, type_id TEXT, " +
                    "poll TEXT, thread_title TEXT, forum_name TEXT);",
            )
            db.execSQL("CREATE TABLE DraftImages (session_id TEXT NOT NULL, position INTEGER NOT NULL, image_id TEXT NOT NULL, thumbnail BLOB, PRIMARY KEY (session_id, image_id));")
            db.execSQL(
                "CREATE TABLE Outbox (id INTEGER PRIMARY KEY AUTOINCREMENT, session_id TEXT NOT NULL, username TEXT, time INTEGER NOT NULL, " +
                    "state TEXT NOT NULL, reason TEXT, draft TEXT NOT NULL, request TEXT NOT NULL);",
            )
            for ((key, username) in listOf("reply:3000001" to "'作者甲'", "reply:3000002" to "NULL", "reply:3000003" to "''")) {
                db.execSQL(
                    "INSERT INTO Contents VALUES ('$key', $username, $now, '草稿 $key', '', ${PostHelper.MODE_REPLY_THREAD}, 2, " +
                        "'${key.substringAfter(':')}', NULL, 1, 0, NULL, NULL, NULL, NULL, '主题', 'Discovery')",
                )
                db.execSQL("INSERT INTO DraftImages VALUES ('$key', 0, '9${key.substringAfter(':')}', NULL)")
            }
            db.version = 6
        }
        val settings = SingletonEntryPoint.get().settings()
        val before = settings.username
        try {
            settings.username = "作者乙"
            val helper = ContentDBHelper(context, settings)
            val upgraded = ContentDao(helper, settings)

            // Those saved without their account are the current account's, with their images.
            assertEquals(
                listOf("草稿 reply:3000003" to "93000003", "草稿 reply:3000002" to "93000002"),
                runBlocking { upgraded.drafts() }.sortedByDescending { it.tid }.map { it.content to it.images.single().id },
            )
            settings.username = "作者甲"
            assertEquals(listOf("草稿 reply:3000001", "93000001"), runBlocking { upgraded.draft("reply:3000001") }!!.let { listOf(it.content, it.images.single().id) })
            // Each account now has its own draft of a post.
            upgraded.saveDraftInBackground(reply("3000002", "甲的")).get(5, TimeUnit.SECONDS)
            settings.username = "作者乙"
            assertEquals("草稿 reply:3000002", runBlocking { upgraded.draft("reply:3000002") }!!.content)
            SQLiteDatabase.create(null).use { fresh ->
                helper.onCreate(fresh)
                for (table in listOf("Contents", "DraftImages", "Outbox")) assertEquals(table, columns(fresh, table), columns(helper.readableDatabase, table))
            }
        } finally {
            settings.username = before
        }
    }
}
