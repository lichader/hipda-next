package com.lichader.hipdanext.ui.thread

import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.report.ReportRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.report.ReportForm
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val form = ReportForm("https://forum.invalid/forum/misc.php?action=report", listOf("formhash" to "a1"), "reason", 10, listOf("垃圾广告"), "type" to "0", null)
    private val repository = FakeReportRepository(form)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = ReportViewModel(repository, ForumErrorFormatter { true })

    @Test
    fun openingTheSheetLoadsTheFormOnce() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        assertTrue(vm.state.value.loading)
        advanceUntilIdle()
        // Again, as when the screen is recreated: nothing more is loaded.
        vm.open(6, "100", "10", "#2 · 老张")
        advanceUntilIdle()

        assertEquals(form, vm.state.value.form)
        assertFalse(vm.state.value.loading)
        assertEquals(listOf("form 6 100 10"), repository.calls)
    }

    @Test
    fun aFormThatFailsToLoadShowsTheForumsMessageAndIsNotLoadedAgain() = runTest(dispatcher) {
        repository.formFailure = ForumException.Server("对不起，您无权进行此操作。")
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        advanceUntilIdle()

        assertEquals("对不起，您无权进行此操作。", vm.state.value.error)
        assertNull(vm.state.value.form)
        assertEquals(1, repository.calls.size)
    }

    @Test
    fun sendingIsOneRequestWithTheReasonAndShowsTheConfirmation() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        advanceUntilIdle()
        vm.setReason("  广告  ")
        vm.send()
        vm.send() // Pressed twice while it is on its way.
        assertTrue(vm.state.value.sending)
        advanceUntilIdle()

        assertEquals("举报成功", vm.state.value.sent)
        assertEquals(listOf("form 6 100 10", "submit   广告  "), repository.calls)
        // Done: nothing more can be sent or typed.
        vm.send()
        vm.setReason("别的")
        advanceUntilIdle()
        assertEquals(2, repository.calls.size)
        assertEquals("  广告  ", vm.state.value.reason)
    }

    @Test
    fun aRefusalShowsTheForumsMessageAndKeepsTheText() = runTest(dispatcher) {
        repository.submitFailure = ForumException.Server("您已经举报过该帖子")
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        advanceUntilIdle()
        vm.setReason("广告")
        vm.send()
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("您已经举报过该帖子", state.error)
        assertEquals("广告", state.reason)
        assertNull(state.sent)
        assertFalse(state.sending)
        assertEquals("no retry by itself", 2, repository.calls.size)
    }

    @Test
    fun aBlankReasonIsNotSentAndALongOneIsCutToTheFormsLimit() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        advanceUntilIdle()
        vm.setReason("   ")
        vm.send()
        advanceUntilIdle()
        assertEquals(1, repository.calls.size)

        vm.setReason("一二三四五六七八九十十一")
        assertEquals("一二三四五六七八九十", vm.state.value.reason)
    }

    @Test
    fun dismissingClosesTheSheetAndDropsWhatWasOnItsWay() = runTest(dispatcher) {
        repository.pending = CompletableDeferred()
        val vm = viewModel()
        vm.open(6, "100", "10", "#2 · 老张")
        vm.dismiss()
        repository.pending!!.complete(form)
        advanceUntilIdle()

        assertEquals(ReportViewModel.UiState(), vm.state.value)
    }
}

internal class FakeReportRepository(private val form: ReportForm) : ReportRepository {
    val calls = mutableListOf<String>()
    var formFailure: Exception? = null
    var submitFailure: Exception? = null
    var pending: CompletableDeferred<ReportForm>? = null

    override suspend fun form(fid: Int, tid: String, pid: String): ReportForm {
        calls += "form $fid $tid $pid"
        formFailure?.let { throw it }
        return pending?.await() ?: form
    }

    override suspend fun submit(form: ReportForm, reason: String): String {
        calls += "submit $reason"
        submitFailure?.let { throw it }
        return "举报成功"
    }
}
