package com.lichader.hipdanext.data.threads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A forum's first page as the user last saw it, kept on the device for the account that saw it. */
@RunWith(AndroidJUnit4::class)
class ThreadListCacheTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val settings = SingletonEntryPoint.get().settings()
    private val cache = FileThreadListCache(context, settings)
    private lateinit var uid: String

    private val threads = listOf(
        ThreadSummary(
            tid = "3000001", title = "周末去哪里骑车？", titleColor = "#EE1B2E", type = "聚会", isNew = true, sticky = false,
            poll = true, author = "骑行老张", authorId = "100001", timeCreate = "2026-12-5", timeUpdate = "2026-12-5 09:41",
            replyCount = "23", viewCount = "1200", lastPost = "lichader", withPictures = true, maxPage = 2,
        ),
        ThreadSummary(
            tid = "3000002", title = "置顶", titleColor = null, type = null, isNew = false, sticky = true, poll = false,
            author = "管理员", authorId = "1", timeCreate = "2020-1-1", timeUpdate = null, replyCount = "0",
            viewCount = "5", lastPost = "", withPictures = false, maxPage = 1,
        ),
    )

    @Before
    fun setUp() {
        uid = settings.uid.orEmpty()
        settings.uid = "200001"
    }

    @After
    fun tearDown() {
        settings.uid = uid
    }

    private val types = listOf(ThreadType("", "全部"), ThreadType("9", "聚会"))

    @Test
    fun aSavedListComesBackWholeWithItsTypesAndTime() = runBlocking {
        val before = System.currentTimeMillis()
        cache.save(2, null, threads, types)
        cache.save(6, "9", threads.take(1), emptyList())

        val saved = cache.read(2, null)!!
        assertEquals(threads, saved.threads)
        assertEquals(types, saved.types)
        assertTrue("saved now", saved.savedAt in before..System.currentTimeMillis())
        assertEquals(threads.take(1), cache.read(6, "9")!!.threads)
        assertEquals(emptyList<ThreadType>(), cache.read(6, "9")!!.types)
        assertNull("another type", cache.read(6, null))
        assertNull("another forum", cache.read(7, null))
    }

    @Test
    fun anEmptyTypeIsAllTypes() = runBlocking {
        cache.save(2, "", threads, types)

        assertEquals(threads, cache.read(2, null)!!.threads)
        assertEquals(threads, cache.read(2, "")!!.threads)
    }

    @Test
    fun nothingIsKeptOrReadWithoutAUid() = runBlocking {
        settings.uid = ""
        cache.save(2, null, threads, types)
        assertNull(cache.read(2, null))

        settings.uid = "200001"
        assertNull("nothing was saved", cache.read(2, null))
    }

    @Test
    fun anotherAccountDoesNotSeeIt() = runBlocking {
        cache.save(2, null, threads, types)
        settings.uid = "200002"

        assertNull(cache.read(2, null))
    }

    @Test
    fun aDamagedFileIsIgnored() = runBlocking {
        File(context.cacheDir, "thread-lists").mkdirs()
        File(context.cacheDir, "thread-lists/2-default.json").writeText("{not json")

        assertNull(cache.read(2, null))
    }

    @Test
    fun aFileSavedBeforeTheTimeWasKeptHasTheTimeItWasWritten() = runBlocking {
        File(context.cacheDir, "thread-lists").mkdirs()
        val file = File(context.cacheDir, "thread-lists/2-default.json")
        file.writeText("""{"version":1,"uid":"200001","threads":[]}""")
        file.setLastModified(1_700_000_000_000)

        val saved = cache.read(2, null)!!
        assertEquals(1_700_000_000_000, saved.savedAt)
        assertEquals(emptyList<ThreadType>(), saved.types)
    }
}
