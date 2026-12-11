package com.lichader.hipdanext.ui

import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.forum.messages.SendResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.net.UnknownHostException

class SmsSendingTest {

    private val repository = FakeMessageRepository()

    private fun send(outcome: () -> SendResult): SmsOutcome {
        repository.outcome = outcome
        var result: SmsOutcome? = null
        runTest { result = repository.sendSms(Recipient.Uid("200001"), "消息", ForumErrorFormatter { true }) }
        return result!!
    }

    @Test
    fun eachResultHasTheOldWording() {
        assertEquals(SmsOutcome(true, "短消息发送成功."), send { SendResult.Sent })
        assertEquals(SmsOutcome(false, "您不能给自己发消息，请修改。"), send { SendResult.Refused("您不能给自己发消息，请修改。") })
        assertEquals(SmsOutcome(false, "短消息发送失败."), send { SendResult.Refused(null) })
        assertEquals(SmsOutcome(false, "短消息发送失败 :  无返回结果"), send { SendResult.NoReply })
    }

    @Test
    fun failuresSayWhy() {
        assertEquals(SmsOutcome(false, "无法获取发送凭据"), send { throw ForumException.Parse("no token") })
        assertEquals(SmsOutcome(false, "短消息发送失败 :  请检查网络连接."), send { throw ForumException.Network(UnknownHostException()) })
    }

    @Test
    fun theMessageGoesToWhomItIsFor() {
        send { SendResult.Sent }

        assertEquals(listOf(Recipient.Uid("200001") to "消息"), repository.sent)
    }

    private class FakeMessageRepository : MessageRepository {
        var outcome: () -> SendResult = { SendResult.Sent }
        val sent = mutableListOf<Pair<Recipient, String>>()
        override suspend fun conversation(uid: String) = emptyList<ListItem>()
        override suspend fun send(to: Recipient, content: String): SendResult {
            sent += to to content
            return outcome()
        }
        override suspend fun clear(uid: String) {}
        override fun waitSecondsToSend() = 0
    }
}
