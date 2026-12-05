package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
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
import com.lichader.hipdanext.ui.smiley.SmileySpans
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Utils
import com.vdurmont.emoji.EmojiParser
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

/** An image uploaded while writing: the forum's ID, and its thumbnail if the app could make one. */
class EditorImage(val id: String, val thumb: Bitmap?)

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
    /** While images upload: which one (from 1) is being sent, of how many. */
    val upload: Pair<Int, Int>? = null,
    /** Seconds until the forum takes another post. */
    val waitSeconds: Int = 0,
    /** For an edit: whether the forum lets the post be deleted. */
    val deletable: Boolean = false,
    /** Images the post would send that its text doesn't show: the editor asks whether to keep them. */
    val unusedImages: List<String> = emptyList(),
    /** The earlier drafts 恢复输入内容 offers, while it does. */
    val drafts: List<Content>? = null,
    /** Something was written or uploaded, so leaving asks first. */
    val hasInput: Boolean = false,
    val textVersion: Int = 0,
)

/**
 * The post editor, for a new thread, a reply, a reply to or a quote of a post, and an edit: loads the forum's editor,
 * uploads images, keeps drafts and checks the post before [EditorSender] sends it, as the old `PostFragment` did.
 * The arguments are the screen's (`PostActivity.ARG_*`).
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
    }

    private val mode: Int = savedState[PostActivity.ARG_MODE_KEY] ?: PostHelper.MODE_REPLY_THREAD
    private val fid: Int = savedState[PostActivity.ARG_FID_KEY] ?: 0
    private val tid: String? = savedState[PostActivity.ARG_TID_KEY]
    private val pid: String? = savedState[PostActivity.ARG_PID_KEY]
    private val page: Int = savedState[PostActivity.ARG_PAGE_KEY] ?: 0
    private val floor: Int = savedState[PostActivity.ARG_FLOOR_KEY] ?: 0
    private val parentSessionId: String = savedState.get<String>(PostActivity.ARG_PARENT_ID).orEmpty()

    /** The drafts of this post are kept under this ID. */
    val sessionId: String = savedState[STATE_SESSION] ?: UUID.randomUUID().toString().also { savedState[STATE_SESSION] = it }

    /** The post's text. */
    var content: String = savedState[STATE_CONTENT] ?: savedState[PostActivity.ARG_TEXT_KEY] ?: ""
        private set

    /** Where the cursor is in [content]. */
    var cursor: Int = savedState[STATE_CURSOR] ?: -1
        private set

    private var info: PrePostInfoBean? = null
    private var loads = 0
    private var lastSaved = -1L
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
        ),
    )
    val state: StateFlow<EditorState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    init {
        updateHasInput()
        load()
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
        viewModelScope.launch {
            try {
                val editor = EditorBeans.of(repository.editor(EditorBeans.kind(mode, fid, tid, pid)), mode)
                info = editor
                show(editor)
                if (loads > 1) _events.send(Event.Message("收集信息成功"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _events.send(Event.LoadFailed(errors.format(e)))
            } finally {
                _state.update { it.copy(loading = false) }
            }
        }
    }

    /** Fills in what the forum's editor holds: the edited post's text and subject, the thread types. */
    private fun show(editor: PrePostInfoBean) {
        if (content.isEmpty() && !editor.text.isNullOrEmpty()) replaceContent(EmojiParser.parseToUnicode(editor.text), -1)
        val current = _state.value
        val subject = if (current.subject.isEmpty() && !editor.subject.isNullOrEmpty()) EmojiParser.parseToUnicode(editor.subject) else null
        subject?.let { savedState[STATE_SUBJECT] = it }
        _state.update {
            it.copy(
                types = editor.typeValues,
                typeId = editor.typeId,
                deletable = editor.isDeleteable,
                subject = subject ?: it.subject,
                showSubject = it.showSubject || subject != null,
            )
        }
        updateHasInput()
    }

    fun setContent(text: String) {
        if (text == content) return
        content = text
        savedState[STATE_CONTENT] = text
        updateHasInput()
        // While writing, at most every three seconds.
        if (SystemClock.uptimeMillis() - lastSaved > DRAFT_INTERVAL_MS) saveDraft()
    }

    fun setCursor(position: Int) {
        cursor = position
        savedState[STATE_CURSOR] = position
    }

    fun setSubject(text: String) {
        savedState[STATE_SUBJECT] = text
        _state.update { it.copy(subject = text) }
        updateHasInput()
    }

    fun chooseType(id: String) = _state.update { it.copy(typeId = id) }

    /** Saves the text as this post's draft. */
    fun saveDraft() {
        lastSaved = SystemClock.uptimeMillis()
        drafts.saveContentInBackground(sessionId, content)
    }

    /** 恢复输入内容: offers the latest drafts of other posts. */
    fun showDrafts() {
        drafts.getSavedContentsInBackground(sessionId) { contents ->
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
        closeDrafts()
    }

    /** Whether images can be picked now: they upload with the forum's editor, which may still be on its way. */
    fun canUploadImages(): Boolean {
        if (info != null) return true
        load()
        _events.trySend(Event.Message("请等待信息收集结束再选择图片"))
        return false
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
            _events.trySend(Event.Message("无法获取发帖信息"))
            return
        }
        _state.update { it.copy(upload = 1 to fresh.size) }
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) {
                _state.update { it.copy(upload = current + 1 to total) }
            }

            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                viewModelScope.launch { imageDone(uri, imgId, thumbtail, message, detail) }
            }
        }
        // UploadImgHelper reads files, compresses and sends, blocking. Images are sent unchanged where the forum allows.
        viewModelScope.launch {
            withContext(Dispatchers.IO) { uploaders.create(listener, editor.uid, editor.hash, fresh.toTypedArray(), true).upload() }
            _state.update { it.copy(upload = null) }
        }
    }

    private fun imageDone(uri: Uri, imgId: String?, thumb: Bitmap?, message: String?, detail: String?) {
        if (imgId.isNullOrEmpty() || imgId.length < 2 || !imgId.all(Char::isDigit)) {
            _events.trySend(Event.UploadFailed("图片上传失败：" + Utils.nullToText(message), detail))
            return
        }
        uploaded += uri
        // The text box draws the image where its code is.
        SmileySpans.addThumbnail(imgId, thumb)
        _state.update { it.copy(images = it.images + EditorImage(imgId, thumb)) }
        insertImage(imgId)
    }

    /** Puts image [imgId] in the text at the cursor, on a line of its own. */
    fun insertImage(imgId: String) {
        val at = cursor.takeIf { it in 0..content.length } ?: content.length
        var code = "[attachimg]$imgId[/attachimg]\n"
        if (at > 0 && content[at - 1] != '\n') code = "\n$code"
        replaceContent(content.substring(0, at) + code + content.substring(at), at + code.length)
        info?.addNewAttach(imgId)
        info?.addImage(imgId)
    }

    /** Checks the post and sends it; [delete] deletes the edited post instead. */
    fun send(delete: Boolean = false) {
        val editor = info
        if (editor == null) {
            load()
            _events.trySend(Event.Message("请等待信息收集结束再发送"))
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

        // Images uploaded for the post but not in its text: keep them or drop them.
        val unused = editor.allImages.filter { "[attachimg]$it[/attachimg]" !in content }
        if (unused.isNotEmpty() && !delete) {
            _state.update { it.copy(unusedImages = unused) }
            return
        }
        submit(editor, content, delete)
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
        }
        sender.send(parentSessionId, mode, editor, post)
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
        _state.update { it.copy(textVersion = it.textVersion + 1) }
        updateHasInput()
    }

    private fun updateHasInput() {
        val has = content.isNotEmpty() || _state.value.subject.isNotEmpty() || _state.value.images.isNotEmpty()
        if (has != _state.value.hasInput) _state.update { it.copy(hasInput = has) }
    }

    private companion object {
        const val STATE_SESSION = "editor_session"
        const val STATE_CONTENT = "editor_content"
        const val STATE_CURSOR = "editor_cursor"
        const val STATE_SUBJECT = "editor_subject"
        const val DRAFT_INTERVAL_MS = 3000L
    }
}
