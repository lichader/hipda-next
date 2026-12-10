package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostHelper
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
import com.lichader.hipdanext.ui.PostViewModel.Event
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * The editor when the session has expired while writing: the login sheet over it, the post kept, and nothing sent
 * again until the user sends it. A fake forum and sender, the real drafts database; nothing here reaches the forum.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SessionExpiredEditorTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePostRepository()
    private val sender = FakeSender()
    private val settings = SingletonEntryPoint.get().settings()
    private val drafts = ContentDao(ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings()), settings)

    private val reply = arrayOf<Pair<String, Any?>>(
        PostActivity.ARG_MODE_KEY to PostHelper.MODE_REPLY_THREAD, PostActivity.ARG_FID_KEY to 2,
        PostActivity.ARG_TID_KEY to "3000001", PostActivity.ARG_PAGE_KEY to 3,
    )

    /** What a thread passes to go on with a post the forum answered logged out ([PostActivity.afterSessionExpired]). */
    private val expired = arrayOf<Pair<String, Any?>>(PostActivity.ARG_SESSION_EXPIRED to true, PostActivity.ARG_CONTINUED_KEY to true)

    private val written = Draft(PostHelper.MODE_REPLY_THREAD, 2, "3000001", null, 3, 0, null, null, "", "写到一半登录过期了", null, emptyList())

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() {
        drafts.deleteDraftInBackground(written.key).get(5, TimeUnit.SECONDS)
        Dispatchers.resetMain()
        PostHelper::class.java.getDeclaredField("LAST_POST_TIME").apply { isAccessible = true }.setLong(null, 0)
    }

    private fun handle(vararg args: Pair<String, Any?>) = SavedStateHandle(mapOf(PostActivity.ARG_PARENT_ID to "parent", *args))

    private fun editor(saved: SavedStateHandle) =
        PostViewModel(saved, repository, ForumErrorFormatter { true }, { _, _, _, _, _ -> error("not used") }, sender, drafts, settings)

    private fun TestScope.events(viewModel: PostViewModel): List<Event> =
        mutableListOf<Event>().also { events -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) } }

    /** Waits until the drafts' own thread has done all it was given. */
    private fun drained() {
        drafts.deleteDraftInBackground("nothing").get(5, TimeUnit.SECONDS)
    }

    private fun TestScope.settle() {
        advanceUntilIdle()
        drained()
        advanceUntilIdle()
    }

    @Test
    fun theReopenedEditorAsksToLogInWithThePostAsItWasAndSendsNothingByItself() = runTest(dispatcher) {
        drafts.saveDraftInBackground(written).get(5, TimeUnit.SECONDS)
        val editor = editor(handle(*reply, *expired))
        val events = events(editor)
        settle()

        assertTrue("the login sheet", editor.state.value.sessionExpired)
        assertEquals("写到一半登录过期了", editor.content)
        assertEquals("nothing is asked of the forum before the login", emptyList<EditorKind>(), repository.kinds)
        assertFalse("the sheet says the draft is kept, not the editor", Event.DraftRestored in events)

        editor.loggedIn()
        settle()

        assertFalse(editor.state.value.sessionExpired)
        assertEquals("the forum's editor, for the new session", listOf(EditorKind.Reply("3000001")), repository.kinds)
        assertEquals("写到一半登录过期了", editor.content)
        assertEquals("not sent again by itself", 0, sender.sent.size)

        // The user sends it again.
        editor.send()
        assertEquals("写到一半登录过期了", sender.sent.single().content)
    }

    @Test
    fun closingTheSheetLeavesTheEditorAsItIs() = runTest(dispatcher) {
        drafts.saveDraftInBackground(written).get(5, TimeUnit.SECONDS)
        val editor = editor(handle(*reply, *expired))
        settle()

        editor.closeLogin()
        settle()

        assertFalse(editor.state.value.sessionExpired)
        assertEquals("写到一半登录过期了", editor.content)
        assertEquals(emptyList<EditorKind>(), repository.kinds)
        assertEquals(0, sender.sent.size)
    }

    @Test
    fun theSheetSurvivesTheProcessUntilTheUserLogsIn() = runTest(dispatcher) {
        val saved = handle(*reply, *expired)
        editor(saved)
        settle()
        assertTrue(editor(saved).state.value.sessionExpired)

        editor(saved).loggedIn()
        settle()
        assertFalse(editor(saved).state.value.sessionExpired)
    }

    @Test
    fun theQuickReplyFindingTheSessionExpiredAsItSendsAsksToLogInAndKeepsTheDraft() = runTest(dispatcher) {
        val editor = editor(handle(*reply, PostActivity.ARG_QUICK_KEY to true))
        val events = events(editor)
        settle()
        editor.setContent("快速回复写到一半")
        // The forum's editor, loaded as the post is sent, comes back logged out and no login is at hand.
        repository.error = ForumException.NotLoggedIn()
        editor.send()
        settle()

        assertTrue("the login sheet", editor.state.value.sessionExpired)
        assertFalse("not a failed load", events.any { it is Event.LoadFailed })
        assertEquals(0, sender.sent.size)
        drained()
        assertEquals("the draft is kept", "快速回复写到一半", drafts.readDraft(written.key)?.content)

        repository.error = null
        editor.loggedIn()
        settle()
        assertEquals("the bar's editor loads when it is sent, as before", 1, repository.kinds.size)
        assertEquals("not sent again by itself", 0, sender.sent.size)

        editor.send()
        settle()
        assertEquals("快速回复写到一半", sender.sent.single().content)
    }

    private class FakeSender : EditorSender {
        val sent = mutableListOf<PostBean>()
        override fun send(sessionId: String, mode: Int, info: PrePostInfoBean?, post: PostBean, draft: Draft?) {
            sent += post
        }
    }

    private class FakePostRepository : PostRepository {
        val kinds = mutableListOf<EditorKind>()
        var error: Exception? = null

        override suspend fun editor(kind: EditorKind): EditorPage {
            kinds += kind
            error?.let { throw it }
            return EditorPage("f", null, "100001", "h", null, false, null, null, null, null, emptyList(), emptyList(), emptyMap(), null)
        }

        override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray) = ImageUpload.Uploaded("1")

        override suspend fun submit(target: PostTarget, form: PostForm): PostResult = throw UnsupportedOperationException("never posts")
    }
}
