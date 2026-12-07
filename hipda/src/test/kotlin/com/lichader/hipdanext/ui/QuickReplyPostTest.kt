package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.UploadImgHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_CONTINUED_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FID_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FLOOR_AUTHOR_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_FLOOR_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_MODE_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PAGE_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PARENT_ID
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_PID_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_QUICK_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_QUOTE_TEXT_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_TEXT_KEY
import com.lichader.hipdanext.ui.PostActivity.Companion.ARG_TID_KEY
import com.lichader.hipdanext.ui.PostViewModel.Event
import com.lichader.hipdanext.ui.smiley.SmileySpans
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The quick-reply bar's post is the editor's own ([PostViewModel] with `ARG_QUICK_KEY`): the same checks, draft and
 * sending, except that the forum's editor loads only to upload images or to send. A fake forum and the real drafts
 * database; nothing here reaches the forum.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuickReplyPostTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePostRepository()
    private val sender = FakeSender()
    private val settings = SingletonEntryPoint.get().settings()
    private val drafts = ContentDao(ContentDBHelper(ApplicationProvider.getApplicationContext()), settings)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        drained()
        Dispatchers.resetMain()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
        SmileySpans.recycleThumbnails()
    }

    // The three replies the thread starts, as the thread's actions make their arguments.
    private val reply = arrayOf<Pair<String, Any?>>(ARG_MODE_KEY to PostHelper.MODE_REPLY_THREAD, ARG_FID_KEY to 2, ARG_TID_KEY to "3000001", ARG_PAGE_KEY to 3)
    private val replyToPost = aboutPost(PostHelper.MODE_REPLY_POST)
    private val quote = aboutPost(PostHelper.MODE_QUOTE_POST)

    private fun aboutPost(mode: Int) = arrayOf<Pair<String, Any?>>(
        ARG_MODE_KEY to mode, ARG_FID_KEY to 2, ARG_TID_KEY to "3000001", ARG_PID_KEY to "4000005", ARG_PAGE_KEY to -1,
        ARG_FLOOR_KEY to 5, ARG_FLOOR_AUTHOR_KEY to "user_1", ARG_QUOTE_TEXT_KEY to "内容 5",
    )

    private fun editor(args: Array<Pair<String, Any?>>, vararg more: Pair<String, Any?>, uploaders: UploadImgHelper.Factory = noUploads) =
        PostViewModel(SavedStateHandle(mapOf(ARG_PARENT_ID to "parent", *args, *more)), repository, ForumErrorFormatter { true }, uploaders, sender, drafts, settings)

    private fun quick(args: Array<Pair<String, Any?>>, uploaders: UploadImgHelper.Factory = noUploads) = editor(args, ARG_QUICK_KEY to true, uploaders = uploaders)

    private val noUploads = UploadImgHelper.Factory { _, _, _, _, _ -> error("not used") }

    private fun TestScope.events(viewModel: PostViewModel): List<Event> =
        mutableListOf<Event>().also { events -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) } }

    private fun drained() {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
    }

    private fun TestScope.settle() {
        advanceUntilIdle()
        drained()
        advanceUntilIdle()
        drained()
    }

    private fun stored(key: String): Draft? {
        drained()
        return drafts.readDraft(key)
    }

    /** An uploader that uploads each image as [id], with a red thumbnail. */
    private fun uploadsAs(id: String) = UploadImgHelper.Factory { listener, uid, hash, files, original ->
        object : UploadImgHelper(ApplicationProvider.getApplicationContext(), settings, repository, ForumErrorFormatter { true }, listener, uid, hash, files, original) {
            override fun upload() {
                repository.uploads += "$uid/$hash"
                listener.itemComplete(files[0], 1, 0, "", "", id, Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) })
                uploaded.complete(Unit)
            }
        }
    }

    private var uploaded = CompletableFuture<Unit>()

    /** Picks an image for [viewModel], and waits until it is uploaded, which happens off the main thread. */
    private fun TestScope.upload(viewModel: PostViewModel) {
        uploaded = CompletableFuture()
        viewModel.uploadImages(listOf(Uri.parse("content://media/1")))
        advanceUntilIdle()
        uploaded.get(5, TimeUnit.SECONDS)
        settle()
    }

    @Test
    fun openingTheBarAsksTheForumNothing() = runTest(dispatcher) {
        for (args in listOf(reply, replyToPost, quote)) {
            val viewModel = quick(args)
            settle()
            viewModel.setContent("写了一半")
            assertTrue("images can be picked at once", viewModel.canUploadImages())
            settle()
            assertFalse(viewModel.state.value.loading)
        }
        assertEquals(emptyList<EditorKind>(), repository.editors)
        // The editor, by contrast, loads the forum's editor as it opens.
        editor(reply)
        settle()
        assertEquals(1, repository.editors.size)
    }

    @Test
    fun theBarSendsWhatTheEditorSendsForTheSameTargetAndText() = runTest(dispatcher) {
        for (args in listOf(reply, replyToPost, quote)) {
            sender.sent.clear()
            repository.editors.clear()
            val text = "同一段回复的文字，模式 ${args[0].second}"

            val full = editor(args)
            settle()
            full.setContent(text)
            full.send()
            settle()

            val bar = quick(args)
            val events = events(bar)
            settle()
            bar.setContent(text)
            bar.send()
            settle()

            assertEquals("the editor loads its editor as it opens, the bar as it sends: once each", 2, repository.editors.size)
            assertEquals("the same editor", repository.editors[0], repository.editors[1])
            assertTrue(Event.Sent in events)
            val (fromEditor, fromBar) = sender.sent
            assertEquals(fromEditor.mode, fromBar.mode)
            assertEquals(describe(fromEditor.post), describe(fromBar.post))
            assertEquals(describe(fromEditor.info), describe(fromBar.info))
            assertEquals("the same draft, for the outbox", fromEditor.draft, fromBar.draft)
            assertEquals(Draft.key(fromEditor.mode, 2, "3000001", fromEditor.post.pid), fromBar.draft?.key)
        }
    }

    private fun describe(post: PostBean) =
        listOf(post.content, post.tid, post.page, post.pid, post.fid, post.typeid, post.subject, post.floor, post.isDelete, post.poll)

    private fun describe(info: PrePostInfoBean) =
        listOf(info.formhash, info.text, info.quoteText, info.uid, info.hash, info.noticeAuthor, info.noticeAuthorMsg, info.newAttaches, info.deleteAttaches)

    @Test
    fun aPostTooShortToSendAsksTheForumNothing() = runTest(dispatcher) {
        val bar = quick(replyToPost)
        val events = events(bar)
        settle()
        bar.setContent("短")
        bar.send()
        settle()
        assertTrue(Event.Message("帖子内容字数必须大于 5") in events)
        assertEquals(emptyList<EditorKind>(), repository.editors)
        assertTrue(sender.sent.isEmpty())
    }

    @Test
    fun whenTheEditorFailsToLoadNothingIsSentAndTheNextTapTriesOnceMore() = runTest(dispatcher) {
        repository.failing = true
        val bar = quick(reply)
        val events = events(bar)
        settle()
        bar.setContent("这是一条回复")
        bar.send()
        settle()
        assertEquals("one try, no retries", 1, repository.editors.size)
        assertTrue(events.any { it is Event.LoadFailed })
        assertTrue(sender.sent.isEmpty())
        assertFalse(bar.state.value.loading)

        repository.failing = false
        bar.send()
        settle()
        assertEquals(2, repository.editors.size)
        assertEquals("这是一条回复", sender.sent.single().post.content)
    }

    @Test
    fun imagesUploadOnceTheEditorHasLoadedAndGoWithThePost() = runTest(dispatcher) {
        val bar = quick(reply, uploadsAs("9000002"))
        settle()
        bar.setContent("看图")
        upload(bar)
        assertEquals("the editor loads for the upload", 1, repository.editors.size)
        assertEquals("with the editor's upload token", listOf("100001/h"), repository.uploads)
        assertEquals("看图\n[attachimg]9000002[/attachimg]\n", bar.content)

        bar.send()
        settle()
        assertEquals("and is not loaded again to send", 1, repository.editors.size)
        val sent = sender.sent.single()
        assertEquals(listOf("9000002"), sent.info.newAttaches)
        assertEquals(listOf("9000002"), sent.draft?.images?.map { it.id })
    }

    @Test
    fun crossingOutTheFloorMovesTheTextAndImagesToAReplyToTheThread() = runTest(dispatcher) {
        // An older draft of the reply to the thread, which the moved text replaces.
        quick(reply).apply {
            settle()
            setContent("以前写给楼主的")
            saveDraft()
        }
        val floor = quick(replyToPost, uploadsAs("9000003"))
        settle()
        floor.setContent("写给五楼的")
        upload(floor)
        floor.saveDraft()
        assertEquals("写给五楼的\n[attachimg]9000003[/attachimg]\n", stored(floor.draftKey)?.content)

        // As the bar does it: the reply to the thread takes the post over as it is made.
        val thread = quick(reply)
        val events = events(thread)
        thread.takeOver(floor.content, floor.state.value.images)
        floor.discardDraft()
        floor.saveDraft()
        settle()

        assertNull("the floor's draft goes", stored(floor.draftKey))
        assertEquals("写给五楼的\n[attachimg]9000003[/attachimg]\n", thread.content)
        assertEquals(listOf("9000003"), thread.state.value.images.map { it.id })
        assertFalse("the older draft doesn't come back over it", Event.DraftRestored in events)
        val saved = stored(thread.draftKey)!!
        assertEquals("写给五楼的\n[attachimg]9000003[/attachimg]\n", saved.content)
        assertEquals(listOf("9000003"), saved.images.map { it.id })
        assertEquals(PostHelper.MODE_REPLY_THREAD, saved.mode)

        thread.send()
        settle()
        val sent = sender.sent.single()
        assertEquals(PostHelper.MODE_REPLY_THREAD, sent.mode)
        assertEquals(listOf("9000003"), sent.info.newAttaches)
    }

    @Test
    fun expandingHandsTheTextAndImagesToTheEditor() = runTest(dispatcher) {
        val bar = quick(quote, uploadsAs("9000004"))
        settle()
        bar.setContent("引用了再说")
        upload(bar)
        bar.handOver()
        // The bar goes after the editor has opened, and must not save over what the editor writes.
        bar.setContent("这句不算")
        bar.saveDraft()
        settle()
        assertEquals("引用了再说\n[attachimg]9000004[/attachimg]\n", stored(bar.draftKey)?.content)

        val full = editor(quote, ARG_TEXT_KEY to "引用了再说\n[attachimg]9000004[/attachimg]\n", ARG_CONTINUED_KEY to true)
        val events = events(full)
        settle()
        assertEquals("引用了再说\n[attachimg]9000004[/attachimg]\n", full.content)
        assertEquals(listOf("9000004"), full.state.value.images.map { it.id })
        assertEquals(Color.RED, full.state.value.images.single().thumb!!.getPixel(16, 16))
        assertFalse("nothing to tell: it goes on from the bar", Event.DraftRestored in events)
        assertEquals(listOf(5, "user_1", "内容 5"), full.state.value.let { listOf(it.floor, it.floorAuthor, it.quote) })

        full.send()
        settle()
        assertEquals(listOf("9000004"), sender.sent.single().info.newAttaches)
        assertEquals(PostHelper.MODE_QUOTE_POST, sender.sent.single().mode)
    }

    private data class Sent(val mode: Int, val info: PrePostInfoBean, val post: PostBean, val draft: Draft?)

    private class FakeSender : EditorSender {
        val sent = mutableListOf<Sent>()
        override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
            sent += Sent(mode, requireNotNull(info), post, draft)
        }
    }

    /** The forum's editors, each asked for kept in [editors]; [failing] makes them fail. */
    private class FakePostRepository : PostRepository {
        val editors = mutableListOf<EditorKind>()
        val uploads = mutableListOf<String>()
        var failing = false

        override suspend fun editor(kind: EditorKind): EditorPage {
            editors += kind
            if (failing) throw ForumException.Server("论坛出错")
            val quoting = kind is EditorKind.Quote || kind is EditorKind.ReplyToPost
            return EditorPage(
                "f", if (quoting) "[quote]内容 5[/quote]" else null, "100001", "h", null, false, null,
                if (quoting) "r|200001|[i]user_1[/i]" else null, if (quoting) "内容 5" else null, if (quoting) "内容" else null,
                emptyList(), emptyList(), emptyMap(), null,
            )
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = error("the fake sender sends")
    }
}
