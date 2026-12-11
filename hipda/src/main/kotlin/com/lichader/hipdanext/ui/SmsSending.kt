package com.lichader.hipdanext.ui

import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.messages.MessageRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.messages.Recipient
import com.lichader.hipdanext.forum.messages.SendResult
import kotlinx.coroutines.CancellationException

/** How sending a private message went: whether the forum took it, and what to tell the user. */
data class SmsOutcome(val sent: Boolean, val message: String)

/** Sends [content] to [to], and says how it went in the old screens' words. A failure is an outcome, never thrown. */
suspend fun MessageRepository.sendSms(to: Recipient, content: String, errors: ForumErrorFormatter): SmsOutcome = try {
    when (val result = send(to, content)) {
        SendResult.Sent -> SmsOutcome(true, "短消息发送成功.")
        is SendResult.Refused -> SmsOutcome(false, result.reason ?: "短消息发送失败.")
        SendResult.NoReply -> SmsOutcome(false, "短消息发送失败 :  无返回结果")
    }
} catch (e: CancellationException) {
    throw e
} catch (e: ForumException.Parse) {
    SmsOutcome(false, "无法获取发送凭据")
} catch (e: Exception) {
    SmsOutcome(false, "短消息发送失败 :  " + errors.format(e))
}
