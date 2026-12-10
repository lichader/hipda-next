package com.lichader.hipdanext.data.thread

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.parser.PageHeader
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadPage
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The thread pages loaded last, kept on the device for the account that loaded them. */
@RunWith(AndroidJUnit4::class)
class SavedThreadPagesTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val saved = FileSavedThreadPages(context, settings)
    private lateinit var uid: String

    @Before
    fun setUp() {
        uid = settings.uid.orEmpty()
        settings.uid = "200001"
        File(context.cacheDir, "thread-pages").deleteRecursively()
    }

    @After
    fun tearDown() {
        settings.uid = uid
    }

    private fun page(tid: String, n: Int, vararg pids: String) = ThreadPage(
        tid, 2, "主题", n, 5,
        pids.map { Post(it, 1, "发表于 2026-12-10 09:00", "300001", "a", false, null, null, null, emptyList()) },
        null, PageHeader("200001", "test_user", 0), html = "<html>$tid 第 $n 页 ${pids.joinToString()}</html>",
    )

    @Test
    fun aPageComesBackAsItWasSent() = runBlocking {
        saved.save(page("1", 2, "21"), null)
        saved.save(page("1", 2, "21").copy(html = "<html>只看楼主</html>"), "300001")

        assertEquals("<html>1 第 2 页 21</html>", saved.page("1", 2, null)?.html)
        assertEquals("1", saved.page("1", 2, "")?.tid)
        assertEquals("<html>只看楼主</html>", saved.page("1", 2, "300001")?.html)
        assertNull(saved.page("1", 3, null))
        assertNull(saved.page("2", 2, null))
    }

    @Test
    fun theLatestPageAndThePageOfAPostAreAmongEveryonesPosts() = runBlocking {
        saved.save(page("1", 1, "11", "12"), null)
        saved.save(page("1", 3, "31"), null)
        saved.save(page("1", 4, "41"), "300001")
        saved.save(page("2", 1, "51"), null)

        assertEquals("<html>1 第 3 页 31</html>", saved.lastPage("1")?.html)
        assertEquals("<html>1 第 1 页 11, 12</html>", saved.pageOfPost("12", "1")?.html)
        assertEquals("the thread the page is of", "2", saved.pageOfPost("51", null)?.tid)
        assertNull("one author's pages aren't the thread's", saved.pageOfPost("41", "1"))
        assertNull(saved.lastPage("3"))
    }

    @Test
    fun anotherAccountHasItsOwn() = runBlocking {
        saved.save(page("1", 1, "11"), null)
        settings.uid = "200002"
        assertNull(saved.page("1", 1, null))
        settings.uid = "200001"
        assertEquals("<html>1 第 1 页 11</html>", saved.page("1", 1, null)?.html)
    }

    @Test
    fun thePageReadLeastRecentlyGoesFirst() = runBlocking {
        for (n in 1..FileSavedThreadPages.MAX_PAGES) saved.save(page("1", n, "$n"), null)
        // Reading page 1 makes page 2 the one read least recently.
        assertEquals("1", saved.page("1", 1, null)?.tid)

        saved.save(page("2", 1, "x"), null)
        assertNull(saved.page("1", 2, null))
        assertEquals("1", saved.page("1", 1, null)?.tid)
        assertEquals("1", saved.page("1", 3, null)?.tid)
        assertEquals("one file a page", FileSavedThreadPages.MAX_PAGES + 1, File(context.cacheDir, "thread-pages/200001").list()!!.size)
    }
}
