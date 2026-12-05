package com.lichader.hipdanext.ui.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.thread.ReadingPositions
import com.lichader.hipdanext.data.thread.ThreadRepository
import com.lichader.hipdanext.data.thread.ThreadUpdates
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.thread.Post
import com.lichader.hipdanext.forum.thread.ThreadPage
import com.lichader.hipdanext.job.ThreadUpdatedEvent
import com.lichader.hipdanext.ui.ForumErrorFormatter
import com.lichader.hipdanext.utils.HiUtils
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The redesigned thread screen: one page of a thread at a time, drawn from the structured posts. */
@HiltViewModel
class ThreadScreenViewModel @Inject constructor(
    private val repository: ThreadRepository,
    private val errors: ForumErrorFormatter,
    private val threadUpdates: ThreadUpdates,
    private val positions: ReadingPositions,
) : ViewModel() {

    data class UiState(
        val tid: String = "",
        val title: String = "",
        /** The thread's forum, once a page told it; 0 before. */
        val fid: Int = 0,
        /** The page shown, from 1; 0 before the first page loads. */
        val page: Int = 0,
        val lastPage: Int = 0,
        val posts: List<Post> = emptyList(),
        val loading: Boolean = false,
        /** Why the last load failed, until the next one. */
        val error: String? = null,
        val loggedOut: Boolean = false,
        /** Only the thread author's posts, whose uid this is; null for everyone's. */
        val authorOnly: String? = null,
        /** The post to bring into view when the page shows, such as the last post or one a link points at. */
        val scrollTo: ScrollTarget = ScrollTarget.Top,
        /** A user's warnings in the thread, while they are shown. */
        val warnings: WarningsText? = null,
    )

    /** Warnings as the current thread screen shows them: the box's title, then its lines and notes. */
    data class WarningsText(val title: String, val text: String)

    sealed interface ScrollTarget {
        data object Top : ScrollTarget
        data object LastPost : ScrollTarget
        data class Post(val pid: String) : ScrollTarget
        /** Where the reader left the thread: this floor, or the last one before it on the page. */
        data class Floor(val floor: Int) : ScrollTarget
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /** The floor at the top of the screen, while it isn't saved yet. */
    private var readFloor: Int? = null

    /**
     * Opens thread [tid] at [page], at its last post if [atLastPost], or at post [pid] when one is given, as a link
     * or a notification can ask; [title] shows until the page tells it. Asked for its first page, the thread opens
     * where the reader left it last time, which costs no more requests than its first page.
     */
    fun open(tid: String, title: String, page: Int, atLastPost: Boolean, pid: String? = null) {
        if (_state.value.tid == tid) return // Already open, as after a rotation.
        saveReadingPosition() // Of the thread shown before, beside the thread list.
        _state.value = UiState(tid = tid, title = title)
        when {
            pid != null -> load(ScrollTarget.Post(pid)) { repository.pageOfPost(pid, tid) }
            atLastPost || page < 1 -> load(if (atLastPost) ScrollTarget.LastPost else ScrollTarget.Top) {
                if (page < 1) repository.lastPage(tid) else repository.page(tid, page, null)
            }
            page > 1 -> load(ScrollTarget.Top) { repository.page(tid, page, null) }
            else -> loadAt {
                val left = positions.lastRead(tid)
                if (left == null) ScrollTarget.Top to repository.page(tid, 1, null)
                else ScrollTarget.Floor(left.floor) to repository.page(tid, left.page, null)
            }
        }
    }

    /** The reader has [floor] at the top of the screen; it is saved when they leave the thread. */
    fun reading(floor: Int) {
        // In 只看楼主 the pages hold other posts, so the place isn't kept.
        if (_state.value.authorOnly == null && _state.value.posts.any { it.floor == floor }) readFloor = floor
    }

    /** Keeps where the reader is in the thread, for the next time it opens. */
    fun saveReadingPosition() {
        val floor = readFloor ?: return
        readFloor = null
        positions.save(_state.value.tid, floor)
    }

    override fun onCleared() = saveReadingPosition()

    /** Opens the page holding post [pid], with that post in view. */
    fun openPost(pid: String, tid: String?) {
        if (_state.value.posts.any { it.pid == pid }) {
            _state.update { it.copy(scrollTo = ScrollTarget.Post(pid)) }
            return
        }
        load(ScrollTarget.Post(pid)) { repository.pageOfPost(pid, tid) }
    }

    fun goTo(page: Int) {
        val state = _state.value
        if (page < 1 || page > state.lastPage || state.tid.isEmpty()) return
        load(ScrollTarget.Top) { repository.page(state.tid, page, state.authorOnly) }
    }

    /** Opens the thread's last page at its last post, as after the user replied. */
    fun openLatest() {
        val state = _state.value
        if (state.tid.isEmpty()) return
        _state.update { it.copy(authorOnly = null) }
        load(ScrollTarget.LastPost) { repository.lastPage(state.tid) }
    }

    fun refresh() {
        val state = _state.value
        if (state.tid.isEmpty()) return
        load(ScrollTarget.Top) { repository.page(state.tid, state.page.coerceAtLeast(1), state.authorOnly) }
    }

    /** Shows only the thread author's posts, from their first page, or everyone's again. */
    fun toggleAuthorOnly() {
        val state = _state.value
        if (state.tid.isEmpty()) return
        if (state.authorOnly != null) {
            _state.update { it.copy(authorOnly = null) }
            load(ScrollTarget.Top) { repository.page(state.tid, 1, null) }
        } else {
            load(ScrollTarget.Top) {
                val author = repository.authorId(state.tid)
                _state.update { it.copy(authorOnly = author) }
                repository.page(state.tid, 1, author)
            }
        }
    }

    /** Reads the warnings user [uid] got in this thread, to show them; a failure is a message. */
    fun showWarnings(uid: String) {
        val tid = _state.value.tid
        viewModelScope.launch {
            val shown = try {
                val warnings = repository.warnings(tid, uid)
                WarningsText(warnings.title, warnings.rows.joinToString("") { it + "\n" } + "\n\n" + warnings.notes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = errors.format(e)) }
                return@launch
            }
            _state.update { it.copy(warnings = shown) }
        }
    }

    fun closeWarnings() {
        _state.update { it.copy(warnings = null) }
    }

    /** The screen brought [ScrollTarget] into view. */
    fun scrolled() {
        _state.update { it.copy(scrollTo = ScrollTarget.Top) }
    }

    private fun load(target: ScrollTarget, fetch: suspend () -> ThreadPage) = loadAt { target to fetch() }

    /** Loads the page [fetch] gives, with what to bring into view on it. */
    private fun loadAt(fetch: suspend () -> Pair<ScrollTarget, ThreadPage>) {
        loadJob?.cancel()
        _state.update { it.copy(loading = true, error = null) }
        loadJob = viewModelScope.launch {
            try {
                val (target, page) = fetch()
                _state.update {
                    it.copy(
                        tid = page.tid ?: it.tid,
                        title = page.title ?: it.title,
                        fid = if (page.fid > 0) page.fid else it.fid,
                        page = page.page,
                        lastPage = page.lastPage,
                        posts = page.posts,
                        loading = false,
                        loggedOut = false,
                        scrollTo = target,
                    )
                }
                if (_state.value.authorOnly == null) announceUpdate(page)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ForumException.NotLoggedIn) {
                _state.update { it.copy(loading = false, loggedOut = true) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = if (e is ForumException.Parse) "页面加载失败" else errors.format(e)) }
            }
        }
    }

    /** Tells the thread list the thread's title and reply count, read from its last page, as the current screen does. */
    private fun announceUpdate(page: ThreadPage) {
        val last = page.posts.lastOrNull() ?: return
        val tid = page.tid ?: return
        if (page.page != page.lastPage || !HiUtils.isForumValid(page.fid)) return
        threadUpdates.send(ThreadUpdatedEvent().apply {
            mFid = page.fid
            mTid = tid
            mTitle = page.title
            mReplyCount = last.floor - 1
        })
    }
}
