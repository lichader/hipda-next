package com.lichader.hipdanext.forum.post

/** Which of the forum's post editors to open. */
sealed interface EditorKind {

    data class Reply(val tid: String) : EditorKind

    /** A reply to post [pid], which notifies its author. */
    data class ReplyToPost(val tid: String, val pid: String) : EditorKind

    /** A reply quoting post [pid], which notifies its author. */
    data class Quote(val tid: String, val pid: String) : EditorKind

    /** A new thread; with [poll], the form of a poll thread (`special=1`). */
    data class NewThread(val fid: Int, val poll: Boolean = false) : EditorKind

    data class Edit(val fid: Int, val tid: String, val pid: String) : EditorKind
}

/**
 * The forum's post editor: the form's tokens and what it already holds. Fields the page does not
 * have are null or empty; the forum leaves out everything after the text box when there is none.
 */
class EditorPage(
    val formhash: String,
    /** The text box's content: the post being edited, or for a reply to a post, its quote. */
    val text: String?,
    /** The account's uid, which image uploads need. */
    val uid: String?,
    /** The image upload token. */
    val hash: String?,
    val subject: String?,
    /** Whether the edited post can be deleted. */
    val deletable: Boolean,
    /** The largest file the forum accepts, in bytes, if the page says and it is over 1 KB. */
    val maxUploadSize: Int?,
    /** For a reply to a post: the fields that notify its author. */
    val noticeAuthor: String?,
    val noticeAuthorMsg: String?,
    val noticeTrimStr: String?,
    /** IDs of the account's images the post can use: unused uploads first, then the post's own. */
    val images: List<String>,
    /** IDs of the post's other attachments. */
    val attachments: List<String>,
    /** The forum's thread types, by ID, in the page's order. */
    val types: Map<String, String>,
    /** The selected thread type, or the first. */
    val typeId: String?,
    /** For a poll's new-thread form: what it asks for; null for any other editor. */
    val poll: PollFields? = null,
)

/**
 * The poll fields of a new-thread form (`post.php?action=newthread&fid=…&special=1`), as the page names them. A field the
 * page does not have is null; a name the page does not give falls back to Discuz! 7's.
 */
data class PollFields(
    val optionsName: String = "polloption[]",
    /** The checkbox that makes the poll multiple choice. */
    val multipleName: String? = "multiplepoll",
    val maxChoicesName: String = "maxchoices",
    /** The checkbox that limits how long the poll stays open. */
    val expirationCheckedName: String? = "expirationchecked",
    val expirationName: String? = "expiration",
    val visibleName: String? = "visibilitypoll",
    /** Public voters: only forums that have the setting. */
    val overtName: String? = null,
    /** The hidden `special` value that marks the thread as a poll. */
    val special: String = "1",
    /** The hidden `polls` value that says the thread has a poll. */
    val polls: String = "yes",
    val minOptions: Int = 2,
    val maxOptions: Int = 20,
    /** The longest option, in characters. */
    val maxOptionLength: Int = 80,
)

/** A poll written for a new thread. */
data class PollPost(
    val fields: PollFields,
    /** The options, not blank, in order. */
    val options: List<String>,
    /** How many options a vote can pick; over 1 makes the poll multiple choice. */
    val maxChoices: Int,
    /** How many days it stays open; null for no limit. */
    val days: Int?,
    /** Results are shown only after voting. */
    val hideResults: Boolean,
    /** Voters are public. */
    val overt: Boolean = false,
)

/** Where a post is sent. */
sealed interface PostTarget {

    /** A reply to the thread, or to one of its posts. */
    data class Reply(val tid: String) : PostTarget

    data class NewThread(val fid: Int, val typeId: String?) : PostTarget

    /** Changes, or with [PostForm.delete] deletes, post [pid] shown on [page]. */
    data class Edit(val fid: Int, val tid: String, val pid: String, val page: Int) : PostTarget

    data class Vote(val fid: Int, val tid: String) : PostTarget
}

/** What a post sends, from the editor ([EditorPage]) and what was written. */
class PostForm(
    val formhash: String,
    val message: String,
    /** A new thread's subject; an edit sends it when not empty. */
    val subject: String? = null,
    /** An edit's thread type, sent with a subject. */
    val typeId: String? = null,
    /** For an edit: delete the post. */
    val delete: Boolean = false,
    val newAttachments: List<String> = emptyList(),
    val deletedAttachments: List<String> = emptyList(),
    val pollAnswers: List<String> = emptyList(),
    /** For a new thread: the poll it starts. */
    val poll: PollPost? = null,
    /** For a reply to a post: notifies its author when not empty. */
    val noticeAuthor: String? = null,
    val noticeAuthorMsg: String? = null,
    val noticeTrimStr: String? = null,
)

/** The forum's answer to a post. */
sealed interface PostResult {

    /** Posted: the forum went on to thread [tid], whose page is [html]. */
    data class Posted(val tid: String, val html: String) : PostResult

    /** The deleted post was the thread's first, so the thread is gone. */
    object ThreadDeleted : PostResult

    /** Not posted; [message] is the forum's reason, if it gave one. */
    data class Refused(val message: String?) : PostResult

    /** Not posted: the forum answered with a logged-out page, so the session had expired. */
    data object LoggedOut : PostResult
}

/** The forum's answer to an image upload. */
sealed interface ImageUpload {

    data class Uploaded(val imageId: String) : ImageUpload

    /** The forum answered as for an upload but gave no image ID. */
    data class NoImageId(val response: String) : ImageUpload

    /** The forum's answer was not an upload answer. */
    data class Unrecognized(val response: String) : ImageUpload
}
