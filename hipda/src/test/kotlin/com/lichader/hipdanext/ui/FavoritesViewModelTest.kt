package com.lichader.hipdanext.ui

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.data.favorites.SavedChange
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.SavedThreads
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import org.robolectric.shadows.ShadowToast
import java.net.UnknownHostException

/** 收藏 and its reminders (the forum's attention), against a fake repository: nothing goes to any forum. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class FavoritesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeFavoritesRepository()
    private val store = ViewModelStore()
    private val viewModel = ViewModelProvider.create(
        store,
        viewModelFactory { initializer { FavoritesViewModel(repository, ForumErrorFormatter { true }) } },
    )[FavoritesViewModel::class]

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.toastAfter(action: () -> Unit): String? {
        ShadowToast.reset()
        action()
        advanceUntilIdle()
        return ShadowToast.getTextOfLatestToast()?.toString()
    }

    @Test
    fun theForumsMessageOrTheOldOnes() = runTest(dispatcher) {
        assertEquals("此主题已成功添加到收藏夹中", toastAfter { viewModel.add(SavedThreads.FAVORITES, "11") })
        assertEquals("此主题已成功从您的收藏夹中移除。", toastAfter { viewModel.remove(SavedThreads.ATTENTION, "11") })
        assertEquals("已取消关注", toastAfter { viewModel.delete(SavedThreads.ATTENTION, listOf("11")) })
        assertEquals("已取消收藏", toastAfter { viewModel.delete(SavedThreads.FAVORITES, listOf("11")) })

        assertEquals(listOf("add favorites 11", "remove attention 11", "delete attention 11", "delete favorites 11"), repository.calls)
    }

    @Test
    fun theCallerHearsWhenTheForumAnsweredOrFailed() = runTest(dispatcher) {
        var done = 0
        viewModel.add(SavedThreads.FAVORITES, "11") { done++ }
        advanceUntilIdle()
        repository.error = ForumException.Network(UnknownHostException())
        viewModel.remove(SavedThreads.ATTENTION, "11") { done++ }
        advanceUntilIdle()
        assertEquals(2, done)
    }

    @Test
    fun failuresAndBadArguments() = runTest(dispatcher) {
        repository.error = ForumException.Network(UnknownHostException())
        assertEquals("添加失败 : 请检查网络连接.", toastAfter { viewModel.add(SavedThreads.FAVORITES, "11") })
        assertEquals("移除失败 : 请检查网络连接.", toastAfter { viewModel.remove(SavedThreads.ATTENTION, "11") })
        assertEquals("移除失败 : 请检查网络连接.", toastAfter { viewModel.delete(SavedThreads.FAVORITES, listOf("11")) })

        assertEquals("参数错误", toastAfter { viewModel.remove(SavedThreads.FAVORITES, "") })
        assertEquals("参数错误", toastAfter { viewModel.add(SavedThreads.FAVORITES, null) })
        assertEquals("nothing is sent without a thread", emptyList<String>(), repository.calls)
    }

    @Test
    fun aReminderTurnedOnSavesTheThreadOnlyIfItIsntSaved() = runTest(dispatcher) {
        repository.saved += SavedThreads.FAVORITES to "11"
        viewModel.setReminder("11", on = true)
        advanceUntilIdle()
        assertEquals("one request for a saved thread", listOf("add attention 11"), repository.calls)

        repository.calls.clear()
        viewModel.setReminder("12", on = true)
        advanceUntilIdle()
        assertEquals("one more for a thread not saved", setOf("add attention 12", "add favorites 12"), repository.calls.toSet())
        assertEquals(2, repository.calls.size)
    }

    @Test
    fun aReminderTurnedOffLeavesTheFavoritesAlone() = runTest(dispatcher) {
        viewModel.setReminder("11", on = false)
        advanceUntilIdle()
        assertEquals(listOf("remove attention 11"), repository.calls)
    }

    @Test
    fun unsavingTakesTheReminderTooWhenItIsOn() = runTest(dispatcher) {
        viewModel.unsave("11", reminder = false)
        advanceUntilIdle()
        assertEquals(listOf("delete favorites 11"), repository.calls)

        repository.calls.clear()
        viewModel.unsave("12", reminder = true)
        advanceUntilIdle()
        assertEquals(setOf("delete favorites 12", "remove attention 12"), repository.calls.toSet())
    }

    @Test
    fun whetherAThreadIsSavedComesFromTheDevicesCopy() {
        repository.saved += SavedThreads.ATTENTION to "11"

        assertTrue(viewModel.isSaved(SavedThreads.ATTENTION, "11"))
        assertFalse(viewModel.isSaved(SavedThreads.FAVORITES, "11"))
    }

    @Test
    fun aRequestAndItsToastGoOnWhenTheScreenGoes() = runTest(dispatcher) {
        val reply = CompletableDeferred<String>()
        repository.reply = reply
        ShadowToast.reset()

        viewModel.add(SavedThreads.FAVORITES, "11")
        runCurrent()
        store.clear()
        assertNull(ShadowToast.getTextOfLatestToast())
        reply.complete("此主题已成功添加到收藏夹中")
        advanceUntilIdle()

        assertEquals(listOf("add favorites 11"), repository.calls)
        assertEquals("此主题已成功添加到收藏夹中", ShadowToast.getTextOfLatestToast()?.toString())
    }

    private class FakeFavoritesRepository : FavoritesRepository {
        override val changes = MutableSharedFlow<SavedChange>()
        var error: Exception? = null

        /** The forum's answer to an add, which waits for the test if set. */
        var reply: CompletableDeferred<String>? = null
        val saved = mutableSetOf<Pair<SavedThreads, String?>>()
        val calls = mutableListOf<String>()
        override fun isSaved(list: SavedThreads, tid: String?) = (list to tid) in saved
        override suspend fun add(list: SavedThreads, tid: String): String {
            error?.let { throw it }
            val message = reply?.await() ?: "此主题已成功添加到收藏夹中"
            calls += "add ${list.item} $tid"
            return message
        }
        override suspend fun remove(list: SavedThreads, tid: String): String {
            error?.let { throw it }
            calls += "remove ${list.item} $tid"
            return "此主题已成功从您的收藏夹中移除。"
        }
        override suspend fun delete(list: SavedThreads, tids: List<String>) {
            error?.let { throw it }
            calls += "delete ${list.item} ${tids.joinToString(",")}"
        }
    }
}
