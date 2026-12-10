package com.lichader.hipdanext.db

import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.PollPost
import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.ui.PollInput
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The outbox's table: what it keeps of a post, whose posts it gives, and what a new process finds. */
@RunWith(AndroidJUnit4::class)
class OutboxDaoTest {

    private val helper = ContentDBHelper(ApplicationProvider.getApplicationContext<Context>(), SingletonEntryPoint.get().settings())
    private val dao = OutboxDao(helper)

    private val quote = Draft(
        PostHelper.MODE_QUOTE_POST, 2, "3000001", "4000001", 3, 5, "user_1", "引用的话", "", "回复 😀",
        null, listOf(DraftImage("9000001", byteArrayOf(1)), DraftImage("9000002", null)),
    )
    private val quoteForm = PostForm(
        "a1b2c3d4", "[quote]引用的话[/quote]\n\n    回复 &#128512;", newAttachments = listOf("9000001", "9000002"),
        deletedAttachments = listOf("9000003"), noticeAuthor = "q|200001|user_1", noticeAuthorMsg = "引用的话", noticeTrimStr = "[quote]",
    )

    private fun PostForm.fields() = listOf(
        formhash, message, subject, typeId, delete, newAttachments, deletedAttachments, pollAnswers, noticeAuthor, noticeAuthorMsg, noticeTrimStr,
    )

    @Test
    fun itKeepsAllItTakesToSendThePostAgainAndToEditIt() {
        val edit = Draft(PostHelper.MODE_EDIT_POST, 2, "3000001", "4000002", 2, 0, null, null, "主题 😀", "改过的内容", "9", emptyList())
        val editForm = PostForm("a1b2c3d4", "改过的内容", subject = "主题 &#128512;", typeId = "9", delete = true)
        val newThread = Draft(PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "出一台相机", "九成新", "7", emptyList())

        dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        dao.add("user_3", edit, PostTarget.Edit(2, "3000001", "4000002", 2), editForm, 2000)
        dao.add("user_3", newThread, PostTarget.NewThread(6, "7"), PostForm("a1b2c3d4", "九成新", subject = "出一台相机"), 3000)

        val (third, second, first) = dao.entries("user_3")
        assertEquals(quote.copy(images = emptyList()), first.draft.copy(images = emptyList()))
        assertEquals("the images' IDs, not their thumbnails", listOf("9000001" to null, "9000002" to null), first.draft.images.map { it.id to it.data })
        assertEquals(PostTarget.Reply("3000001"), first.target)
        assertEquals(quoteForm.fields(), first.form.fields())
        assertEquals(listOf(OutboxState.SENDING, null, 1000L), listOf(first.state, first.reason, first.time))
        assertEquals(edit, second.draft)
        assertEquals(PostTarget.Edit(2, "3000001", "4000002", 2), second.target)
        assertEquals(editForm.fields(), second.form.fields())
        assertEquals(newThread, third.draft)
        assertEquals(PostTarget.NewThread(6, "7"), third.target)
    }

    @Test
    fun eachAccountSeesItsOwnPostsAndOnePostADraft() {
        dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        dao.add("user_4", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        val again = dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 2000)

        assertEquals(listOf(again), dao.entries("user_3").map { it.id })
        assertEquals(1, dao.entries("user_4").size)
        assertEquals(emptyList<OutboxEntry>(), dao.entries(""))
    }

    @Test
    fun onlyAPostNotBeingSentCanBeSentAgain() {
        val id = dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        assertFalse("it is being sent", dao.claim(id))

        dao.update(id, OutboxState.UNKNOWN, "超时")
        assertTrue(dao.claim(id))
        assertEquals(listOf(OutboxState.SENDING, null), dao.entry(id)!!.let { listOf(it.state, it.reason) })
        assertFalse("not twice", dao.claim(id))
    }

    @Test
    fun aPostSendingWhenTheProcessEndedIsUnknownInTheNext() {
        val id = dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        assertEquals("still on its way in this process", OutboxState.SENDING, dao.entry(id)!!.state)

        val next = OutboxDao(helper)

        assertEquals(listOf(OutboxState.UNKNOWN, OutboxDao.INTERRUPTED), next.entry(id)!!.let { listOf(it.state, it.reason) })
        val sending = next.add("user_3", quote.copy(tid = "3000002"), PostTarget.Reply("3000002"), quoteForm, 2000)
        assertEquals("only once, as the process starts", OutboxState.SENDING, next.entry(sending)!!.state)
    }

    @Test
    fun aPollThreadKeepsItsPollForSendingAgainAndForEditing() {
        val input = PollInput(listOf("面", "饭", "", "饺子"), true, "2", true, "7", hideResults = true, overt = true)
        val draft = Draft(PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "晚饭吃什么", "投个票", "7", emptyList(), input)
        val poll = PollPost(PollFields(overtName = "overt", maxOptions = 10), listOf("面", "饭", "饺子"), 2, 7, hideResults = true, overt = true)
        val unlimited = PollPost(PollFields(multipleName = null, expirationCheckedName = null, expirationName = null, visibleName = null), listOf("甲", "乙"), 1, null, hideResults = false)

        dao.add("user_3", draft, PostTarget.NewThread(6, "7"), PostForm("h", "投个票", subject = "晚饭吃什么", poll = poll), 1000)
        dao.add("user_4", draft, PostTarget.NewThread(6, "7"), PostForm("h", "投个票", subject = "晚饭吃什么", poll = unlimited), 1000)

        val entry = dao.entries("user_3").single()
        assertEquals(input, entry.draft.poll)
        assertEquals(PostTarget.NewThread(6, "7"), entry.target)
        assertEquals(poll, entry.form.poll)
        assertEquals(unlimited, dao.entries("user_4").single().form.poll)
    }

    @Test
    fun aPostWithoutAPollKeepsNone() {
        dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)

        val entry = dao.entries("user_3").single()
        assertEquals(listOf(null, null), listOf(entry.draft.poll, entry.form.poll))
    }

    @Test
    fun aNullFieldIsReadAsNoValue() {
        val id = dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        // As JSON written elsewhere may have it: an explicit null, not a missing name.
        helper.writableDatabase.execSQL(
            "UPDATE Outbox SET draft=json_set(draft, '$.floorAuthor', json('null')), request=json_set(request, '$.form.subject', json('null')) WHERE id=?",
            arrayOf<Any>(id),
        )

        val entry = dao.entry(id)!!

        assertEquals(null, entry.draft.floorAuthor)
        assertEquals(null, entry.form.subject)
    }

    @Test
    fun aPostIsGivenAndClaimedForItsAccountOnly() {
        val id = dao.add("user_3", quote, PostTarget.Reply("3000001"), quoteForm, 1000)
        dao.update(id, OutboxState.FAILED, null)

        assertEquals(null, dao.entry(id, "user_5"))
        assertFalse(dao.claim(id, "user_5"))
        assertEquals(id, dao.entry(id, "user_3")?.id)
        assertTrue(dao.claim(id, "user_3"))
    }
}
