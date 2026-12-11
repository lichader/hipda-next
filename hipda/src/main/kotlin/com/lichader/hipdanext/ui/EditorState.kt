package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.net.Uri
import com.lichader.hipdanext.db.Content
import com.lichader.hipdanext.db.PollInput
import com.lichader.hipdanext.forum.post.PollFields

/**
 * An image uploaded while writing: the forum's ID, and its thumbnail if the app could make one, also as the [data] its
 * draft keeps.
 */
class EditorImage(val id: String, val thumb: Bitmap?, val data: ByteArray? = null)

/** An image whose upload failed: a tap on it uploads it again, once. Its [thumb], if the app could make one. */
class FailedImage(val uri: Uri, val thumb: Bitmap?)

/** What the post editor shows. The post's text is [PostViewModel.content]; [textVersion] changes when the editor changes it. */
data class EditorState(
    val mode: Int,
    val fid: Int,
    /** The post replied to or quoted: its floor and author. */
    val floor: Int,
    val floorAuthor: String?,
    /** The words of the post replied to or quoted. */
    val quote: String?,
    /** The forum's editor is being fetched. */
    val loading: Boolean = false,
    val showSubject: Boolean,
    val subject: String = "",
    /** The forum's thread types by ID, empty if it has none. */
    val types: Map<String, String> = emptyMap(),
    val typeId: String? = "0",
    /** The images uploaded while writing, which can be put in the text again. */
    val images: List<EditorImage> = emptyList(),
    /**
     * The post's images by attachment ID, numbered from 1 in the order they came into it: uploaded, or already in the
     * text. The text shows each image's code as 图片 N, and its thumbnail says the same.
     */
    val imageNumbers: Map<String, Int> = emptyMap(),
    /** The images whose upload failed, which a tap uploads again. */
    val failedImages: List<FailedImage> = emptyList(),
    /** While images upload: which one (from 1) is being sent, of how many. */
    val upload: Pair<Int, Int>? = null,
    /** 原图: images added from now on go as they are where the forum allows; else (压缩) they are compressed. */
    val originalImages: Boolean = false,
    /** Seconds until the forum takes another post. */
    val waitSeconds: Int = 0,
    /** For an edit: whether the forum lets the post be deleted. */
    val deletable: Boolean = false,
    /** Images the post would send that its text doesn't show: the editor asks whether to keep them. */
    val unusedImages: List<String> = emptyList(),
    /** The earlier drafts 恢复输入内容 offers, while it does. */
    val drafts: List<Content>? = null,
    val textVersion: Int = 0,
    /** For a new thread: the poll being written (发起投票), null while the switch is off. */
    val poll: PollInput? = null,
    /** What the forum's poll form asks for, once it is loaded. */
    val pollFields: PollFields? = null,
    /** The session had expired: the login sheet shows over the editor until the user logs in again or closes it. */
    val sessionExpired: Boolean = false,
)
