package com.lichader.hipdanext.db

import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.forum.post.PollPost
import com.lichader.hipdanext.ui.PollInput
import org.json.JSONArray
import org.json.JSONObject

/** How polls are kept in a draft (the `poll` column) and in the outbox's draft and request. */
internal object PollJson {

    private fun JSONObject.text(name: String): String? = if (has(name) && !isNull(name)) getString(name) else null

    private fun JSONObject.strings(name: String): List<String> =
        optJSONArray(name)?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()

    fun input(poll: PollInput): JSONObject = JSONObject().apply {
        put("options", JSONArray(poll.options))
        put("multiple", poll.multiple)
        put("maxChoices", poll.maxChoices)
        put("limited", poll.limited)
        put("days", poll.days)
        put("hideResults", poll.hideResults)
        put("overt", poll.overt)
    }

    fun input(json: JSONObject) = PollInput(
        options = json.strings("options"),
        multiple = json.optBoolean("multiple"),
        maxChoices = json.text("maxChoices").orEmpty(),
        limited = json.optBoolean("limited"),
        days = json.text("days").orEmpty(),
        hideResults = json.optBoolean("hideResults"),
        overt = json.optBoolean("overt"),
    )

    fun post(poll: PollPost): JSONObject = JSONObject().apply {
        put("fields", JSONObject().apply {
            val fields = poll.fields
            put("optionsName", fields.optionsName)
            put("multipleName", fields.multipleName)
            put("maxChoicesName", fields.maxChoicesName)
            put("expirationCheckedName", fields.expirationCheckedName)
            put("expirationName", fields.expirationName)
            put("visibleName", fields.visibleName)
            put("overtName", fields.overtName)
            put("special", fields.special)
            put("polls", fields.polls)
            put("minOptions", fields.minOptions)
            put("maxOptions", fields.maxOptions)
            put("maxOptionLength", fields.maxOptionLength)
        })
        put("options", JSONArray(poll.options))
        put("maxChoices", poll.maxChoices)
        if (poll.days != null) put("days", poll.days)
        put("hideResults", poll.hideResults)
        put("overt", poll.overt)
    }

    fun post(json: JSONObject): PollPost {
        val fields = json.getJSONObject("fields")
        return PollPost(
            fields = PollFields(
                optionsName = fields.getString("optionsName"),
                multipleName = fields.text("multipleName"),
                maxChoicesName = fields.getString("maxChoicesName"),
                expirationCheckedName = fields.text("expirationCheckedName"),
                expirationName = fields.text("expirationName"),
                visibleName = fields.text("visibleName"),
                overtName = fields.text("overtName"),
                special = fields.getString("special"),
                polls = fields.getString("polls"),
                minOptions = fields.getInt("minOptions"),
                maxOptions = fields.getInt("maxOptions"),
                maxOptionLength = fields.getInt("maxOptionLength"),
            ),
            options = json.strings("options"),
            maxChoices = json.getInt("maxChoices"),
            days = if (json.has("days")) json.getInt("days") else null,
            hideResults = json.getBoolean("hideResults"),
            overt = json.getBoolean("overt"),
        )
    }
}
