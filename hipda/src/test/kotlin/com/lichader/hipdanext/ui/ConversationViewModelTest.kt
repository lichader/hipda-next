package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.forum.messages.SendResult
import com.lichader.hipdanext.ui.ConversationViewModel.Event
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ConversationViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMessageRepository()
    private val events = mutableListOf<Event>()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val saved = SavedStateHandle()

    private fun TestScope.createViewModel(): ConversationViewModel {
        // The repository never sends anything to anyone.
        val viewModel = ConversationViewModel(repository, ForumErrorFormatter { true }, saved)
        viewModel.setUser("200001")
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.toList(events) }
        return viewModel
    }

    @Test
    fun loadsTheConversationWithTheUser() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("200001"), repository.loaded)
        assertEquals(listOf("消息 1"), viewModel.messages.value.map { it.info })
        assertEquals(listOf(Event.Loaded(empty = false)), events)
    }

    @Test
    fun anEmptyConversationKeepsWhatWasShown() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.refresh()
        advanceUntilIdle()

        repository.messages = emptyList()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(1, viewModel.messages.value.size)
        assertEquals(Event.Loaded(empty = true), events.last())
    }

    @Test
    fun failuresAndAnExpiredSession() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.refresh()
        advanceUntilIdle()

        repository.error = ForumException.Network(UnknownHostException())
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(Event.LoadFailed("请检查网络连接."), events.last())
        assertEquals(1, viewModel.messages.value.size)

        repository.error = ForumException.NotLoggedIn()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(Event.NotLoggedIn, events.last())
        assertEquals(emptyList<ListItem>(), viewModel.messages.value)
    }

    @Test
    fun theLatestLoadWins() = runTest(dispatcher) {
        val viewModel = createViewModel()
        val earlier = CompletableDeferred<Unit>()
        repository.gate = earlier
        viewModel.refresh()
        runCurrent()

        repository.messages = listOf(ListItem(uid = "200001", info = "消息 1"), ListItem(uid = "100001", info = "消息 2"))
        viewModel.refresh()
        runCurrent()
        earlier.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("消息 1", "消息 2"), viewModel.messages.value.map { it.info })
        assertEquals("only the latest load says it loaded", listOf(Event.Loaded(empty = false)), events)
    }

    @Test
    fun aFailedMessageStaysWhenTheConversationLoadsAgain() = runTest(dispatcher) {
        val viewModel = createViewModel()
        repository.result = SendResult.Refused("您不能给自己发消息")
        viewModel.send("你好")
        runCurrent()

        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(listOf("你好" to OutgoingMessage.Status.Failed), viewModel.outgoing.value.map { it.text to it.status })
    }

    @Test
    fun sendingAgainKeepsWhatIsBeingWritten() = runTest(dispatcher) {
        val viewModel = createViewModel()
        repository.result = SendResult.Refused("您不能给自己发消息")
        viewModel.send("你好")
        runCurrent()
        val failed = viewModel.outgoing.value.single()

        viewModel.setInput("正在写的下一句")
        repository.result = SendResult.Sent
        viewModel.resend(failed)
        runCurrent()

        assertEquals("正在写的下一句", viewModel.input)
        assertEquals(listOf("你好", "你好"), repository.sent.map { it.second })
    }

    @Test
    fun aFailedMessageThatMustWaitStaysToBeSentAgain() = runTest(dispatcher) {
        val viewModel = createViewModel()
        repository.result = SendResult.Refused("您不能给自己发消息")
        viewModel.send("你好")
        runCurrent()
        val failed = viewModel.outgoing.value.single()
        // Another one goes, and the countdown starts.
        repository.result = SendResult.Sent
        repository.wait = 15
        viewModel.send("在吗")
        runCurrent()
        assertEquals(15, viewModel.waitSeconds.value)

        // The repository's wait may end before the countdown does: the countdown is what holds the message.
        repository.wait = 0
        viewModel.resend(failed)

        assertEquals(Event.Message("短消息发送时间限制"), events.last())
        assertTrue("it stays", failed in viewModel.outgoing.value)
        assertEquals(listOf("你好", "在吗"), repository.sent.map { it.second })
    }

    @Test
    fun aBlankMessageIsNotSent() = runTest(dispatcher) {
        val viewModel = createViewModel()

        assertFalse(viewModel.send("  \n "))
        assertEquals(emptyList<OutgoingMessage>(), viewModel.outgoing.value)
    }

    @Test
    fun clearingReportsEitherWay() = runTest(dispatcher) {
        val viewModel = createViewModel()

        viewModel.clear()
        assertTrue("it shows while it is on its way", viewModel.clearing.value)
        viewModel.clear()
        advanceUntilIdle()
        assertFalse(viewModel.clearing.value)
        repository.error = ForumException.Network(UnknownHostException())
        viewModel.clear()
        advanceUntilIdle()

        assertEquals(listOf("200001", "200001"), repository.cleared)
        assertEquals(listOf(Event.Cleared("操作完成", failed = false), Event.Cleared("操作时发生错误 : 请检查网络连接.", failed = true)), events)
    }

    @Test
    fun aSentMessageShowsAtOnceThenTheConversationLoadsAgain() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.setInput("你好")

        assertTrue(viewModel.send("你好"))
        assertEquals(listOf(OutgoingMessage.Status.Sending), viewModel.outgoing.value.map { it.status })
        assertEquals("the input empties", "", viewModel.input)
        assertFalse("one at a time", viewModel.send("再说一句"))

        runCurrent()
        assertEquals(listOf(Recipient.Uid("200001") to "你好"), repository.sent)
        assertEquals(listOf(OutgoingMessage.Status.Sent), viewModel.outgoing.value.map { it.status })
        repository.messages = listOf(ListItem(uid = "200001", info = "消息 1"), ListItem(uid = "100001", info = "你好"))
        advanceTimeBy(1001)
        runCurrent()
        assertEquals("the conversation now holds it", listOf("消息 1", "你好"), viewModel.messages.value.map { it.info })
        assertEquals(emptyList<OutgoingMessage>(), viewModel.outgoing.value)
    }

    @Test
    fun aRefusedMessageStaysToBeSentAgain() = runTest(dispatcher) {
        val viewModel = createViewModel()
        repository.result = SendResult.Refused("您不能给自己发消息")

        viewModel.send("你好")
        runCurrent()
        val failed = viewModel.outgoing.value.single()
        assertEquals(OutgoingMessage.Status.Failed, failed.status)
        assertEquals(Event.Message("您不能给自己发消息"), events.last())

        repository.result = SendResult.Sent
        viewModel.resend(failed)
        runCurrent()
        assertEquals(listOf("你好", "你好"), repository.sent.map { it.second })
        assertEquals(listOf(OutgoingMessage.Status.Sent), viewModel.outgoing.value.map { it.status })
    }

    @Test
    fun aMessageOnItsWayGoesOnWhenTheScreenGoes() = runTest(dispatcher) {
        val store = ViewModelStore()
        val viewModel = ViewModelProvider.create(
            store,
            viewModelFactory { initializer { ConversationViewModel(repository, ForumErrorFormatter { true }, saved) } },
        )[ConversationViewModel::class]
        viewModel.setUser("200001")
        val reply = CompletableDeferred<SendResult>()
        repository.reply = reply

        viewModel.send("你好")
        runCurrent()
        store.clear()
        reply.complete(SendResult.Sent)
        advanceUntilIdle()

        assertEquals("the forum's answer was waited for", listOf(SendResult.Sent), repository.answered)
        assertEquals("nothing loads for a screen that went", emptyList<String>(), repository.loaded)
    }

    @Test
    fun theForumsWaitHoldsTheNextMessage() = runTest(dispatcher) {
        repository.wait = 30
        val viewModel = createViewModel()
        runCurrent()
        assertEquals(30, viewModel.waitSeconds.value)
        assertFalse(viewModel.send("你好"))
        viewModel.resend(OutgoingMessage("你好", "", OutgoingMessage.Status.Failed))
        assertEquals(Event.Message("短消息发送时间限制"), events.last())
        assertTrue(repository.sent.isEmpty())

        repository.wait = 0
        advanceTimeBy(31_000)
        assertEquals(0, viewModel.waitSeconds.value)
    }

    @Test
    fun theMessageBeingWrittenSurvivesTheProcess() = runTest(dispatcher) {
        createViewModel().setInput("写到一半")
        assertEquals("写到一半", createViewModel().input)
    }

    private class FakeMessageRepository : MessageRepository {
        var messages = listOf(ListItem(uid = "200001", info = "消息 1"))
        var error: Exception? = null
        var result: SendResult = SendResult.Sent
        var wait = 0

        /** The forum's answer to a message, which waits for the test if set. */
        var reply: CompletableDeferred<SendResult>? = null
        val answered = mutableListOf<SendResult>()
        val loaded = mutableListOf<String>()
        val cleared = mutableListOf<String>()

        /** Holds the conversation's next load back until it completes; it answers what it would have then. */
        var gate: CompletableDeferred<Unit>? = null

        /** What would have been sent; nothing is. */
        val sent = mutableListOf<Pair<Recipient, String>>()
        override suspend fun conversation(uid: String): List<ListItem> {
            loaded += uid
            val answer = messages
            gate?.let {
                gate = null
                it.await()
            }
            error?.let { throw it }
            return answer
        }
        override suspend fun send(to: Recipient, content: String): SendResult {
            sent += to to content
            return (reply?.await() ?: result).also { answered += it }
        }
        override suspend fun clear(uid: String) {
            cleared += uid
            error?.let { throw it }
        }
        override fun waitSecondsToSend() = wait
    }
}
