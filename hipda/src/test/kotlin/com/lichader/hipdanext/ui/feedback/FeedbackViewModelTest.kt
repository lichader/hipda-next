package com.lichader.hipdanext.ui.feedback

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.feedback.CrashLogs
import com.lichader.hipdanext.utils.Utils
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 应用错误日志 and the crash questions, read off the main thread and kept for the dialogs. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class FeedbackViewModelTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var viewModel: FeedbackViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        viewModel = FeedbackViewModel(CrashLogs(context))
    }

    @After
    fun tearDown() {
        Utils.getLogsDir().listFiles()?.forEach { it.deleteRecursively() }
        Dispatchers.resetMain()
    }

    private fun log(name: String, modified: Long) = File(Utils.getLogsDir(), name).apply {
        writeText("log of $name")
        setLastModified(modified)
    }

    /** Waits for what was done off the main thread. */
    private fun <T> waitFor(value: () -> T?): T {
        val deadline = System.currentTimeMillis() + 10_000
        while (true) {
            value()?.let { return it }
            check(System.currentTimeMillis() < deadline) { "timed out" }
            Thread.sleep(10)
        }
    }

    @Test
    fun theLogsAreListedNewestFirstAndOpened() {
        log("crash-1.log", 1_000_000)
        val newest = log("crash-2.log", 2_000_000)
        viewModel.showLogs()
        assertEquals(listOf("crash-2.log", "crash-1.log"), waitFor { viewModel.logs.value }.map { it.name })

        viewModel.openLog(newest)
        assertEquals(OpenedLog("crash-2.log", "log of crash-2.log\n"), waitFor { viewModel.openedLog.value })
        viewModel.closeLog()
        assertNull(viewModel.openedLog.value)
        viewModel.closeLogs()
        assertNull(viewModel.logs.value)
    }

    @Test
    fun aDeletedLogLeavesTheListAndOneThatStaysComesBackInItsPlace() = runBlocking {
        val first = log("crash-1.log", 1_000_000)
        // A folder with a file in it can't be deleted.
        val stuck = File(Utils.getLogsDir(), "crash-2.log").apply {
            mkdirs()
            File(this, "inside").writeText("x")
            setLastModified(2_000_000)
        }
        val last = log("crash-3.log", 3_000_000)
        viewModel.showLogs()
        waitFor { viewModel.logs.value }

        viewModel.deleteLog(last)
        assertEquals("gone at once", listOf(stuck, first), viewModel.logs.value)
        assertEquals(FeedbackMessage.Toast("crash-3.log 已经删除"), withTimeout(10_000) { viewModel.messages.first() })

        viewModel.deleteLog(stuck)
        assertEquals(listOf(first), viewModel.logs.value)
        assertEquals(FeedbackMessage.Toast("crash-2.log 删除失败"), withTimeout(10_000) { viewModel.messages.first() })
        assertEquals("back in its place", listOf(stuck, first), viewModel.logs.value)
    }

    @Test
    fun withoutLogsTheListIsEmpty() {
        viewModel.showLogs()
        assertEquals(emptyList<File>(), waitFor { viewModel.logs.value })
    }
}
