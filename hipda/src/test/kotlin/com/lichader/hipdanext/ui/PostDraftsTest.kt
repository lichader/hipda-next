package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.PostSender
import com.lichader.hipdanext.async.UploadImgHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.OutboxRepository
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.OutboxDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.DraftImage
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.testing.joinBlocking
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FID_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FLOOR_AUTHOR_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FLOOR_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_MODE_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PAGE_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PARENT_ID
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PID_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_QUOTE_TEXT_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_TID_KEY
import com.lichader.hipdanext.ui.PostViewModel.Event
import com.lichader.hipdanext.testing.NoForumPages
import com.lichader.hipdanext.utils.HiUtils
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * TD-23: the editor keeps a complete draft of each post, restores it when it opens for the same post, and leaves it
 * until the forum takes the post. A fake forum and the real drafts database; nothing here reaches the forum. The
 * thumbnails are real images, made with Robolectric's native graphics.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PostDraftsTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePostRepository()
    private val sender = FakeSender()
    private val settings = SingletonEntryPoint.get().settings()
    private val drafts = ContentDao(ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings()), settings)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        // The drafts' thread hands its reads back on Dispatchers.Main: it must be done before Main is reset.
        drained()
        Dispatchers.resetMain()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    // Each kind of post, as the thread and main screens open its editor.
    private val newThread = arrayOf<Pair<String, Any?>>(ARG_MODE_KEY to PostHelper.MODE_NEW_THREAD, ARG_FID_KEY to 6)
    private val reply = arrayOf<Pair<String, Any?>>(ARG_MODE_KEY to PostHelper.MODE_REPLY_THREAD, ARG_FID_KEY to 2, ARG_TID_KEY to "3000001", ARG_PAGE_KEY to 3)
    private val replyToPost = aboutPost(PostHelper.MODE_REPLY_POST)
    private val quote = aboutPost(PostHelper.MODE_QUOTE_POST)
    private val edit = arrayOf<Pair<String, Any?>>(
        ARG_MODE_KEY to PostHelper.MODE_EDIT_POST, ARG_FID_KEY to 2, ARG_TID_KEY to "3000001", ARG_PID_KEY to "4000001",
        ARG_PAGE_KEY to 2, ARG_FLOOR_KEY to 1,
    )

    private fun aboutPost(mode: Int) = arrayOf<Pair<String, Any?>>(
        ARG_MODE_KEY to mode, ARG_FID_KEY to 2, ARG_TID_KEY to "3000001", ARG_PID_KEY to "4000005", ARG_PAGE_KEY to -1,
        ARG_FLOOR_KEY to 5, ARG_FLOOR_AUTHOR_KEY to "user_1", ARG_QUOTE_TEXT_KEY to "内容 5",
    )

    private fun handle(args: Array<Pair<String, Any?>>) = SavedStateHandle(mapOf(ARG_PARENT_ID to "parent", *args))

    private fun editor(
        saved: SavedStateHandle,
        sender: EditorSender = this.sender,
        uploaders: UploadImgHelper.Factory = UploadImgHelper.Factory { _, _, _, _, _ -> error("not used") },
    ) = PostViewModel(saved, repository, ForumErrorFormatter { true }, uploaders, sender, drafts, settings)

    private fun editor(args: Array<Pair<String, Any?>>) = editor(handle(args))

    /** The events of [viewModel], as they come. */
    private fun TestScope.events(viewModel: PostViewModel): List<Event> =
        mutableListOf<Event>().also { events -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) } }

    /** Waits until the drafts' own thread has done all it was given, which may have handed the editor work. */
    private fun drained() {
        drafts.deleteDraftInBackground("nothing").joinBlocking()
    }

    /** Runs the editors, and the drafts' thread they wait on, until neither has anything left to do. */
    private fun TestScope.settle() {
        advanceUntilIdle()
        drained()
        advanceUntilIdle()
        drained()
    }

    /** The draft saved under [key]. */
    private fun stored(key: String): Draft? {
        drained()
        return drafts.readDraft(key)
    }

    private fun thumbnail(color: Int): Bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun eachKindOfPostComesBackAsItWasLeft() = runTest(dispatcher) {
        repository.types = mapOf("0" to "请选择", "7" to "数码")
        val written = mapOf(newThread to "新帖子的内容", reply to "这是一条回复", replyToPost to "说得对", quote to "同意", edit to "内容 1，改过了")
        val keys = mutableListOf<String>()
        for ((args, text) in written) {
            val first = editor(args)
            keys += first.draftKey
            settle()
            if (args === newThread) {
                first.setSubject("新帖子的主题")
                first.chooseType("7")
            }
            first.setContent(text)
            // As the editor is left.
            first.saveDraft()
            settle()

            val again = editor(args)
            val events = events(again)
            settle()
            assertEquals(text, again.content)
            assertTrue("the editor says so: $text", Event.DraftRestored in events)
        }

        val thread = editor(newThread).also { settle() }.state.value
        assertEquals(listOf("新帖子的主题", "7"), listOf(thread.subject, thread.typeId))
        assertEquals("the forum's subject is not the draft's", "主题 1", editor(edit).also { settle() }.state.value.subject)

        // What each draft is about.
        val kept = keys.map { stored(it)!! }
        assertEquals(
            listOf(
                listOf(PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "新帖子的主题", "7"),
                listOf(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 3, 0, null, null, "", null),
                listOf(PostHelper.MODE_REPLY_POST, 2, "3000001", "4000005", -1, 5, "user_1", "内容 5", "", null),
                listOf(PostHelper.MODE_QUOTE_POST, 2, "3000001", "4000005", -1, 5, "user_1", "内容 5", "", null),
                listOf(PostHelper.MODE_EDIT_POST, 2, "3000001", "4000001", 2, 1, null, null, "主题 1", null),
            ),
            kept.map { listOf(it.mode, it.fid, it.tid, it.pid, it.page, it.floor, it.floorAuthor, it.quote, it.subject, it.typeId) },
        )
    }

    @Test
    fun aDraftKeepsItsThreadsTitleAndForumEvenWhenReopenedWithoutThem() = runTest(dispatcher) {
        // From the thread, which gives its title; the forum's name comes from its ID.
        val fromThread = editor(replyToPost + arrayOf<Pair<String, Any?>>(PostActivity.ARG_THREAD_TITLE_KEY to "周末去哪里骑车？"))
        settle()
        fromThread.setContent("说得对")
        fromThread.saveDraft()
        val kept = stored(fromThread.draftKey)!!
        assertEquals(listOf("周末去哪里骑车？", HiUtils.getForumByFid(2)!!.name), listOf(kept.threadTitle, kept.forumName))

        // Opened again without the title, as from the outbox: the draft's stays.
        val again = editor(replyToPost)
        settle()
        again.setContent("说得对，再补一句")
        again.saveDraft()
        assertEquals("周末去哪里骑车？", stored(again.draftKey)!!.threadTitle)
    }

    @Test
    fun aDraftComesBackOnlyForItsOwnPost() = runTest(dispatcher) {
        editor(reply).apply {
            settle()
            setContent("这是一条回复")
            saveDraft()
        }
        val others = listOf(
            arrayOf<Pair<String, Any?>>(ARG_MODE_KEY to PostHelper.MODE_REPLY_THREAD, ARG_FID_KEY to 2, ARG_TID_KEY to "3000002"),
            replyToPost, quote, edit, newThread,
        )
        for (args in others) {
            val other = editor(args)
            val events = events(other)
            settle()
            assertFalse(Event.DraftRestored in events)
            assertTrue(other.content.isEmpty() || other.content == "内容 1")
        }
        assertEquals("这是一条回复", editor(reply).also { settle() }.content)
    }

    @Test
    fun anEditsDraftWinsOverThePostWhicheverComesFirst() = runTest(dispatcher) {
        val text = "内容 1，改过了\n[attachimg]9000001[/attachimg]\n"
        drafts.saveDraftInBackground(
            Draft(PostHelper.MODE_EDIT_POST, 2, "3000001", "4000001", 2, 1, null, null, "主题 1，改过了", text, null, listOf(DraftImage("9000001", null))),
        )

        // The forum's editor comes after the draft.
        val gate = CompletableDeferred<Unit>()
        repository.gate = gate
        val late = editor(edit)
        settle()
        assertEquals(text, late.content)
        gate.complete(Unit)
        settle()
        assertEquals(listOf(text, "主题 1，改过了"), listOf(late.content, late.state.value.subject))
        assertTrue("the first post's subject can be changed", late.state.value.showSubject)
        late.send()

        // The forum's editor comes first (the drafts' thread answers after it here).
        repository.gate = null
        val early = editor(edit)
        settle()
        assertEquals(listOf(text, "主题 1，改过了"), listOf(early.content, early.state.value.subject))
        assertTrue(early.state.value.showSubject)
        early.send()

        // Either way the image goes with the post.
        assertEquals(listOf(listOf("9000001"), listOf("9000001")), sender.sent.map { it.info.newAttaches })
        assertEquals(listOf("主题 1，改过了", "主题 1，改过了"), sender.sent.map { it.post.subject })
    }

    @Test
    fun anEditLeftAsItWasKeepsNoDraft() = runTest(dispatcher) {
        val viewModel = editor(edit)
        settle()
        assertEquals("内容 1", viewModel.content)
        viewModel.saveDraft()
        assertNull(stored(viewModel.draftKey))

        viewModel.setContent("内容 1，改过了")
        settle()
        assertEquals("saved a moment after the change", "内容 1，改过了", stored(viewModel.draftKey)?.content)
    }

    @Test
    fun whatTheUserStartedIsNotReplacedByTheDraft() = runTest(dispatcher) {
        editor(reply).apply {
            settle()
            setContent("上次的")
            saveDraft()
        }
        settle()

        val viewModel = editor(reply)
        val events = events(viewModel)
        viewModel.setContent("这次的")
        settle()
        assertEquals("这次的", viewModel.content)
        assertFalse(Event.DraftRestored in events)
    }

    @Test
    fun uploadedImagesAreSavedWithTheirThumbnailsAndComeBackToGoWithThePost() = runTest(dispatcher) {
        val red = thumbnail(Color.RED)
        val uploaded = CompletableFuture<Unit>()
        val uploaders = UploadImgHelper.Factory { listener, uid, hash, files, original ->
            object : UploadImgHelper(ApplicationProvider.getApplicationContext(), settings, repository, ForumErrorFormatter { true }, listener, uid, hash, files, original) {
                override suspend fun upload() {
                    listener.itemComplete(files[0], 1, 0, "", "", "9000001", red)
                    uploaded.complete(Unit)
                }
            }
        }
        val first = editor(handle(reply), uploaders = uploaders)
        settle()
        first.setContent("看图")
        first.uploadImages(listOf(Uri.parse("content://media/1")))
        advanceUntilIdle()
        uploaded.get(5, TimeUnit.SECONDS)
        settle()
        assertEquals("看图\n[attachimg]9000001[/attachimg]\n", first.content)

        val saved = stored(first.draftKey)!!
        assertEquals(listOf("9000001"), saved.images.map { it.id })
        assertEquals(Color.RED, saved.images.single().thumb!!.getPixel(16, 16))

        // Opened again: the image, its thumbnail, and the text that shows it.
        val again = editor(reply)
        settle()
        assertEquals("看图\n[attachimg]9000001[/attachimg]\n", again.content)
        val image = again.state.value.images.single()
        assertEquals("9000001", image.id)
        assertEquals(Color.RED, image.thumb!!.getPixel(16, 16))
        assertEquals("图片 1", mapOf("9000001" to 1), again.state.value.imageNumbers)
        assertArrayEquals("saved again as it was", saved.images.single().data, image.data)

        // It goes with the post, as when it was uploaded.
        again.send()
        val sent = sender.sent.single()
        assertEquals(listOf("9000001"), sent.info.newAttaches)
        assertEquals("看图\n[attachimg]9000001[/attachimg]\n", sent.post.content)
    }

    @Test
    fun clearingARestoredDraftStartsAfresh() = runTest(dispatcher) {
        drafts.saveDraftInBackground(
            Draft(PostHelper.MODE_EDIT_POST, 2, "3000001", "4000001", 2, 1, null, null, "主题 2", "改了一半", "7", listOf(DraftImage("9000001", null))),
        )
        repository.types = mapOf("0" to "请选择", "7" to "数码")
        val viewModel = editor(edit)
        settle()
        assertEquals(listOf("改了一半", "主题 2", "7", 1), viewModel.state.value.let { listOf(viewModel.content, it.subject, it.typeId, it.images.size) })

        val version = viewModel.state.value.textVersion
        viewModel.clearDraft()
        assertNull(stored(viewModel.draftKey))
        // The post as the forum has it.
        assertEquals(listOf("内容 1", "主题 1", "0", 0), viewModel.state.value.let { listOf(viewModel.content, it.subject, it.typeId, it.images.size) })
        assertTrue("the text box follows", viewModel.state.value.textVersion > version)
        settle()
        assertNull("not saved again", stored(viewModel.draftKey))

        viewModel.setContent("重新写")
        settle()
        assertEquals("重新写", stored(viewModel.draftKey)?.content)

        // The draft's image no longer goes with the post, and the editor doesn't ask about it.
        viewModel.setContent("重新写好了的内容")
        viewModel.send()
        assertEquals(emptyList<String>(), viewModel.state.value.unusedImages)
        assertEquals(emptyList<String>(), sender.sent.single().info.newAttaches)
    }

    @Test
    fun clearingADraftKeepsAskingAboutTheImagesTheForumLists() = runTest(dispatcher) {
        repository.images = listOf("9000001")
        drafts.saveDraftInBackground(
            Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 3, 0, null, null, "", "看图\n[attachimg]9000001[/attachimg]\n", null, listOf(DraftImage("9000001", null))),
        )
        val viewModel = editor(reply)
        settle()
        viewModel.clearDraft()
        viewModel.setContent("重新写好了的内容")
        viewModel.send()

        assertEquals("as a fresh editor would", listOf("9000001"), viewModel.state.value.unusedImages)
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun throwingAwayDeletesTheDraftForGood() = runTest(dispatcher) {
        val viewModel = editor(reply)
        settle()
        viewModel.setContent("不要了")
        viewModel.saveDraft()
        assertEquals("不要了", stored(viewModel.draftKey)?.content)

        viewModel.setContent("不要了。")
        viewModel.discardDraft()
        // The editor closes: as it goes it would save, and the change's own save would come.
        viewModel.saveDraft()
        settle()
        assertNull(stored(viewModel.draftKey))
    }

    @Test
    fun sendingKeepsTheDraftAsSentForTheSenderToClear() = runTest(dispatcher) {
        repository.images = listOf("9000001")
        val viewModel = editor(reply)
        settle()
        viewModel.setContent("这是一条回复")
        viewModel.send()
        viewModel.keepUnusedImages()
        // The editor closes: as it goes it would save.
        viewModel.saveDraft()
        settle()

        val sent = sender.sent.single()
        assertEquals("the sender clears it once the forum takes the post", viewModel.draftKey, sent.draft?.key)
        assertEquals("the outbox keeps it as sent", sent.post.content, sent.draft?.content)
        assertEquals("kept as sent", sent.post.content, stored(viewModel.draftKey)?.content)
        assertEquals("这是一条回复\n[attachimg]9000001[/attachimg]\n", sent.post.content)
    }

    @Test
    fun theDraftGoesOnlyWhenTheForumTakesThePost() = runTest(dispatcher) {
        settings.isAddTail = false
        val posting = PostSender(repository, NoThreads(), settings, ForumErrorFormatter { true }, ThreadUpdates(), outbox(), CoroutineScope(SupervisorJob()))

        // The forum refuses: the draft is there when the editor opens again.
        repository.answer = PostResult.Refused("您两次发表间隔少于 30 秒")
        editor(handle(reply), posting).apply {
            settle()
            setContent("这是一条回复")
            send()
            saveDraft()
        }
        settle()
        assertEquals(1, repository.posts.size)
        val again = editor(handle(reply), posting)
        settle()
        assertEquals("这是一条回复", again.content)

        // The forum takes it: the draft goes.
        repository.answer = PostResult.Posted("3000001", "<html></html>")
        again.send()
        again.saveDraft()
        settle()
        assertEquals("one request for each tap", 2, repository.posts.size)
        assertNull(stored(again.draftKey))
        assertEquals("", editor(handle(reply), posting).also { settle() }.content)
    }

    @Test
    fun afterTheProcessEndsTheTextComesBackWithItsImagesAndType() = runTest(dispatcher) {
        repository.types = mapOf("0" to "请选择", "7" to "数码")
        val data = DraftImage.encode(thumbnail(Color.BLUE))
        drafts.saveDraftInBackground(
            Draft(PostHelper.MODE_NEW_THREAD, 6, null, null, 0, 0, null, null, "出一台九成新的相机", "九成新，自提\n[attachimg]9000001[/attachimg]\n", null, listOf(DraftImage("9000001", data))),
        )
        val saved = handle(newThread)
        val first = editor(saved)
        settle()
        first.chooseType("7")
        first.setContent(first.content + "再写一句")
        // The app goes to the background; then its process ends.
        first.saveDraft()
        settle()

        val again = editor(saved)
        val events = events(again)
        settle()
        assertEquals("九成新，自提\n[attachimg]9000001[/attachimg]\n再写一句", again.content)
        assertEquals(listOf("出一台九成新的相机", "7"), listOf(again.state.value.subject, again.state.value.typeId))
        assertEquals(Color.BLUE, again.state.value.images.single().thumb!!.getPixel(16, 16))
        assertEquals("图片 1", mapOf("9000001" to 1), again.state.value.imageNumbers)
        assertFalse("nothing to tell: the editor is as the user left it", Event.DraftRestored in events)
        again.send()
        assertEquals(listOf("9000001"), sender.sent.single().info.newAttaches)
        assertEquals("7", sender.sent.single().post.typeid)

        // The user swiped the app away instead: the editor opens afresh, from the draft.
        val reopened = editor(newThread)
        val reopenedEvents = events(reopened)
        settle()
        assertEquals("九成新，自提\n[attachimg]9000001[/attachimg]\n再写一句", reopened.content)
        assertEquals(listOf("出一台九成新的相机", "7", "9000001"), reopened.state.value.let { listOf(it.subject, it.typeId, it.images.single().id) })
        assertTrue(Event.DraftRestored in reopenedEvents)
    }

    private fun outbox() = OutboxRepository(OutboxDao(ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings())), repository, NoForumPages, NoForumPages, drafts, settings, dispatcher)

    private data class Sent(val mode: Int, val info: PrePostInfoBean, val post: PostBean, val draft: Draft?)

    private class FakeSender : EditorSender {
        val sent = mutableListOf<Sent>()
        override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
            sent += Sent(mode, requireNotNull(info), post, draft)
        }
    }

    /** The forum's editors: an edit of post 1 of thread 3000001, and the account's unused [images]. */
    private class FakePostRepository : PostRepository {
        var images = emptyList<String>()
        var types = emptyMap<String, String>()

        /** Holds the editor back until it completes. */
        var gate: CompletableDeferred<Unit>? = null
        var answer: PostResult = PostResult.Refused(null)
        val posts = mutableListOf<PostForm>()

        override suspend fun editor(kind: EditorKind): EditorPage {
            gate?.await()
            val editing = kind is EditorKind.Edit
            val quoting = kind is EditorKind.Quote || kind is EditorKind.ReplyToPost
            return EditorPage(
                "f", if (editing) "内容 1" else if (quoting) "[quote]q[/quote]" else null, "100001", "h", if (editing) "主题 1" else null,
                true, null, null, null, null, images, emptyList(), types, types.keys.firstOrNull(),
            )
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
            posts += form
            return answer
        }
    }

    /** No thread pages: after a post, the sender goes on without one. */
    private class NoThreads : ThreadRepository {
        override suspend fun page(tid: String, page: Int, authorId: String?) = throw UnsupportedOperationException()
        override suspend fun lastPage(tid: String) = throw UnsupportedOperationException()
        override suspend fun pageOfPost(pid: String, tid: String?) = throw UnsupportedOperationException()
        override suspend fun authorId(tid: String) = throw UnsupportedOperationException()
        override suspend fun read(html: String, tid: String?) = throw UnsupportedOperationException()
        override suspend fun warnings(tid: String, uid: String) = throw UnsupportedOperationException()
        override suspend fun savedPage(tid: String, page: Int, authorId: String?) = throw UnsupportedOperationException()
        override suspend fun savedLastPage(tid: String) = throw UnsupportedOperationException()
        override suspend fun savedPageOfPost(pid: String, tid: String?) = throw UnsupportedOperationException()
    }
}
