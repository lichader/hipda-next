package com.lichader.hipdanext.db

import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.forum.post.PollPost

/**
 * The poll the user is writing for a new thread (发起投票), as typed: [maxChoices] and [days] are text, so the user can
 * clear them while typing. The options may include blank rows, which are not sent.
 */
data class PollInput(
    val options: List<String> = listOf("", ""),
    /** 多选投票: a vote can pick up to [maxChoices] options. */
    val multiple: Boolean = false,
    val maxChoices: String = "2",
    /** 限制天数: the poll stays open [days] days. */
    val limited: Boolean = false,
    val days: String = "",
    /** 投票后结果可见. */
    val hideResults: Boolean = false,
    /** 公开投票参与人, if the forum has the setting. */
    val overt: Boolean = false,
) {
    /** The options the user filled in, trimmed. */
    val filled: List<String> get() = options.map(String::trim).filter(String::isNotEmpty)

    /** Nothing was written: the poll alone is not worth a draft. */
    val isBlank: Boolean get() = filled.isEmpty()

    /** What is wrong with the poll for a form with [fields], in Chinese, or null if it can be sent. */
    fun error(fields: PollFields): String? {
        val options = filled
        if (options.size < fields.minOptions) return "投票至少需要 ${fields.minOptions} 个选项"
        if (options.size > fields.maxOptions) return "投票最多只能有 ${fields.maxOptions} 个选项"
        if (options.any { it.length > fields.maxOptionLength }) return "投票选项不能超过 ${fields.maxOptionLength} 个字"
        if (multiple) {
            val choices = maxChoices.trim().toIntOrNull()
            if (choices == null || choices !in 2..options.size) return "最多可选必须是 2 到 ${options.size} 之间的数字"
        }
        if (limited && fields.expirationName != null) {
            val value = days.trim().toIntOrNull()
            if (value == null || value !in 1..MAX_DAYS) return "有效天数必须是 1 到 $MAX_DAYS 之间的整数"
        }
        return null
    }

    /** The poll to send; call it only when [error] is null. */
    fun toPost(fields: PollFields): PollPost = PollPost(
        fields = fields,
        options = filled,
        maxChoices = if (multiple) maxChoices.trim().toInt() else 1,
        days = if (limited && fields.expirationName != null) days.trim().toInt() else null,
        hideResults = hideResults,
        overt = overt && fields.overtName != null,
    )

    companion object {
        /** The longest a poll can stay open, in days. */
        const val MAX_DAYS = 999
    }
}
