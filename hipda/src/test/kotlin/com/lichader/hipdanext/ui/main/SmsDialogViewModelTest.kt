package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.forum.messages.SendResult
import com.lichader.hipdanext.ui.SmsOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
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

/** 写短消息's sending, against a fake repository that sends nothing to anyone. */
@OptIn(ExperimentalCoroutinesApi::class)
class SmsDialogViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMessageRepository()
    private val store = ViewModelStore()
    private val viewModel = ViewModelProvider.create(
        store,
        viewModelFactory { initializer { SmsDialogViewModel(repository, ForumErrorFormatter { true }) } },
    )[SmsDialogViewModel::class]

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theMessageGoesToTheUsernameOnceAndItsResultComesBack() = runTest(dispatcher) {
        val results = mutableListOf<SmsOutcome>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.results.toList(results) }

        viewModel.send("小王", "还在吗")
        advanceUntilIdle()
        repository.reply = CompletableDeferred(SendResult.Refused("对方不接收短消息"))
        viewModel.send("小王", "还在吗")
        advanceUntilIdle()

        assertEquals(listOf(Recipient.Username("小王") to "还在吗", Recipient.Username("小王") to "还在吗"), repository.sent)
        assertEquals(listOf(SmsOutcome(true, "短消息发送成功."), SmsOutcome(false, "对方不接收短消息")), results)
    }

    @Test
    fun aMessageOnItsWayIsSentOnceThoughAskedAgain() = runTest(dispatcher) {
        val reply = CompletableDeferred<SendResult>()
        repository.reply = reply

        viewModel.send("小王", "还在吗")
        runCurrent()
        assertTrue(viewModel.sending.value)
        // As 发送 tapped again on the screen made again after a rotation.
        viewModel.send("小王", "还在吗")
        reply.complete(SendResult.Sent)
        advanceUntilIdle()

        assertEquals(1, repository.sent.size)
        assertFalse(viewModel.sending.value)
    }

    @Test
    fun aResultWaitsForTheScreen() = runTest(dispatcher) {
        viewModel.send("小王", "还在吗")
        advanceUntilIdle()

        assertEquals(SmsOutcome(true, "短消息发送成功."), viewModel.results.first())
    }

    @Test
    fun aMessageOnItsWayGoesOnWhenTheScreenGoes() = runTest(dispatcher) {
        val reply = CompletableDeferred<SendResult>()
        repository.reply = reply

        viewModel.send("小王", "还在吗")
        runCurrent()
        store.clear()
        reply.complete(SendResult.Sent)
        advanceUntilIdle()

        assertEquals("the forum's answer was waited for", listOf<SendResult>(SendResult.Sent), repository.answered)
    }

    private class FakeMessageRepository : MessageRepository {
        /** The forum's answer, which waits for the test if it is not complete. */
        var reply = CompletableDeferred<SendResult>(SendResult.Sent)
        val sent = mutableListOf<Pair<Recipient, String>>()
        val answered = mutableListOf<SendResult>()
        override suspend fun conversation(uid: String) = emptyList<ListItem>()
        override suspend fun send(to: Recipient, content: String): SendResult {
            sent += to to content
            return reply.await().also { answered += it }
        }
        override suspend fun clear(uid: String) {}
        override fun waitSecondsToSend() = 0
    }
}
