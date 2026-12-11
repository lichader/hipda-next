package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.user.UserInfo
import com.lichader.hipdanext.data.user.UserRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.user.ProfileSection
import com.lichader.hipdanext.forum.user.UserProfile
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
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserInfoViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val blacklist = FakeBlacklistRepository()
    private val messages = mutableListOf<String>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.createViewModel(): UserInfoViewModel {
        val args = SavedStateHandle(mapOf(UserInfoActivity.ARG_UID to "100002", UserInfoActivity.ARG_USERNAME to "USER_1"))
        val viewModel = UserInfoViewModel(args, users, blacklist, ForumErrorFormatter { true })
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.messages.toList(messages) }
        return viewModel
    }

    @Test
    fun showsTheArgumentsWhileLoading() = runTest(dispatcher) {
        val viewModel = createViewModel()

        assertEquals("USER_1", viewModel.state.value.username)
        assertTrue(viewModel.state.value.loading)
        assertFalse(viewModel.state.value.loaded)
    }

    @Test
    fun showsTheLoadedProfile() = runTest(dispatcher) {
        blacklist.usernames += "user_1"
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(listOf("100002"), users.requested)
        assertEquals("user_1", state.username)
        assertTrue(state.online)
        assertEquals("https://img.invalid/a.jpg", state.avatarUrl)
        assertEquals(
            listOf("用户组" to "高级会员", "注册日期" to "2000-1-1", "上次访问" to "隐身"),
            state.details,
        )
        assertEquals(listOf(Stat("帖子", "100"), Stat("精华", "0"), Stat("页面访问量", "1000"), Stat("积分", "0")), state.stats)
        assertTrue(state.loaded)
        assertTrue(state.blacklisted)
    }

    @Test
    fun knownSignatureComesFirst() = runTest(dispatcher) {
        users.signature = "& TBW"
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals("& TBW", viewModel.state.value.signature)
    }

    @Test
    fun failureIsShownInPlaceOfTheProfile() = runTest(dispatcher) {
        users.error = ForumException.Server("对不起，您还未登录")
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals("获取信息失败 : 对不起，您还未登录", viewModel.state.value.error)
        assertFalse(viewModel.state.value.loaded)
        assertFalse(viewModel.state.value.loading)
    }

    @Test
    fun addingToTheBlacklistUsesTheProfilesUsername() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.addToBlacklist()
        advanceUntilIdle()

        assertEquals(listOf("add user_1"), blacklist.calls)
        assertTrue(viewModel.state.value.blacklisted)
        assertEquals(listOf("已经将用户 <user_1> 添加至黑名单"), messages)
    }

    @Test
    fun removingFromTheBlacklist() = runTest(dispatcher) {
        blacklist.usernames += "user_1"
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.removeFromBlacklist()
        advanceUntilIdle()

        assertEquals(listOf("remove user_1"), blacklist.calls)
        assertFalse(viewModel.state.value.blacklisted)
        assertEquals(listOf("已经将用户 <user_1> 从黑名单移除"), messages)
    }

    @Test
    fun failedBlacklistChangeKeepsTheStateAndSaysWhy() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()
        blacklist.error = ForumException.Server("用户名不存在")

        viewModel.addToBlacklist()
        advanceUntilIdle()

        assertFalse(viewModel.state.value.blacklisted)
        assertEquals(listOf("用户名不存在"), messages)
    }

    @Test
    fun aSecondTapWhileTheChangeIsUnderWayDoesNothing() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.addToBlacklist()
        viewModel.addToBlacklist()
        advanceUntilIdle()

        assertEquals(listOf("add user_1"), blacklist.calls)
        assertEquals(listOf("已经将用户 <user_1> 添加至黑名单"), messages)

        viewModel.removeFromBlacklist()
        advanceUntilIdle()
        assertEquals("the next change goes once the first is done", listOf("add user_1", "remove user_1"), blacklist.calls)
    }

    @Test
    fun theCountsAndLinesAreWorkedOutOncePerState() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        val state = viewModel.state.value
        assertSame(state.stats, state.stats)
        assertSame(state.details, state.details)
    }

    @Test
    fun aRefreshedAvatarLoadsAgain() = runTest(dispatcher) {
        val viewModel = createViewModel()
        advanceUntilIdle()

        viewModel.avatarRefreshed()

        assertEquals(1, viewModel.state.value.avatarRefreshes)
    }

    private class FakeUserRepository : UserRepository {
        var signature: String? = null
        var error: Exception? = null
        val requested = mutableListOf<String>()

        override suspend fun info(uid: String): UserInfo {
            requested += uid
            error?.let { throw it }
            val profile = UserProfile(
                uid = uid,
                username = "user_1",
                online = true,
                avatarUrl = "https://img.invalid/a.jpg",
                sections = listOf(
                    ProfileSection(
                        "用户组: 高级会员",
                        listOf("注册日期: 2000-1-1", "上次访问: 隐身", "帖子: 100 篇(占全部帖子的 %)", "精华: 0 篇", "页面访问量: 1000"),
                    ),
                    ProfileSection("积分: 0", emptyList()),
                ),
            )
            return UserInfo(profile, signature)
        }
    }

    private class FakeBlacklistRepository : BlacklistRepository {
        val usernames = mutableSetOf<String>()
        val calls = mutableListOf<String>()
        var error: Exception? = null

        override fun isBlacklisted(username: String) = username in usernames
        override fun usernames(): Set<String> = usernames
        override var foldPosts = true

        override suspend fun sync(): List<String> = usernames.toList()

        override suspend fun add(username: String) {
            error?.let { throw it }
            calls += "add $username"
            usernames += username
        }

        override suspend fun remove(username: String) {
            error?.let { throw it }
            calls += "remove $username"
            usernames -= username
        }
    }
}
