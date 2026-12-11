package com.lichader.hipdanext.ui.setting

import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.blacklist.BlockedKeyword
import com.lichader.hipdanext.data.blacklist.BlockedKeywords
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.ui.setting.BlacklistViewModel.UiState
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.UnknownHostException

@OptIn(ExperimentalCoroutinesApi::class)
class BlacklistViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeBlacklistRepository()
    private val keywords = FakeBlockedKeywords()
    private val messages = mutableListOf<String>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.createViewModel(): BlacklistViewModel {
        val viewModel = BlacklistViewModel(repository, keywords, ForumErrorFormatter { true })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.messages.toList(messages) }
        return viewModel
    }

    @Test
    fun loadsTheBlacklistWhenCreated() = runTest(dispatcher) {
        val viewModel = createViewModel()
        assertTrue(viewModel.state.value.refreshing)

        advanceUntilIdle()

        assertEquals(UiState(usernames = listOf("alice", "bob"), loaded = true), viewModel.state.value)
        assertEquals(listOf("黑名单数据已同步"), messages)
    }

    @Test
    fun foldingTheirPostsIsKeptOnTheDeviceWithoutARequest() = runTest(dispatcher) {
        repository.foldPosts = false
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(false, viewModel.state.value.foldPosts)

        viewModel.setFoldPosts(true)
        assertEquals(true, viewModel.state.value.foldPosts)
        assertEquals(true, repository.foldPosts)
        assertEquals("only the list's own load", 1, repository.syncCalls)
    }

    @Test
    fun forumErrorsAreShownAsTheForumWordsThem() = runTest(dispatcher) {
        repository.syncError = ForumException.Server("对不起，您还未登录")
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(UiState(loaded = true), viewModel.state.value)
        assertEquals(listOf("对不起，您还未登录"), messages)
    }

    @Test
    fun requestFailuresSayThatLoadingFailed() = runTest(dispatcher) {
        repository.syncError = ForumException.Network(UnknownHostException())
        createViewModel()
        advanceUntilIdle()

        assertEquals(listOf("获取黑名单发生错误 : 请检查网络连接."), messages)
    }

    @Test
    fun refreshWhileLoadingDoesNotLoadTwice() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(1, repository.syncCalls)
    }

    @Test
    fun removedUserLeavesTheList() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.remove("alice")
        assertEquals(setOf("alice"), viewModel.state.value.removing)
        advanceUntilIdle()

        assertEquals(UiState(usernames = listOf("bob"), loaded = true), viewModel.state.value)
        assertEquals(listOf("alice"), repository.removed)
    }

    @Test
    fun secondRemoveOfTheSameUserIsIgnored() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.remove("alice")
        viewModel.remove("alice")
        advanceUntilIdle()

        assertEquals(listOf("alice"), repository.removed)
    }

    @Test
    fun failedRemoveKeepsTheUserAndShowsWhy() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        repository.removeError = ForumException.Server("操作失败")

        viewModel.remove("alice")
        advanceUntilIdle()

        assertEquals(UiState(usernames = listOf("alice", "bob"), loaded = true), viewModel.state.value)
        assertEquals("操作失败", messages.last())
    }

    @Test
    fun removingAUserTheScreenDidNotListReloads() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.remove("carol")
        advanceUntilIdle()

        assertEquals(2, repository.syncCalls)
    }

    @Test
    fun keywordsAreAddedAndRemovedOnTheDeviceWithoutARequest() = runTest(dispatcher) {
        keywords.words += BlockedKeyword("代购", 3)
        val viewModel = createViewModel()
        assertEquals(listOf(BlockedKeyword("代购", 3)), viewModel.state.value.keywords)

        viewModel.addKeyword("抽奖")
        viewModel.addKeyword("抽奖")
        assertEquals(listOf(BlockedKeyword("抽奖"), BlockedKeyword("代购", 3)), viewModel.state.value.keywords)

        viewModel.removeKeyword("代购")
        assertEquals(listOf(BlockedKeyword("抽奖")), viewModel.state.value.keywords)
        advanceUntilIdle()
        assertEquals("only the list's own load", 1, repository.syncCalls)
    }

    private class FakeBlockedKeywords : BlockedKeywords {
        var words = listOf<BlockedKeyword>()

        override fun keywords() = words

        override fun add(word: String): Boolean {
            if (words.any { it.word == word }) return false
            words = listOf(BlockedKeyword(word)) + words
            return true
        }

        override fun remove(word: String) {
            words = words.filter { it.word != word }
        }

        override fun adoptPending() = Unit

        override fun <T> filter(items: List<T>, tid: (T) -> String?, title: (T) -> String?) = items
    }

    private class FakeBlacklistRepository : BlacklistRepository {
        var usernames = listOf("alice", "bob")
        var syncError: Exception? = null
        var removeError: Exception? = null
        var syncCalls = 0
        val removed = mutableListOf<String>()

        override fun isBlacklisted(username: String) = username in usernames
        override fun usernames(): Set<String> = usernames.toSet()
        override var foldPosts = true

        override suspend fun sync(): List<String> {
            syncCalls++
            syncError?.let { throw it }
            return usernames
        }

        override suspend fun add(username: String) {
            usernames = usernames + username
        }

        override suspend fun remove(username: String) {
            removeError?.let { throw it }
            removed += username
            usernames = usernames - username
        }
    }
}
