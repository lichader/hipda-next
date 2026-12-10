package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.account.LoginEvent
import com.lichader.hipdanext.data.account.LoginOutcome
import com.lichader.hipdanext.data.blacklist.BlacklistRepository
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.db.ContentDBHelper
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException

/** The main screen's chores, against fakes of the forum's side: nothing goes to any forum. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ChoresViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val account = FakeAccount()
    private val blacklist = FakeBlacklistRepository()
    private val server = FakeServer()

    /** What reached the forum's side, in order. */
    private val calls = mutableListOf<String>()
    private val store = ViewModelStore()
    private val chores = ViewModelProvider.create(
        store,
        viewModelFactory {
            initializer {
                ChoresViewModel(
                    settings, account, blacklist, server,
                    ContentDao(ContentDBHelper(ApplicationProvider.getApplicationContext(), SingletonEntryPoint.get().settings()), settings), entry.historyDao(),
                )
            }
        },
    )[ChoresViewModel::class]

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings.setStringValue(HiSettingsHelper.PERF_LAST_TASK_TIME, "0")
        settings.setLongValue(HiSettingsHelper.PERF_BLACKLIST_SYNC_TIME, 0)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val lastRun get() = settings.getStringValue(HiSettingsHelper.PERF_LAST_TASK_TIME, "0").toLong()

    @Test
    fun theDailyChoresRunOnceADayAndTheSyncNeedsALogin() = runTest(dispatcher) {
        chores.onStart()
        advanceUntilIdle()
        val ranAt = lastRun
        chores.onStart()
        advanceUntilIdle()

        assertTrue(ranAt > 0)
        assertEquals(ranAt, lastRun)
        assertEquals("the image host each time, as it decides itself", listOf("server false", "server false"), calls)
    }

    @Test
    fun atStartTheImageHostThenTheSyncIfADayHasPassed() = runTest(dispatcher) {
        account.loggedIn = true

        chores.onStart()
        advanceUntilIdle()
        settings.setBlacklistSyncTime()
        chores.onStart()
        advanceUntilIdle()

        assertEquals(listOf("server false", "sync", "synced", "server false"), calls)
    }

    @Test
    fun aLoginSyncsAndCleansAtOnce() = runTest(dispatcher) {
        account.loggedIn = true
        settings.setBlacklistSyncTime()
        val later = System.currentTimeMillis() + 60_000
        settings.setStringValue(HiSettingsHelper.PERF_LAST_TASK_TIME, later.toString())
        chores.onStart()
        advanceUntilIdle()
        assertEquals("nothing else is due at start", listOf("server false"), calls)
        assertEquals(later, lastRun)

        chores.afterLogin()
        advanceUntilIdle()

        assertEquals(listOf("server false", "sync", "synced"), calls)
        assertTrue("cleaned now", lastRun < later)
    }

    @Test
    fun failuresAreQuiet() = runTest(dispatcher) {
        account.loggedIn = true
        server.error = ForumException.Network(UnknownHostException())
        blacklist.error = ForumException.Network(UnknownHostException())

        chores.onStart()
        advanceUntilIdle()
        chores.afterLogin()
        advanceUntilIdle()

        assertEquals(listOf("server false", "sync", "sync"), calls)
    }

    @Test
    fun aSyncGoesOnWhenTheScreenGoes() = runTest(dispatcher) {
        account.loggedIn = true
        val answer = CompletableDeferred<Unit>()
        blacklist.answer = answer

        chores.afterLogin()
        runCurrent()
        store.clear()
        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("sync", "synced"), calls)
    }

    private inner class FakeServer : ForumServerRepository {
        var error: Exception? = null
        override suspend fun update(force: Boolean) {
            calls += "server $force"
            error?.let { throw it }
        }
    }

    private inner class FakeBlacklistRepository : BlacklistRepository {
        var error: Exception? = null

        /** The forum's answer, which waits for the test if set. */
        var answer: CompletableDeferred<Unit>? = null
        override suspend fun sync(): List<String> {
            calls += "sync"
            answer?.await()
            error?.let { throw it }
            calls += "synced"
            return emptyList()
        }
        override fun isBlacklisted(username: String) = false
        override fun usernames(): Set<String> = emptySet()
        override var foldPosts = true
        override suspend fun add(username: String) {}
        override suspend fun remove(username: String) {}
    }

    private class FakeAccount : AccountRepository {
        var loggedIn = false
        override val generation: StateFlow<Int> = MutableStateFlow(0)
        override val loginEvents = StickyEvents<LoginEvent>()
        override fun isLoggedIn() = loggedIn
        override fun hasAccount() = loggedIn
        override fun hasStoredCredentials() = false
        override suspend fun login(manual: Boolean): LoginOutcome = LoginOutcome.NoCredentials
        override suspend fun login(credentials: com.lichader.hipdanext.forum.auth.Credentials): LoginOutcome = error("unused")
        override fun logout() = Unit
        override fun leave() = Unit
        override fun switchTo(username: String) = false
        override fun forget(username: String) = Unit
    }
}
