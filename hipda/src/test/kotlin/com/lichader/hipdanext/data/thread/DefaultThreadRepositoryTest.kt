package com.lichader.hipdanext.data.thread

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.cache.SignatureContainer
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadApi
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.forum.thread.Warnings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DefaultThreadRepositoryTest {

    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val account = FakeAccount()
    private val api = FakeThreadApi()
    private val saved = FileSavedThreadPages(ApplicationProvider.getApplicationContext(), settings)
    private val repository = DefaultThreadRepository(ApplicationProvider.getApplicationContext(), api, settings, account, entry.notiHelper(), saved)

    @Before
    fun setUp() {
        entry.notiHelper().holdFetchNotify()
        settings.maxPostsInPage = 50
    }

    @Test
    fun thePostsPerPageAreRememberedWhenThePageTells() = runBlocking {
        api.postsPerPage = null
        repository.page("1", 1, null)
        assertEquals(50, settings.maxPostsInPage)

        api.postsPerPage = 30
        repository.lastPage("1")
        assertEquals(30, settings.maxPostsInPage)
    }

    @Test
    fun theSignaturesArePutAsideForUserInfo() = runBlocking {
        api.posts = listOf(Post("9", 1, "发表于 2026-12-5 09:00", "300001", "a", false, null, "签名一句", null, emptyList()))
        repository.page("1", 1, null)
        assertEquals("签名一句", SignatureContainer.getSignature("300001"))
    }

    @Test
    fun aPageFetchedAcrossAnAccountChangeIsDropped() {
        api.postsPerPage = 30
        api.duringRequest = { account.generation.value++ }

        assertThrows(AccountChangedException::class.java) { runBlocking { repository.pageOfPost("2", null) } }
        assertEquals(50, settings.maxPostsInPage)
    }

    @Test
    fun aLoadedPageIsKeptOnTheDeviceForTheAccountAndReadBackWithoutAsking() = runBlocking {
        val uid = settings.uid
        try {
            settings.uid = "200001"
            api.html = "<html>第一页</html>"
            val page = repository.page("1", 1, null)
            assertEquals("the screens get no HTML", "", page.html)

            api.html = ""
            val saved = repository.savedPage("1", 1, null)!!
            assertEquals("read from what the forum sent", "<html>第一页</html>", api.read)
            assertEquals(page, saved.page)
            assertTrue(System.currentTimeMillis() - saved.savedAt < 60_000)
            assertNull("one author's posts are another page", repository.savedPage("1", 1, "200001"))

            settings.uid = "200002"
            assertNull("another account's", repository.savedPage("1", 1, null))
        } finally {
            settings.uid = uid
        }
    }

    private class FakeThreadApi : ThreadApi {
        var postsPerPage: Int? = null
        var posts: List<Post> = emptyList()
        var html = ""
        var read: String? = null
        var duringRequest: () -> Unit = {}
        private fun page(): ThreadPage {
            duringRequest()
            return ThreadPage("1", 2, "主题", 1, 1, posts, postsPerPage, PageHeader("100001", "test_user", 0), html)
        }
        override suspend fun page(tid: String, page: Int, authorId: String?) = page()
        override suspend fun lastPage(tid: String) = page()
        override suspend fun pageOfPost(pid: String, tid: String?) = page()
        override suspend fun authorId(tid: String) = "200001"
        override suspend fun read(html: String, tid: String?) = page().also { read = html }
        override suspend fun warnings(tid: String, uid: String) = Warnings("t", listOf("r"), "n")
    }

    private class FakeAccount : AccountRepository {
        override val generation = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = true
        override fun hasAccount() = true
        override fun hasStoredCredentials() = true
        override suspend fun login(manual: Boolean) = LoginOutcome.Success
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome = error("unused")
        override fun logout() {}
        override fun leave() {}
        override fun switchTo(username: String) = false
        override fun forget(username: String) {}
    }
}
