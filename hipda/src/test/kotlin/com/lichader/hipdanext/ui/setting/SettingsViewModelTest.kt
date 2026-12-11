package com.lichader.hipdanext.ui.setting

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.site.ForumServerRepository
import com.lichader.hipdanext.data.update.UpdateSettings
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.ui.HiApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
        viewModel.updateForumServer()
        assertEquals("the screen waits on it", SettingsTask("正在更新..."), viewModel.task.value)
        advanceUntilIdle()

        assertEquals(listOf(true), server.forced)
        assertEquals(
            SettingsTask("服务器已更新 \n\n论坛:https://www.4d4y.com\n图片:https://img.invalid", done = true, shownMillis = 2000),
            viewModel.task.value,
        )
        assertEquals("https://www.4d4y.com", viewModel.state.value.forumServer)
        assertEquals(HiApplication.RECREATE, HiApplication.getSettingStatus())
    }

    @Test
    fun aFailureSaysWhyAndChangesNothingElse() = runTest(dispatcher) {
        server.error = ForumException.Network(UnknownHostException())
        viewModel.updateForumServer()
        advanceUntilIdle()

        assertEquals(SettingsTask("发生错误 : 请检查网络连接.", done = true, error = true, shownMillis = 3000), viewModel.task.value)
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
        assertTrue(viewModel.updateForumServer())
        runCurrent()
        assertFalse(viewModel.updateForumServer())
        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(true), server.forced)
        assertTrue(viewModel.task.value!!.done)
        viewModel.closeTask()
        assertEquals(null, viewModel.task.value)
        assertTrue("another may start once it is done", viewModel.updateForumServer())
        advanceUntilIdle()
    }

    @Test
    fun aSecondClearingWhileOneIsUnderWayStartsNothing() = runTest(dispatcher) {
        assertTrue(viewModel.clearImageCache())
        assertEquals(SettingsTask("正在处理..."), viewModel.task.value)
        // A task under way can't be closed.
        viewModel.closeTask()
        assertFalse(viewModel.clearImageCache())
        // The files are cleared on the IO dispatcher.
        val deadline = System.currentTimeMillis() + 10_000
        while (viewModel.task.value?.done != true) {
            check(System.currentTimeMillis() < deadline) { "no result" }
            Thread.sleep(10)
            advanceUntilIdle()
        }

        assertEquals(SettingsTask("图片和头像缓存已经清除", done = true, shownMillis = 1000), viewModel.task.value)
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
