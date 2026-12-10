package com.lichader.hipdanext.ui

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
import com.lichader.hipdanext.forum.ForumConfig
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.forum.http.ForumTransport
import com.lichader.hipdanext.forum.post.HiPdaPostApi
import com.lichader.hipdanext.forum.session.SessionGuard
import com.lichader.hipdanext.forum.session.SessionRenewer
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import com.lichader.hipdanext.ui.PostViewModel.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.awt.image.BufferedImage
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** The post editor against a fake forum and a fake sender: nothing here reaches the forum. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class PostViewModelTest {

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
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
        Dispatchers.resetMain()
        // The wait between posts is the app's; other tests start without one.
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    private fun viewModel(
        mode: Int,
        vararg args: Pair<String, Any?>,
        uploaders: UploadImgHelper.Factory = UploadImgHelper.Factory { _, _, _, _, _ -> error("not used") },
    ) = PostViewModel(
        SavedStateHandle(mapOf(PostActivity.ARG_MODE_KEY to mode, PostActivity.ARG_PARENT_ID to "parent") + args),
        repository, ForumErrorFormatter { true }, uploaders, sender, drafts, settings,
    )

    /** The events of [viewModel], as they come. */
    private fun TestScope.events(viewModel: PostViewModel): List<Event> =
        mutableListOf<Event>().also { events -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) } }

    @Test
    fun aReplySendsTheTextToTheThread() = runTest(dispatcher) {
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PAGE_KEY to 3)
        val events = events(viewModel)
        advanceUntilIdle()
        viewModel.setContent("这是一条回复")
        viewModel.send()

        val (parent, mode, _, post) = sender.sent.single()
        assertEquals("parent", parent)
        assertEquals(PostHelper.MODE_REPLY_THREAD, mode)
        assertEquals(listOf("3000001", 3, 2, "这是一条回复", false), listOf(post.tid, post.page, post.fid, post.content, post.isDelete))
        assertEquals(EditorKind.Reply("3000001"), repository.kinds.single())
        advanceUntilIdle()
        assertEquals(Event.Sent, events.last())
    }

    @Test
    fun aReplyToAPostAndAQuoteSendTheirPost() = runTest(dispatcher) {
        for (mode in listOf(PostHelper.MODE_REPLY_POST, PostHelper.MODE_QUOTE_POST)) {
            val viewModel = viewModel(
                mode, PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PID_KEY to "4000001",
                PostActivity.ARG_FLOOR_KEY to 5, PostActivity.ARG_FLOOR_AUTHOR_KEY to "user_1", PostActivity.ARG_QUOTE_TEXT_KEY to "内容 5",
            )
            advanceUntilIdle()
            assertEquals("内容 5", viewModel.state.value.quote)
            assertEquals("the quote is the forum's, not the text's", "", viewModel.content)
            viewModel.setContent("说得对说得对")
            viewModel.send()
        }

        assertEquals(listOf(EditorKind.ReplyToPost("3000001", "4000001"), EditorKind.Quote("3000001", "4000001")), repository.kinds)
        assertEquals(listOf(PostHelper.MODE_REPLY_POST, PostHelper.MODE_QUOTE_POST), sender.sent.map { it.mode })
        for ((_, _, info, post) in sender.sent) {
            assertEquals(listOf("3000001", "4000001", 5, "说得对说得对"), listOf(post.tid, post.pid, post.floor, post.content))
            assertEquals("[quote]q[/quote]", info.quoteText)
        }
    }

    @Test
    fun aNewThreadSendsItsSubjectAndType() = runTest(dispatcher) {
        repository.types = mapOf("0" to "请选择", "7" to "数码")
        val viewModel = viewModel(PostHelper.MODE_NEW_THREAD, PostActivity.ARG_FID_KEY to 2)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.showSubject)
        assertEquals(repository.types, viewModel.state.value.types)

        viewModel.setSubject("新帖子的主题")
        viewModel.chooseType("7")
        viewModel.setContent("新帖子的内容")
        viewModel.send()

        val (_, mode, _, post) = sender.sent.single()
        assertEquals(PostHelper.MODE_NEW_THREAD, mode)
        assertEquals(listOf(2, "新帖子的主题", "7", "新帖子的内容"), listOf(post.fid, post.subject, post.typeid, post.content))
    }

    @Test
    fun anEditStartsFromThePostAndCanDeleteIt() = runTest(dispatcher) {
        repository.text = "内容 1"
        repository.subject = "主题 1"
        repository.deletable = true
        val args = arrayOf(
            PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PID_KEY to "4000001",
            PostActivity.ARG_PAGE_KEY to 1, PostActivity.ARG_FLOOR_KEY to 1,
        )
        val viewModel = viewModel(PostHelper.MODE_EDIT_POST, *args)
        advanceUntilIdle()
        assertEquals("内容 1", viewModel.content)
        assertEquals("主题 1", viewModel.state.value.subject)
        assertTrue("the first post's subject can be changed", viewModel.state.value.showSubject)
        assertTrue(viewModel.state.value.deletable)
        assertEquals("an edit is not a new post", 0, viewModel.state.value.waitSeconds)

        viewModel.setContent("内容 1，改过了")
        viewModel.send()
        viewModel(PostHelper.MODE_EDIT_POST, *args).apply {
            advanceUntilIdle()
            send(delete = true)
        }

        assertEquals(EditorKind.Edit(2, "3000001", "4000001"), repository.kinds.first())
        val (edit, delete) = sender.sent
        assertEquals(PostHelper.MODE_EDIT_POST, edit.mode)
        assertEquals(listOf("3000001", "4000001", 1, "主题 1", "内容 1，改过了", false), listOf(edit.post.tid, edit.post.pid, edit.post.page, edit.post.subject, edit.post.content, edit.post.isDelete))
        assertTrue(delete.post.isDelete)
    }

    @Test
    fun deletingAnEditedPostNeedsNoChecksOfItsText() = runTest(dispatcher) {
        repository.text = "内容 1"
        repository.subject = "主题 1"
        repository.deletable = true
        val viewModel = viewModel(
            PostHelper.MODE_EDIT_POST, PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PID_KEY to "4000001",
            PostActivity.ARG_PAGE_KEY to 1, PostActivity.ARG_FLOOR_KEY to 1,
        )
        val events = events(viewModel)
        advanceUntilIdle()
        viewModel.setSubject("")
        viewModel.setContent("")

        viewModel.send(delete = true)

        assertTrue(sender.sent.single().post.isDelete)
        advanceUntilIdle()
        assertEquals(listOf(Event.Sent), events)
    }

    @Test
    fun aPostIsSentOnceHoweverOftenSendIsTapped() = runTest(dispatcher) {
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001")
        advanceUntilIdle()
        viewModel.setContent("这是一条回复")
        viewModel.send()
        viewModel.send()
        assertEquals(1, sender.sent.size)

        // The same for the choice about images the text left out.
        repository.images = listOf("9000001")
        val withImages = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000002")
        advanceUntilIdle()
        withImages.setContent("这是一条回复")
        withImages.send()
        withImages.keepUnusedImages()
        withImages.keepUnusedImages()
        withImages.discardUnusedImages()
        withImages.send()
        assertEquals(2, sender.sent.size)
    }

    @Test
    fun anEditorWithoutTheIdsToUploadWithUploadsNothing() = runTest(dispatcher) {
        repository.uid = null
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001", uploaders = { _, _, _, _, _ -> error("no upload") })
        val events = events(viewModel)
        advanceUntilIdle()

        viewModel.uploadImages(listOf(Uri.parse("content://media/1")))

        assertEquals("论坛没有给出上传图片所需的信息，无法上传", (events.last() as Event.Message).text)
        assertNull(viewModel.state.value.upload)
    }

    @Test
    fun anEditNumbersThePostsImagesAsItsTextHasThemAndSendsTheirCodesAsTheyWere() = runTest(dispatcher) {
        val text = "看图\n[attachimg]8000002[/attachimg]\n[img]https://x/1.jpg[/img]\n[attachimg]8000001[/attachimg]\n再看一次[attachimg]8000002[/attachimg]"
        repository.text = text
        val viewModel = viewModel(
            PostHelper.MODE_EDIT_POST, PostActivity.ARG_FID_KEY to 2, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PID_KEY to "4000001",
        )
        advanceUntilIdle()
        assertEquals(mapOf("8000002" to 1, "8000001" to 2), viewModel.state.value.imageNumbers)

        viewModel.send()
        assertEquals("the codes go as they came", text, sender.sent.single().post.content)
    }

    @Test
    fun aPostTheForumWouldRefuseIsNotSent() = runTest(dispatcher) {
        repository.types = mapOf("0" to "请选择", "7" to "数码")
        val viewModel = viewModel(PostHelper.MODE_NEW_THREAD, PostActivity.ARG_FID_KEY to 6)
        val events = events(viewModel)
        viewModel.send()
        advanceUntilIdle()
        viewModel.send()
        viewModel.setSubject("新帖子的主题")
        viewModel.send()
        viewModel.chooseType("7")
        viewModel.setSubject("短")
        viewModel.send()
        viewModel.setSubject("新帖子的主题")
        viewModel.setContent("短")
        viewModel.send()
        advanceUntilIdle()

        assertTrue(sender.sent.isEmpty())
        assertEquals(
            listOf("请等待信息收集结束再发送", "B&S版发帖必须指定分类", "B&S版发帖必须指定分类", "主题字数必须大于 5", "帖子内容字数必须大于 5"),
            events.filterIsInstance<Event.Message>().map { it.text },
        )
    }

    @Test
    fun uploadedImagesTheTextLeftOutAreKeptOrDropped() = runTest(dispatcher) {
        repository.images = listOf("9000001")
        val keep = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001")
        advanceUntilIdle()
        keep.setContent("这是一条回复")
        keep.send()
        assertEquals(listOf("9000001"), keep.state.value.unusedImages)
        assertTrue("asked first", sender.sent.isEmpty())
        keep.keepUnusedImages()

        val drop = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001")
        advanceUntilIdle()
        drop.setContent("这是一条回复")
        drop.send()
        drop.discardUnusedImages()

        val (kept, dropped) = sender.sent
        assertEquals("这是一条回复\n[attachimg]9000001[/attachimg]\n", kept.post.content)
        assertEquals(listOf("9000001"), kept.info.newAttaches)
        assertEquals("这是一条回复", dropped.post.content)
        assertEquals(listOf("9000001"), dropped.info.deleteAttaches)
    }

    @Test
    fun theForumsWaitHoldsTheNextPost() = runTest(dispatcher) {
        PostHelper.markPosted()
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001")
        runCurrent()
        assertTrue(viewModel.state.value.waitSeconds in 29..30)
        advanceTimeBy(31_000)
        assertEquals(0, viewModel.state.value.waitSeconds)
    }

    @Test
    fun theEditorOrWhyNot() = runTest(dispatcher) {
        repository.error = ForumException.RealNameRequired()
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001")
        val events = events(viewModel)
        advanceUntilIdle()
        assertEquals("需要通过网页完成实名验证才可以发帖", (events.single() as Event.LoadFailed).message)

        repository.error = null
        viewModel.load()
        advanceUntilIdle()
        assertEquals("收集信息成功", (events.last() as Event.Message).text)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun draftsAreSavedAndAnEarlierOneComesBack() = runTest(dispatcher) {
        val earlier = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000002")
        earlier.setContent("上次没发出去的草稿")
        earlier.saveDraft()

        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_TEXT_KEY to "这次")
        advanceUntilIdle()
        viewModel.showDrafts()
        // Drafts are read and written in the background, one at a time; what was read comes on the main thread.
        drafts.deleteDraftInBackground("waiting").get()
        ShadowLooper.idleMainLooper()
        val offered = viewModel.state.value.drafts!!
        assertEquals(listOf("上次没发出去的草稿"), offered.map { it.content })

        val version = viewModel.state.value.textVersion
        viewModel.restoreDraft(offered.single().content)
        assertEquals("这次\n上次没发出去的草稿", viewModel.content)
        assertEquals("the cursor goes to the end", viewModel.content.length, viewModel.cursor)
        assertTrue("the text box follows", viewModel.state.value.textVersion > version)
        assertNull(viewModel.state.value.drafts)
    }

    @Test
    fun theTextAndSubjectSurviveTheProcess() = runTest(dispatcher) {
        val saved = SavedStateHandle(mapOf(PostActivity.ARG_MODE_KEY to PostHelper.MODE_NEW_THREAD, PostActivity.ARG_FID_KEY to 2))
        val first = PostViewModel(saved, repository, ForumErrorFormatter { true }, { _, _, _, _, _ -> error("not used") }, sender, drafts, settings)
        first.setSubject("新帖子的主题")
        first.setContent("写到一半")
        first.setCursor(2)

        val again = PostViewModel(saved, repository, ForumErrorFormatter { true }, { _, _, _, _, _ -> error("not used") }, sender, drafts, settings)
        assertEquals(listOf("新帖子的主题", "写到一半", 2), listOf(again.state.value.subject, again.content, again.cursor))
    }

    @Test
    fun imagesUploadOneByOneIntoTheText() = runTest(dispatcher) {
        val uris = listOf(Uri.parse("content://media/1"), Uri.parse("content://media/2"))
        val viewModel = viewModel(PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_TID_KEY to "3000001", uploaders = { listener, uid, hash, files, original ->
            assertEquals("压缩 by default", listOf("100001", "h", files.toList(), false), listOf(uid, hash, uris, original))
            val entry = SingletonEntryPoint.get()
            object : UploadImgHelper(ApplicationProvider.getApplicationContext(), entry.settings(), repository, ForumErrorFormatter { true }, listener, uid, hash, files, original) {
                override suspend fun upload() {
                    listener.updateProgress(2, 0, -1)
                    listener.itemComplete(files[0], 2, 0, "", "", "9000001", null)
                    listener.updateProgress(2, 1, -1)
                    listener.itemComplete(files[1], 2, 1, "无效上传图片ID", "原图限制", null, null)
                }
            }
        })
        val events = events(viewModel)
        assertFalse("not before the forum's editor", viewModel.canUploadImages())
        advanceUntilIdle()
        assertTrue(viewModel.canUploadImages())
        viewModel.setContent("看图")
        viewModel.setCursor(2)

        viewModel.uploadImages(uris)
        val deadline = System.currentTimeMillis() + 5000
        while (viewModel.state.value.upload != null && System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            Thread.sleep(10)
        }

        assertEquals(listOf("9000001"), viewModel.state.value.images.map { it.id })
        assertEquals("看图\n[attachimg]9000001[/attachimg]\n", viewModel.content)
        assertEquals("图片 1", mapOf("9000001" to 1), viewModel.state.value.imageNumbers)
        val failed = events.filterIsInstance<Event.UploadFailed>().single()
        assertEquals(listOf("图片上传失败：无效上传图片ID", "原图限制"), listOf(failed.message, failed.detail))
        assertEquals(listOf(uris[1]), viewModel.state.value.failedImages.map { it.uri })

        viewModel.uploadImages(uris.take(1))
        assertEquals("选择的图片重复", (events.last() as Event.Message).text)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aFailedImageIsUploadedAgainOnceWhenTapped() = runTest(dispatcher) {
        // The real upload against a fake forum: the first request fails, the one 重试 sends is taken.
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(502))
        server.enqueue(MockResponse().setBody("DISCUZUPLOAD|0|9000002|1"))
        server.start()
        val client = OkHttpClient()
        val config = object : ForumConfig {
            override val forumServer = server.url("/").toString().removeSuffix("/")
            override val userAgent = "hipda-next test"
            override val sessionKey: String? = null
        }
        val transport = ForumTransport(client, config)
        val api = HiPdaPostApi(HiPdaEndpoints(config), transport, SessionGuard(transport, SessionRenewer { error("the session is valid") }))
        val forum = object : PostRepository by repository {
            override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) =
                api.uploadImage(uid, hash, fileName, mimeType, bytes)
        }
        val image = File.createTempFile("photo", ".png").apply {
            assertTrue(ImageIO.write(BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB), "png", this))
            deleteOnExit()
        }
        val uri = Uri.fromFile(image)
        val originals = mutableListOf<Boolean>()
        val viewModel = PostViewModel(
            SavedStateHandle(mapOf(PostActivity.ARG_MODE_KEY to PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_PARENT_ID to "parent", PostActivity.ARG_TID_KEY to "3000001")),
            repository, ForumErrorFormatter { true },
            { listener, uid, hash, files, original ->
                originals += original
                UploadImgHelper(ApplicationProvider.getApplicationContext(), settings, forum, ForumErrorFormatter { true }, listener, uid, hash, files, original)
            },
            sender, drafts, settings,
        )
        val events = events(viewModel)
        advanceUntilIdle()

        try {
            viewModel.uploadImages(listOf(uri))
            uploaded(viewModel)
            assertEquals(listOf(uri), viewModel.state.value.failedImages.map { it.uri })
            assertTrue(events.last() is Event.UploadFailed)
            assertEquals("nothing is sent again by itself", 1, server.requestCount)

            viewModel.setOriginalImages(true)
            assertTrue("the choice is kept for the next post", settings.isUploadOriginal)
            viewModel.retryImage(uri)
            uploaded(viewModel)

            assertEquals(2, server.requestCount)
            assertEquals(listOf(false, true), originals)
            assertEquals(emptyList<Uri>(), viewModel.state.value.failedImages.map { it.uri })
            assertEquals(listOf("9000002"), viewModel.state.value.images.map { it.id })
            assertEquals("[attachimg]9000002[/attachimg]\n", viewModel.content)

            viewModel.retryImage(uri)
            assertEquals("an image that went up is not sent again", 2, server.requestCount)
        } finally {
            settings.isUploadOriginal = false
            server.shutdown()
            client.dispatcher.executorService.shutdown()
        }
    }

    /** Waits for the upload going on, which runs on its own thread, to end. */
    private fun TestScope.uploaded(viewModel: PostViewModel) {
        val deadline = System.currentTimeMillis() + 10000
        do {
            advanceUntilIdle()
            Thread.sleep(10)
        } while (viewModel.state.value.upload != null && System.currentTimeMillis() < deadline)
        advanceUntilIdle()
    }

    private data class Sent(val parent: String, val mode: Int, val info: PrePostInfoBean, val post: PostBean, val draft: String?)

    private class FakeSender : EditorSender {
        val sent = mutableListOf<Sent>()
        override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
            sent += Sent(sessionId, mode, requireNotNull(info), post, draft?.key)
        }
    }

    private class FakePostRepository : PostRepository {
        val kinds = mutableListOf<EditorKind>()
        var error: Exception? = null
        var text: String? = null
        var subject: String? = null
        var deletable = false
        var images = emptyList<String>()
        var types = emptyMap<String, String>()

        /** The account's ID that the editor gives to upload images with. */
        var uid: String? = "100001"

        override suspend fun editor(kind: EditorKind): EditorPage {
            kinds += kind
            error?.let { throw it }
            val quoting = kind is EditorKind.Quote || kind is EditorKind.ReplyToPost
            return EditorPage(
                "f", if (quoting) "[quote]q[/quote]" else text, uid, "h", subject, deletable, null, null, null, null,
                images, emptyList(), types, types.keys.firstOrNull(),
            )
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = throw UnsupportedOperationException("never posts")
    }
}
