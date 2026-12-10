package com.lichader.hipdanext.db

import com.lichader.hipdanext.ui.PollInput
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.di.SingletonEntryPoint
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * TD-23: a draft keeps what its post is about and everything written, chosen and uploaded for it, one for each post,
 * for 30 days. The thumbnails are real images, encoded and decoded with Robolectric's native graphics.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DraftsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val username = settings.username
    private val helper = ContentDBHelper(context, SingletonEntryPoint.get().settings())
    private val drafts = ContentDao(helper, settings)

    @After
    fun tearDown() {
        settings.username = username
    }

    private fun save(draft: Draft) = drafts.saveDraftInBackground(draft).get(5, TimeUnit.SECONDS)

    private fun read(key: String): Draft? = runBlocking { drafts.draft(key) }

    private fun draft(
        mode: Int, fid: Int = 2, tid: String? = "3000001", pid: String? = null, page: Int = 0, floor: Int = 0,
        author: String? = null, quote: String? = null, subject: String = "", content: String = "草稿", typeId: String? = null,
        images: List<DraftImage> = emptyList(),
    ) = Draft(mode, fid, tid, pid, page, floor, author, quote, subject, content, typeId, images)

    /** [draft] as read back, its time aside: what every field held. */
    private fun assertRoundTrip(draft: Draft) {
        val before = System.currentTimeMillis()
        save(draft)
        val back = read(draft.key)!!
        assertEquals(draft.copy(images = emptyList(), time = back.time), back.copy(images = emptyList()))
        assertTrue(back.time in before..System.currentTimeMillis())
        assertEquals(draft.images.map { it.id }, back.images.map { it.id })
    }

    /** A square thumbnail of one colour, as an upload makes one. */
    private fun thumbnail(color: Int, alpha: Boolean = false): Bitmap =
        Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            eraseColor(color)
            setHasAlpha(alpha)
        }

    @Test
    fun aNewThreadKeepsItsForumSubjectTypeAndText() {
        assertRoundTrip(draft(PostHelper.MODE_NEW_THREAD, fid = 6, tid = null, subject = "出一台相机", content = "九成新，自提", typeId = "7"))
    }

    @Test
    fun aReplyKeepsItsThread() {
        assertRoundTrip(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000001", page = 3, content = "这是一条回复"))
    }

    @Test
    fun aReplyToAPostAndAQuoteKeepTheirPostAndItsWords() {
        assertRoundTrip(draft(PostHelper.MODE_REPLY_POST, pid = "4000001", floor = 5, author = "user_1", quote = "内容 5", content = "说得对"))
        assertRoundTrip(draft(PostHelper.MODE_QUOTE_POST, pid = "4000002", floor = 6, author = "user_2", quote = "内容 6", content = "同意"))
    }

    @Test
    fun anEditKeepsItsPostAndPage() {
        assertRoundTrip(draft(PostHelper.MODE_EDIT_POST, pid = "4000001", page = 2, floor = 1, subject = "主题 1", content = "内容 1，改过了", typeId = "3"))
    }

    @Test
    fun theUploadedImagesComeBackInTheirOrderWithTheirThumbnails() {
        val red = DraftImage.encode(thumbnail(Color.RED))
        val clear = DraftImage.encode(thumbnail(Color.TRANSPARENT, alpha = true))
        assertEquals("a photo is kept as JPEG", listOf(0xFF.toByte(), 0xD8.toByte()), red.take(2))
        assertEquals("transparency as PNG", listOf(0x89.toByte(), 'P'.code.toByte()), clear.take(2))
        val draft = draft(
            PostHelper.MODE_REPLY_THREAD, content = "看图\n[attachimg]9000002[/attachimg]\n[attachimg]9000001[/attachimg]\n",
            images = listOf(DraftImage("9000002", red), DraftImage("9000001", clear), DraftImage("9000003", null)),
        )
        save(draft)

        val images = read(draft.key)!!.images
        assertEquals(listOf("9000002", "9000001", "9000003"), images.map { it.id })
        assertArrayEquals(red, images[0].data)
        // A JPEG: red, give or take what the compression changes.
        val pixel = images[0].thumb!!.getPixel(16, 16)
        assertTrue(Integer.toHexString(pixel), Color.red(pixel) > 245 && Color.green(pixel) < 10 && Color.blue(pixel) < 10)
        assertEquals("transparency is kept", Color.TRANSPARENT, images[1].thumb!!.getPixel(16, 16))
        assertNull("an image without a thumbnail keeps its ID", images[2].thumb)

        // Saved again without the first: it goes.
        save(draft.copy(images = draft.images.drop(1)))
        assertEquals(listOf("9000001", "9000003"), read(draft.key)!!.images.map { it.id })
    }

    @Test
    fun eachPostHasItsOwnDraftAndTheLatestIsKept() {
        val drafts = listOf(
            draft(PostHelper.MODE_NEW_THREAD, fid = 2, tid = null), draft(PostHelper.MODE_NEW_THREAD, fid = 6, tid = null),
            draft(PostHelper.MODE_REPLY_THREAD, tid = "3000001"), draft(PostHelper.MODE_REPLY_THREAD, tid = "3000002"),
            draft(PostHelper.MODE_REPLY_POST, pid = "4000001"), draft(PostHelper.MODE_QUOTE_POST, pid = "4000001"),
            draft(PostHelper.MODE_EDIT_POST, pid = "4000001"), draft(PostHelper.MODE_EDIT_POST, pid = "4000002"),
        )
        assertEquals("a key for each", drafts.size, drafts.map { it.key }.toSet().size)
        assertEquals("a quick reply is a reply", Draft.key(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null), Draft.key(PostHelper.MODE_QUICK_REPLY, 2, "3000001", null))

        val reply = draft(PostHelper.MODE_REPLY_THREAD, content = "第一稿")
        save(reply)
        save(reply.copy(content = "第二稿"))
        assertEquals("第二稿", read(reply.key)!!.content)
        assertEquals(1, helper.readableDatabase.rawQuery("SELECT count(*) FROM Contents", null).use { it.moveToFirst(); it.getInt(0) })
    }

    @Test
    fun aDraftWithNothingInItDeletesTheSavedOne() {
        val image = DraftImage("9000001", null)
        val reply = draft(PostHelper.MODE_REPLY_THREAD, content = "回复", images = listOf(image))
        save(reply)
        save(reply.copy(content = ""))
        assertEquals("its image is still in it", listOf("9000001"), read(reply.key)!!.images.map { it.id })
        save(reply.copy(content = "", images = emptyList()))
        assertNull(read(reply.key))

        val thread = draft(PostHelper.MODE_NEW_THREAD, tid = null, subject = "只有主题", content = "")
        save(thread)
        assertEquals("只有主题", read(thread.key)!!.subject)
        drafts.deleteDraftInBackground(thread.key).get(5, TimeUnit.SECONDS)
        assertNull(read(thread.key))
        assertEquals("no image left behind", 0, helper.readableDatabase.rawQuery("SELECT count(*) FROM DraftImages", null).use { it.moveToFirst(); it.getInt(0) })
    }

    @Test
    fun anotherAccountsDraftIsNotRestored() {
        settings.username = "作者甲"
        val reply = draft(PostHelper.MODE_REPLY_THREAD)
        save(reply)
        settings.username = "作者乙"
        assertNull(read(reply.key))
        settings.username = "作者甲"
        assertEquals("草稿", read(reply.key)!!.content)
    }

    @Test
    fun twoAccountsDraftsOfTheSamePostAreKeptApart() {
        val images = listOf(DraftImage("9000001", null))
        settings.username = "作者甲"
        save(draft(PostHelper.MODE_REPLY_THREAD, content = "甲的草稿", images = images))
        settings.username = "作者乙"
        val reply = draft(PostHelper.MODE_REPLY_THREAD, content = "乙的草稿")
        save(reply)
        assertEquals("乙的草稿", read(reply.key)!!.content)

        drafts.deleteDraftInBackground(reply.key).get(5, TimeUnit.SECONDS)
        assertNull(read(reply.key))
        settings.username = "作者甲"
        assertEquals(listOf("甲的草稿", "9000001"), read(reply.key)!!.let { listOf(it.content, it.images.single().id) })
    }

    @Test
    fun aDraftIsSavedForTheAccountCurrentWhenItWasGiven() {
        settings.username = "作者甲"
        val reply = draft(PostHelper.MODE_REPLY_THREAD, content = "甲写的")
        // The save waits behind the drafts' lock, as behind another save, while the user switches accounts.
        val saved = synchronized(drafts) {
            drafts.saveDraftInBackground(reply).also { settings.username = "作者乙" }
        }
        saved.get(5, TimeUnit.SECONDS)

        assertNull(read(reply.key))
        settings.username = "作者甲"
        assertEquals("甲写的", read(reply.key)!!.content)
    }

    @Test
    fun aDraftOlderThan30DaysIsDroppedWithItsImages() {
        val old = draft(PostHelper.MODE_REPLY_THREAD, tid = "3000001", images = listOf(DraftImage("9000001", null)))
        val recent = draft(PostHelper.MODE_REPLY_THREAD, tid = "3000002", images = listOf(DraftImage("9000002", null)))
        save(old)
        save(recent)
        val day = 24L * 60 * 60 * 1000
        val db = helper.writableDatabase
        db.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(System.currentTimeMillis() - 31 * day, old.key))
        db.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(System.currentTimeMillis() - 29 * day, recent.key))

        assertNull("not restored", read(old.key))
        assertEquals(listOf("9000002"), read(recent.key)!!.images.map { it.id })

        drafts.cleanup()
        db.rawQuery("SELECT session_id FROM Contents", null).use { assertEquals(1, it.count) }
        db.rawQuery("SELECT image_id FROM DraftImages", null).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("the dropped draft's image goes too", "9000002", cursor.getString(0))
            assertEquals(1, cursor.count)
        }
    }

    @Test
    fun theDraftsOfOtherPostsAreOfferedByTheirText() {
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000001", content = "这一帖的"))
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000002", content = "另一帖的"))
        save(draft(PostHelper.MODE_NEW_THREAD, tid = null, subject = "只有主题", content = ""))

        val offered = drafts.getSavedContents(Draft.key(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null))!!
        assertEquals(listOf("另一帖的"), offered.map { it.content })
    }

    @Test
    fun aNewThreadKeepsItsPoll() {
        val thread = draft(PostHelper.MODE_NEW_THREAD, fid = 6, tid = null, subject = "晚饭吃什么", content = "投个票")
        assertRoundTrip(thread.copy(poll = PollInput(listOf("面", "饭", "", "饺子"), true, "3", true, "7", hideResults = true, overt = true)))
    }

    @Test
    fun aPollWithNothingWrittenIsNotADraft() {
        val empty = draft(PostHelper.MODE_NEW_THREAD, fid = 6, tid = null, content = "").copy(poll = PollInput())
        assertTrue(empty.isEmpty)
        save(empty)
        assertNull(read(empty.key))

        assertTrue(!empty.copy(poll = PollInput(listOf("面", ""))).isEmpty)
    }

    @Test
    fun aDraftKeepsItsThreadsTitleAndForum() {
        assertRoundTrip(draft(PostHelper.MODE_REPLY_THREAD).copy(threadTitle = "周末去哪里骑车？", forumName = "Discovery"))
    }

    @Test
    fun aThreadsUnsentReplyIsItsNewestReplyDraftButNotAnEdit() {
        assertNull(runBlocking { drafts.latestReply("3000001") })
        save(draft(PostHelper.MODE_REPLY_POST, pid = "4000001", floor = 5, content = "回复 5 楼"))
        save(draft(PostHelper.MODE_REPLY_THREAD, content = "回复楼主"))
        save(draft(PostHelper.MODE_EDIT_POST, pid = "4000002", content = "改了一半"))
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000002", content = "另一帖的"))
        save(draft(PostHelper.MODE_NEW_THREAD, tid = null, content = "新帖"))
        val day = 24L * 60 * 60 * 1000
        val db = helper.writableDatabase
        fun savedAt(key: String, time: Long) = db.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(time, key))
        val now = System.currentTimeMillis()
        savedAt("reply-post:4000001", now - 3000)
        savedAt("reply:3000001", now - 2000)
        savedAt("edit:4000002", now - 1000)

        assertEquals("the newest reply, the edit aside", "回复楼主", runBlocking { drafts.latestReply("3000001") }!!.content)
        savedAt("reply-post:4000001", now)
        assertEquals("回复 5 楼", runBlocking { drafts.latestReply("3000001") }!!.content)
        assertEquals("另一帖的", runBlocking { drafts.latestReply("3000002") }!!.content)

        // Another account's, and one older than 30 days, are not the thread's.
        settings.username = "另一个账号"
        assertNull(runBlocking { drafts.latestReply("3000001") })
        settings.username = username
        savedAt("reply-post:4000001", now - 31 * day)
        savedAt("reply:3000001", now - 31 * day)
        assertNull(runBlocking { drafts.latestReply("3000001") })
    }

    @Test
    fun theDraftsListIsTheAccountsDraftsTheLastChangedFirstWithTheirImagesIds() {
        settings.username = "作者甲"
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000001", content = "旧的", images = listOf(DraftImage("9000002", byteArrayOf(1)), DraftImage("9000001", null))))
        save(draft(PostHelper.MODE_NEW_THREAD, tid = null, subject = "新帖", content = "新的"))
        settings.username = "作者乙"
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000002", content = "别人的"))
        settings.username = "作者甲"
        val day = 24L * 60 * 60 * 1000
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        db.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(now - day, "reply:3000001"))
        save(draft(PostHelper.MODE_REPLY_THREAD, tid = "3000003", content = "过期的"))
        db.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(now - 31 * day, "reply:3000003"))
        // A draft from before drafts said what post they were for.
        db.execSQL("INSERT INTO Contents (session_id, username, time, content) VALUES ('0f8b', '作者甲', ?, '很早的')", arrayOf<Any>(now))

        val list = runBlocking { drafts.drafts() }

        assertEquals(listOf("新的", "旧的"), list.map { it.content })
        assertEquals(listOf("9000002", "9000001"), list[1].images.map { it.id })
        assertNull("no thumbnails for the list", list[1].images[0].data)
        assertEquals(now - day, list[1].time)
    }

    @Test
    fun aDeletedDraftComesBackAsItWas() {
        val red = DraftImage.encode(thumbnail(Color.RED))
        val reply = draft(PostHelper.MODE_REPLY_POST, pid = "4000001", floor = 5, content = "说得对", images = listOf(DraftImage("9000001", red)))
            .copy(threadTitle = "周末去哪里骑车？", forumName = "Discovery")
        save(reply)
        val earlier = System.currentTimeMillis() - 60 * 60 * 1000
        helper.writableDatabase.execSQL("UPDATE Contents SET time=? WHERE session_id=?", arrayOf<Any>(earlier, reply.key))
        val saved = read(reply.key)!!
        drafts.deleteDraftInBackground(reply.key).get(5, TimeUnit.SECONDS)
        assertNull(read(reply.key))

        runBlocking { drafts.restore(saved) }

        val back = read(reply.key)!!
        assertEquals(saved.copy(images = emptyList()), back.copy(images = emptyList()))
        assertEquals("its time too", earlier, back.time)
        assertArrayEquals(red, back.images.single().data)
    }
}
