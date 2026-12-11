package com.lichader.hipdanext.db

import android.graphics.Bitmap
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.ui.PollInput
import java.io.ByteArrayOutputStream

/**
 * A post being written, as its editor left it (TD-23): what it is about and everything written and chosen for it.
 * [mode] (`PostHelper.MODE_*`), [fid], [tid], [pid], [page], [floor], [floorAuthor] and [quote] are the editor's
 * arguments (`PostActivity.args`); [typeId] is the thread type the user chose, null if they chose none. There is one
 * draft for each [key]. [threadTitle] and [forumName] say where it goes, for the drafts' list; drafts saved before
 * they were kept have neither.
 */
data class Draft(
    val mode: Int,
    val fid: Int,
    val tid: String?,
    val pid: String?,
    val page: Int,
    val floor: Int,
    val floorAuthor: String?,
    val quote: String?,
    val subject: String,
    val content: String,
    val typeId: String?,
    val images: List<DraftImage>,
    /** For a new thread: the poll being written (发起投票), null if the thread has none. */
    val poll: PollInput? = null,
    /** When it was saved, in milliseconds; 0 for one not saved yet. */
    val time: Long = 0,
    /** The title of the thread it replies to or edits in; null for a new thread, or if it isn't known. */
    val threadTitle: String? = null,
    /** The name of the forum it goes to; null if it isn't known. */
    val forumName: String? = null,
) {
    val key: String get() = key(mode, fid, tid, pid)

    /** Nothing written or uploaded: there is nothing to keep. */
    val isEmpty: Boolean get() = content.isEmpty() && subject.isEmpty() && images.isEmpty() && poll?.isBlank != false

    companion object {
        /** The key of the draft of a post in [mode] about forum [fid], thread [tid] or post [pid]. */
        fun key(mode: Int, fid: Int, tid: String?, pid: String?): String = when (mode) {
            PostHelper.MODE_NEW_THREAD -> "new-thread:$fid"
            PostHelper.MODE_REPLY_POST -> "reply-post:$pid"
            PostHelper.MODE_QUOTE_POST -> "quote:$pid"
            PostHelper.MODE_EDIT_POST -> "edit:$pid"
            else -> "reply:$tid"
        }
    }
}

/**
 * An image uploaded for a draft: the forum's attachment [id] and its thumbnail, as the JPEG or PNG [data] the draft
 * keeps and, once read back, as [thumb].
 */
data class DraftImage(val id: String, val data: ByteArray?, val thumb: Bitmap? = null) {

    companion object {
        /** [thumb] as a draft keeps it: PNG if it has transparency, else JPEG. Call it off the main thread. */
        fun encode(thumb: Bitmap): ByteArray = ByteArrayOutputStream().use { out ->
            if (thumb.hasAlpha()) thumb.compress(Bitmap.CompressFormat.PNG, 100, out)
            else thumb.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    }
}
