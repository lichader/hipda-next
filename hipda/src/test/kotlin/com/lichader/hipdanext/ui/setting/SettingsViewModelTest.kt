package com.lichader.hipdanext.ui.setting

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.ui.HiApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.net.UnknownHostException

/** 论坛服务器 on the settings screen, against a fake of the forum's side: nothing goes to any forum. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SettingsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val entry = SingletonEntryPoint.get()
    private val settings = entry.settings()
    private val server = FakeServer()
    private val store = ViewModelStore()
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        settings.forumServer = "https://forum.invalid"
        HiApplication.setSettingStatus(HiApplication.IDLE)
        viewModel = ViewModelProvider.create(
            store,
            viewModelFactory {
                initializer {
                    SettingsViewModel(context, settings, UpdateSettings(context), server, ForumErrorFormatter { true })
                }
            },
        )[SettingsViewModel::class]
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theServerIsUpdatedAndTheMainScreenRecreated() = runTest(dispatcher) {
        val results = mutableListOf<ServerUpdated>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.serverResults.toList(results) }

        viewModel.updateForumServer()
        advanceUntilIdle()

        assertEquals(listOf(true), server.forced)
        assertEquals(listOf(ServerUpdated("服务器已更新 \n\n论坛:https://www.4d4y.com\n图片:https://img.invalid", error = false)), results)
        assertEquals("https://www.4d4y.com", viewModel.state.value.forumServer)
        assertEquals(HiApplication.RECREATE, HiApplication.getSettingStatus())
    }

    @Test
    fun aFailureSaysWhyAndChangesNothingElse() = runTest(dispatcher) {
        server.error = ForumException.Network(UnknownHostException())
        val results = mutableListOf<ServerUpdated>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.serverResults.toList(results) }

        viewModel.updateForumServer()
        advanceUntilIdle()

        assertEquals(listOf(ServerUpdated("发生错误 : 请检查网络连接.", error = true)), results)
        assertEquals(HiApplication.IDLE, HiApplication.getSettingStatus())
    }

    @Test
    fun theUpdateGoesOnWhenTheScreenGoes() = runTest(dispatcher) {
        val answer = CompletableDeferred<Unit>()
        server.answer = answer

        viewModel.updateForumServer()
        runCurrent()
        store.clear()
        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals("https://img.invalid", settings.imageHost)
        assertEquals("the main screen still hears of it", HiApplication.RECREATE, HiApplication.getSettingStatus())
    }

    @Test
    fun aSecondUpdateWhileOneIsUnderWayStartsNothing() = runTest(dispatcher) {
        val answer = CompletableDeferred<Unit>()
        server.answer = answer
        val results = mutableListOf<ServerUpdated>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.serverResults.toList(results) }

        assertTrue(viewModel.updateForumServer())
        runCurrent()
        assertFalse(viewModel.updateForumServer())
        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(true), server.forced)
        assertEquals(1, results.size)
        assertTrue("another may start once it is done", viewModel.updateForumServer())
        advanceUntilIdle()
    }

    @Test
    fun aSecondClearingWhileOneIsUnderWayStartsNothing() = runTest(dispatcher) {
        val results = mutableListOf<CacheCleared>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.cacheResults.toList(results) }

        assertTrue(viewModel.clearImageCache())
        assertFalse(viewModel.clearImageCache())
        // The files are cleared on the IO dispatcher.
        val deadline = System.currentTimeMillis() + 10_000
        while (results.isEmpty()) {
            check(System.currentTimeMillis() < deadline) { "no result" }
            Thread.sleep(10)
            advanceUntilIdle()
        }

        assertEquals("one clearing, one result", 1, results.size)
        assertTrue("another may start once it is done", viewModel.clearImageCache())
    }

    /** Does what the real one does to the settings, without the site. */
    private inner class FakeServer : ForumServerRepository {
        val forced = mutableListOf<Boolean>()
        var error: Exception? = null

        /** The site's answer, which waits for the test if set. */
        var answer: CompletableDeferred<Unit>? = null
        override suspend fun update(force: Boolean) {
            forced += force
            settings.forumServer = "https://www.4d4y.com"
            answer?.await()
            error?.let { throw it }
            settings.imageHost = "https://img.invalid"
        }
    }
}
