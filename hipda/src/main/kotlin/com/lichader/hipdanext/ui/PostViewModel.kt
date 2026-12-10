package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.async.EditorSender
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.async.UploadImgHelper
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.PostBean
import com.lichader.hipdanext.bean.PrePostInfoBean
import com.lichader.hipdanext.data.post.PostRepository
import com.lichader.hipdanext.db.Content
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import com.lichader.hipdanext.db.DraftImage
import com.lichader.hipdanext.db.PollJson
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.PollFields
import com.lichader.hipdanext.ui.post.imageIds
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils
import com.vdurmont.emoji.EmojiParser
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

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

/**
 * The post editor, for a new thread, a reply, a reply to or a quote of a post, and an edit: loads the forum's editor,
 * uploads images, keeps drafts and checks the post before [EditorSender] sends it, as the old `PostFragment` did.
 * The arguments are the screen's (`PostActivity.ARG_*`).
 *
 * Each post has one [Draft], with all the user wrote, chose and uploaded (TD-23). It is saved a moment after each
 * change, when the editor is left and as the post is sent, and restored when the editor opens for the same post
 * again. It goes when the user throws it away, or once the forum takes the post ([EditorSender]).
 */
@HiltViewModel
class PostViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: PostRepository,
    private val errors: ForumErrorFormatter,
    private val uploaders: UploadImgHelper.Factory,
    private val sender: EditorSender,
    private val drafts: ContentDao,
    private val settings: HiSettingsHelper,
) : ViewModel() {

    sealed interface Event {
        data class Message(val text: String) : Event

        /** The forum's editor could not be fetched; the screen offers to try again. */
        data class LoadFailed(val message: String) : Event

        data class UploadFailed(val message: String, val detail: String?) : Event

        /** The post went to [EditorSender]: the editor closes. */
        data object Sent : Event

        /** The editor opened with the draft the user left: it says so, and offers to clear it. */
        data object DraftRestored : Event
    }

    private val mode: Int = savedState[PostActivity.ARG_MODE_KEY] ?: PostHelper.MODE_REPLY_THREAD
    private val fid: Int = savedState[PostActivity.ARG_FID_KEY] ?: 0
    private val tid: String? = savedState[PostActivity.ARG_TID_KEY]
    private val pid: String? = savedState[PostActivity.ARG_PID_KEY]
    private val page: Int = savedState[PostActivity.ARG_PAGE_KEY] ?: 0
    private val floor: Int = savedState[PostActivity.ARG_FLOOR_KEY] ?: 0
    private val parentSessionId: String = savedState.get<String>(PostActivity.ARG_PARENT_ID).orEmpty()

    /** The quick-reply bar's post: the forum's editor loads when an image is to be uploaded or the post sent. */
    private val quick: Boolean = savedState[PostActivity.ARG_QUICK_KEY] ?: false

    /** Opened from the quick-reply bar, whose draft it goes on from. */
    private val continued: Boolean = savedState[PostActivity.ARG_CONTINUED_KEY] ?: false

    /** The quick-reply bar's post waits for the forum's editor to be sent, or to upload these images. */
    private var sendWhenLoaded = false
    private var uploadWhenLoaded: List<Uri>? = null

    /**
     * Where the post goes, as its draft says: the thread's title from the opener, or else from the draft restored;
     * the forum's name from its ID.
     */
    private var threadTitle: String? = savedState[PostActivity.ARG_THREAD_TITLE_KEY]
    private val forumName: String? = HiUtils.getForumByFid(fid)?.name

    /** The draft of this post is kept under this key: one for each new thread's forum, thread replied to, or post. */
    val draftKey: String = Draft.key(mode, fid, tid, pid)

    /** The editor is made again after the process ended: its text is in [savedState], its images only in the draft. */
    private val returning: Boolean = savedState.contains(STATE_OPENED).also { savedState[STATE_OPENED] = true }

    /** The user wrote, chose or uploaded something, or their draft was restored: the draft is saved. */
    private var changed: Boolean = savedState[STATE_CHANGED] ?: false

    /** The post was sent or thrown away: its draft is no longer saved from here. */
    private var finished = false
    private var pendingSave: Job? = null

    /** The post's text. */
    var content: String = savedState[STATE_CONTENT] ?: savedState[PostActivity.ARG_TEXT_KEY] ?: ""
        private set

    /** Where the cursor is in [content]. */
    var cursor: Int = savedState[STATE_CURSOR] ?: -1
        private set

    private var info: PrePostInfoBean? = null

    /** The images the forum's editor lists, uploaded earlier and not used yet: those [clearDraft] keeps. */
    private var forumImages: Set<String> = emptySet()
    private var loads = 0
    private val uploaded = mutableSetOf<Uri>()

    private val _state = MutableStateFlow(
        EditorState(
            mode = mode,
            fid = fid,
            floor = floor,
            floorAuthor = savedState[PostActivity.ARG_FLOOR_AUTHOR_KEY],
            quote = savedState.get<String>(PostActivity.ARG_QUOTE_TEXT_KEY)
                .takeIf { mode == PostHelper.MODE_REPLY_POST || mode == PostHelper.MODE_QUOTE_POST },
            showSubject = mode == PostHelper.MODE_NEW_THREAD,
            subject = savedState[STATE_SUBJECT] ?: "",
            typeId = savedState[STATE_TYPE] ?: "0",
            poll = savedState.get<String>(STATE_POLL)?.let { PollJson.input(JSONObject(it)) },
            sessionExpired = savedState[PostActivity.ARG_SESSION_EXPIRED] ?: false,
            originalImages = settings.isUploadOriginal,
        ),
    )
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    init {
        number(imageIds(content))
        viewModelScope.launch { drafts.draft(draftKey)?.let(::restore) }
        // With the session expired, the forum's editor loads once the user has logged in again.
        if (!quick && !_state.value.sessionExpired) load()
        // The forum takes one post every 30 seconds; an edit is not a new post.
        if (mode != PostHelper.MODE_EDIT_POST) {
            viewModelScope.launch {
                for (left in PostHelper.getWaitTimeToPost() downTo 1) {
                    _state.update { it.copy(waitSeconds = left) }
                    delay(1000)
                }
                _state.update { it.copy(waitSeconds = 0) }
            }
        }
    }

    /** Fetches the forum's editor, unless it is being fetched. */
    fun load() {
        if (_state.value.loading) return
        loads++
        _state.update { it.copy(loading = true) }
        // Whether this load asks for the poll's form.
        val withPoll = _state.value.poll != null
        viewModelScope.launch {
            var loaded = false
            try {
                val page = repository.editor(EditorBeans.kind(mode, fid, tid, pid, poll = withPoll))
                val editor = EditorBeans.of(page, mode)
                info = editor
                forumImages = page.images.toSet()
                show(editor)
                loaded = true
                if (loads > 1) _events.send(Event.Message("收集信息成功"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ForumException.NotLoggedIn) {
                sessionExpired()
            } catch (e: ForumException.Server) {
                if (_state.value.poll != null && e.message == POLL_NOT_ALLOWED) {
                    // This forum takes no polls: the poll goes, and the editor loads again without it.
                    removePoll()
                    _events.send(Event.Message(POLL_NOT_ALLOWED))
                    loaded = true
                } else {
                    _events.send(Event.LoadFailed(errors.format(e)))
                }
            } catch (e: Exception) {
                _events.send(Event.LoadFailed(errors.format(e)))
            } finally {
                _state.update { it.copy(loading = false) }
            }
            // The poll was switched on while the editor loaded: its form is still to come. Or the forum has no polls,
            // and the editor loads again without one. Only once: an editor that was asked for the poll's form and has
            // none is not asked again. What the quick-reply bar's post waits for goes on after that load.
            if (loaded && (info == null || (_state.value.poll != null && info?.pollFields == null && !withPoll))) {
                load()
                return@launch
            }
            // What the quick-reply bar's post waited for goes on, once; a failed load ends the wait.
            val uploads = uploadWhenLoaded
            val sending = sendWhenLoaded
            uploadWhenLoaded = null
            sendWhenLoaded = false
            if (info != null) {
                uploads?.let(::uploadImages)
                if (sending) send()
            }
        }
    }

    /** The session had expired: the login sheet opens over the editor, the post kept as a draft. */
    private fun sessionExpired() {
        setSessionExpired(true)
        saveDraft()
    }

    /**
     * The user logged in again from the sheet: the forum's editor loads for the new session, and the post waits for the
     * user to send it again. The quick-reply bar's loads when it is sent, as before.
     */
    fun loggedIn() {
        setSessionExpired(false)
        if (!quick) load()
    }

    /** The user closed the login sheet: the editor stays as it is. */
    fun closeLogin() = setSessionExpired(false)

    private fun setSessionExpired(value: Boolean) {
        savedState[PostActivity.ARG_SESSION_EXPIRED] = value
        _state.update { it.copy(sessionExpired = value) }
    }

    /**
     * Fills in what the forum's editor holds: the edited post's text and subject, the thread types; the type the user
     * chose stays. The images of a restored draft go with the post, as when they were uploaded.
     */
    private fun show(editor: PrePostInfoBean) {
        if (content.isEmpty() && !editor.text.isNullOrEmpty()) replaceContent(EmojiParser.parseToUnicode(editor.text), -1)
        val current = _state.value
        val subject = if (current.subject.isEmpty() && !editor.subject.isNullOrEmpty()) EmojiParser.parseToUnicode(editor.subject) else null
        subject?.let { savedState[STATE_SUBJECT] = it }
        current.images.forEach { attach(editor, it.id) }
        _state.update {
            it.copy(
                types = editor.typeValues,
                typeId = savedState[STATE_TYPE] ?: editor.typeId,
                pollFields = editor.pollFields,
                deletable = editor.isDeleteable,
                subject = subject ?: it.subject,
                // Also when the subject came first, from the draft or the saved state.
                showSubject = it.showSubject || !editor.subject.isNullOrEmpty(),
            )
        }
    }

    fun setContent(text: String) {
        if (text == content) return
        content = text
        savedState[STATE_CONTENT] = text
        changedByUser()
    }

    fun setCursor(position: Int) {
        cursor = position
        savedState[STATE_CURSOR] = position
    }

    fun setSubject(text: String) {
        if (text == _state.value.subject) return
        savedState[STATE_SUBJECT] = text
        _state.update { it.copy(subject = text) }
        changedByUser()
    }

    /** The 发起投票 switch of a new thread: on loads the forum's poll form, unless it is loaded. */
    fun setPollEnabled(enabled: Boolean) {
        if (mode != PostHelper.MODE_NEW_THREAD || enabled == (_state.value.poll != null)) return
        if (enabled) {
            applyPoll(PollInput())
            if (info?.pollFields == null) load()
        } else {
            removePoll()
        }
        changedByUser()
    }

    fun setPoll(poll: PollInput) {
        if (poll == _state.value.poll) return
        applyPoll(poll)
        changedByUser()
    }

    private fun applyPoll(poll: PollInput) {
        savedState[STATE_POLL] = PollJson.input(poll).toString()
        _state.update { it.copy(poll = poll) }
    }

    private fun removePoll() {
        savedState.remove<String>(STATE_POLL)
        _state.update { it.copy(poll = null) }
    }

    fun chooseType(id: String) {
        savedState[STATE_TYPE] = id
        _state.update { it.copy(typeId = id) }
        changedByUser()
    }

    /** Saves this post's draft now, if the user wrote, chose or uploaded anything; one with nothing in it goes. */
    fun saveDraft() {
        pendingSave?.cancel()
        if (changed && !finished) drafts.saveDraftInBackground(draft(content))
    }

    /**
     * The quick-reply bar hands the post over to the full editor: its draft is saved now and goes on there, and is no
     * longer saved from here.
     */
    fun handOver() {
        saveDraft()
        finished = true
    }

    /** 放弃: the post is thrown away with its draft, as the editor closes. */
    fun discardDraft() {
        pendingSave?.cancel()
        finished = true
        drafts.deleteDraftInBackground(draftKey)
    }

    /** 清空: the restored draft goes, and the editor starts again as it would have without it. */
    fun clearDraft() {
        pendingSave?.cancel()
        drafts.deleteDraftInBackground(draftKey)
        // Its images no longer go with the post; those the forum's editor lists are still there to ask about.
        info?.let { editor ->
            val dropped = _state.value.images.map(EditorImage::id)
            editor.newAttaches.removeAll(dropped)
            editor.allImages.removeAll(dropped.filter { it !in forumImages })
        }
        setChanged(false)
        savedState.remove<String>(STATE_TYPE)
        savedState[STATE_SUBJECT] = ""
        removePoll()
        _state.update { it.copy(subject = "", typeId = "0", images = emptyList(), imageNumbers = emptyMap()) }
        replaceContent("", -1)
        info?.let(::show)
    }

    /**
     * Fills the editor from [draft] as it opens, unless the user started first, and says so. After the process ended,
     * the editor has the rest back already, so only the images come from the draft.
     */
    private fun restore(draft: Draft) {
        val images = draft.images.map { EditorImage(it.id, it.thumb, it.data) }
        if (threadTitle == null) {
            threadTitle = draft.threadTitle
            savedState[PostActivity.ARG_THREAD_TITLE_KEY] = draft.threadTitle
        }
        if (returning) {
            if (_state.value.images.isEmpty()) addImages(images)
            return
        }
        if (changed) return
        // Its images numbered as its text has them, then the rest as they were uploaded.
        number(imageIds(draft.content))
        addImages(images)
        draft.typeId?.let { type ->
            savedState[STATE_TYPE] = type
            _state.update { it.copy(typeId = type) }
        }
        savedState[STATE_SUBJECT] = draft.subject
        _state.update { it.copy(subject = draft.subject) }
        draft.poll?.let { poll ->
            applyPoll(poll)
            if (info?.pollFields == null) load()
        }
        replaceContent(draft.content, -1)
        setChanged(true)
        if (!continued) _events.trySend(Event.DraftRestored)
    }

    /**
     * The quick-reply bar moved its post here, from a reply to or a quote of a floor to a reply to the thread: [text]
     * and the [images] uploaded for it go on here, in place of this post's draft.
     */
    fun takeOver(text: String, images: List<EditorImage>) {
        addImages(images)
        replaceContent(text, -1)
        changedByUser()
    }

    /** Images uploaded earlier: they show as they did, and they go with the post. */
    private fun addImages(images: List<EditorImage>) {
        _state.update { it.copy(images = it.images + images) }
        number(images.map(EditorImage::id))
        info?.let { editor -> images.forEach { attach(editor, it.id) } }
    }

    /** The draft of this post, with [text]. */
    private fun draft(text: String): Draft {
        val state = _state.value
        return Draft(
            mode, fid, tid, pid, page, floor, state.floorAuthor, state.quote, state.subject, text, savedState[STATE_TYPE],
            state.images.map { DraftImage(it.id, it.data) },
            state.poll,
            threadTitle = threadTitle,
            forumName = forumName,
        )
    }

    /** The user changed the post: its draft is saved a moment later, once they pause. */
    private fun changedByUser() {
        setChanged(true)
        pendingSave?.cancel()
        pendingSave = viewModelScope.launch {
            delay(DRAFT_DELAY_MS)
            saveDraft()
        }
    }

    private fun setChanged(value: Boolean) {
        changed = value
        savedState[STATE_CHANGED] = value
    }

    /** 恢复输入内容: offers the latest drafts of other posts. */
    fun showDrafts() {
        drafts.getSavedContentsInBackground(draftKey) { contents ->
            if (contents.isNullOrEmpty()) _events.trySend(Event.Message("没有之前输入的内容"))
            else _state.update { it.copy(drafts = contents.toList()) }
        }
    }

    fun closeDrafts() = _state.update { it.copy(drafts = null) }

    /** Adds [draft] to the end of the text, on a line of its own. */
    fun restoreDraft(draft: String) {
        var text = content
        if (text.isNotEmpty() && !text.endsWith("\n")) text += "\n"
        text += draft
        replaceContent(text, text.length)
        changedByUser()
        closeDrafts()
    }

    /** Whether images can be picked now: they upload with the forum's editor, which may still be on its way. */
    fun canUploadImages(): Boolean {
        // The quick-reply bar's post loads the editor once the images are picked.
        if (info != null || quick) return true
        load()
        _events.trySend(Event.Message("请等待信息收集结束再选择图片"))
        return false
    }

    /** 压缩 or 原图, for the images added from now on; the choice is kept for the next post too. */
    fun setOriginalImages(original: Boolean) {
        settings.isUploadOriginal = original
        _state.update { it.copy(originalImages = original) }
    }

    /** Uploads the image whose upload failed again, once. */
    fun retryImage(uri: Uri) {
        if (_state.value.upload != null || _state.value.failedImages.none { it.uri == uri }) return
        uploadImages(listOf(uri))
    }

    /** Uploads [uris] one at a time; each uploaded image goes into the text at the cursor. */
    fun uploadImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val fresh = uris.filter { it !in uploaded }
        if (fresh.isEmpty()) {
            _events.trySend(Event.Message("选择的图片重复"))
            return
        }
        val editor = info
        if (editor == null) {
            if (quick) {
                uploadWhenLoaded = uploadWhenLoaded.orEmpty() + fresh
                load()
                return
            }
            _events.trySend(Event.Message("无法获取发帖信息"))
            return
        }
        // The forum's editor gave nothing to upload with: no image goes, and no request.
        if (editor.uid.isNullOrEmpty() || editor.hash.isNullOrEmpty()) {
            _events.trySend(Event.Message("论坛没有给出上传图片所需的信息，无法上传"))
            return
        }
        _state.update { it.copy(upload = 1 to fresh.size) }
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) {
                _state.update { it.copy(upload = current + 1 to total) }
            }

            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                // Here, off the main thread, the thumbnail is made into what the draft keeps.
                val data = thumbtail?.let(DraftImage::encode)
                viewModelScope.launch { imageDone(uri, imgId, thumbtail, data, message, detail) }
            }
        }
        // UploadImgHelper reads files and compresses them, blocking, and sends them; closing the editor stops it. 原图
        // sends images unchanged where the forum allows.
        val original = _state.value.originalImages
        viewModelScope.launch {
            withContext(Dispatchers.IO) { uploaders.create(listener, editor.uid, editor.hash, fresh.toTypedArray(), original).upload() }
            _state.update { it.copy(upload = null) }
        }
    }

    private fun imageDone(uri: Uri, imgId: String?, thumb: Bitmap?, data: ByteArray?, message: String?, detail: String?) {
        if (imgId.isNullOrEmpty() || imgId.length < 2 || !imgId.all(Char::isDigit)) {
            // It stays where it was in the row, or joins its end.
            _state.update { state ->
                val failed = FailedImage(uri, thumb)
                val at = state.failedImages.indexOfFirst { it.uri == uri }
                state.copy(failedImages = if (at < 0) state.failedImages + failed else state.failedImages.toMutableList().apply { set(at, failed) })
            }
            _events.trySend(Event.UploadFailed("图片上传失败：" + Utils.nullToText(message), detail))
            return
        }
        uploaded += uri
        _state.update { state -> state.copy(failedImages = state.failedImages.filter { it.uri != uri }) }
        _state.update { it.copy(images = it.images + EditorImage(imgId, thumb, data)) }
        number(listOf(imgId))
        insertImage(imgId)
    }

    /** Puts image [imgId] in the text at the cursor, on a line of its own. */
    fun insertImage(imgId: String) {
        val at = cursor.takeIf { it in 0..content.length } ?: content.length
        var code = "[attachimg]$imgId[/attachimg]\n"
        if (at > 0 && content[at - 1] != '\n') code = "\n$code"
        replaceContent(content.substring(0, at) + code + content.substring(at), at + code.length)
        info?.let { attach(it, imgId) }
        changedByUser()
    }

    /** Image [imgId] goes with the post. */
    private fun attach(editor: PrePostInfoBean, imgId: String) {
        editor.addNewAttach(imgId)
        editor.addImage(imgId)
    }

    /** Checks the post and sends it; [delete] deletes the edited post instead. */
    fun send(delete: Boolean = false) {
        // Sent already: a second tap before the editor closes sends nothing.
        if (finished) return
        val editor = info
        if (editor == null && !quick) {
            load()
            _events.trySend(Event.Message("请等待信息收集结束再发送"))
            return
        }
        // Deleting the post needs none of the checks of what it says.
        if (delete) {
            editor?.let { submit(it, content, delete = true) }
            return
        }
        val state = _state.value
        if (mode == PostHelper.MODE_NEW_THREAD && fid == HiUtils.FID_BS && state.typeId == "0") {
            _events.trySend(Event.Message("B&S版发帖必须指定分类"))
            return
        }
        if (state.showSubject) {
            val words = Utils.getWordCount(state.subject)
            if (words < 5) return message("主题字数必须大于 5")
            if (words > 80) return message("主题字数必须少于 80")
        }
        if (Utils.getWordCount(content) < 5) return message("帖子内容字数必须大于 5")
        // The quick-reply bar's post loads the forum's editor only now, once the text is fit to send; it is sent then.
        if (editor == null) {
            sendWhenLoaded = true
            load()
            return
        }
        val poll = state.poll
        if (poll != null) {
            val fields = editor.pollFields ?: return message("请等待投票设置收集结束再发送")
            poll.error(fields)?.let { return message(it) }
        }

        // Images uploaded for the post but not in its text: keep them or drop them.
        val unused = editor.allImages.filter { "[attachimg]$it[/attachimg]" !in content }
        if (unused.isNotEmpty()) {
            _state.update { it.copy(unusedImages = unused) }
            return
        }
        submit(editor, content, delete = false)
    }

    /** 保留图片: the unused images go at the end of the text, before the tail. */
    fun keepUnusedImages() {
        val editor = info ?: return
        val unused = _state.value.unusedImages
        _state.update { it.copy(unusedImages = emptyList()) }
        val tail = settings.tailStr
        val endsWithTail = tail.isNotEmpty() && content.trim().endsWith(tail)
        val text = StringBuilder(if (endsWithTail) content.substring(0, content.lastIndexOf(tail)) else content).append("\n")
        for (id in unused) {
            text.append("[attachimg]").append(id).append("[/attachimg]").append("\n")
            editor.addNewAttach(id)
        }
        if (endsWithTail) text.append(tail)
        submit(editor, text.toString(), delete = false)
    }

    /** 丢弃图片: the unused images are deleted from the forum with the post. */
    fun discardUnusedImages() {
        val editor = info ?: return
        _state.value.unusedImages.forEach(editor::addDeleteAttach)
        _state.update { it.copy(unusedImages = emptyList()) }
        submit(editor, content, delete = false)
    }

    fun keepWriting() = _state.update { it.copy(unusedImages = emptyList()) }

    private fun submit(editor: PrePostInfoBean, text: String, delete: Boolean) {
        if (finished) return
        val state = _state.value
        val post = PostBean().apply {
            content = text
            tid = this@PostViewModel.tid
            page = this@PostViewModel.page
            pid = this@PostViewModel.pid
            fid = this@PostViewModel.fid
            typeid = state.typeId
            subject = state.subject
            floor = this@PostViewModel.floor
            isDelete = delete
            this.poll = state.poll?.let { poll -> info?.pollFields?.let(poll::toPost) }
        }
        // The draft, as sent, stays until the forum takes the post: if it doesn't, the editor restores it next time.
        pendingSave?.cancel()
        if (changed) drafts.saveDraftInBackground(draft(text))
        finished = true
        sender.send(parentSessionId, mode, editor, post, draft(text))
        _events.trySend(Event.Sent)
    }

    private fun message(text: String) {
        _events.trySend(Event.Message(text))
    }

    /** Replaces the text, the cursor then at [cursor] (-1 for the end); the text box follows. */
    private fun replaceContent(text: String, cursor: Int) {
        content = text
        savedState[STATE_CONTENT] = text
        setCursor(if (cursor < 0) text.length else cursor)
        // An edited post's images, a draft's, or those of a text put in: numbered as they come in it.
        number(imageIds(text))
        _state.update { it.copy(textVersion = it.textVersion + 1) }
    }

    /** Gives the images [ids] that have no number yet the next ones, in order. */
    private fun number(ids: List<String>) {
        _state.update { state ->
            val numbers = LinkedHashMap(state.imageNumbers)
            ids.forEach { if (it !in numbers) numbers[it] = numbers.size + 1 }
            if (numbers.size == state.imageNumbers.size) state else state.copy(imageNumbers = numbers)
        }
    }

    private companion object {
        const val STATE_OPENED = "editor_opened"
        const val STATE_CONTENT = "editor_content"
        const val STATE_CURSOR = "editor_cursor"
        const val STATE_SUBJECT = "editor_subject"
        const val STATE_TYPE = "editor_type"
        const val STATE_CHANGED = "editor_changed"
        const val STATE_POLL = "editor_poll"

        /** The forum's answer to a poll form in a forum without polls (`EditorParser`). */
        const val POLL_NOT_ALLOWED = "这个版块不能发起投票"

        /** The draft is saved once the user pauses this long. */
        const val DRAFT_DELAY_MS = 1000L
    }
}
