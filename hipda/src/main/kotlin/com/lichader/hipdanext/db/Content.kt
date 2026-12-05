package com.lichader.hipdanext.db

import android.text.TextUtils
import com.lichader.hipdanext.utils.Utils
import java.util.Date

/**
 * A saved draft. [content] is never empty, as [ContentDao] reads only drafts with text; [username] is null for a
 * draft saved before drafts kept their author.
 */
class Content(
    var sessionId: String?,
    var username: String?,
    var content: String,
    var time: Long,
) {

    val desc: String
        get() = (if (TextUtils.isEmpty(username)) "" else "<$username> ") + "输入于 " +
            Utils.shortyTime(Date(time)) +
            "，共 " + Utils.getWordCount(content) + " 字"
}
