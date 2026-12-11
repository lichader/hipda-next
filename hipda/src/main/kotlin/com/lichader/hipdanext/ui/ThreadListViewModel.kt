package com.lichader.hipdanext.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.site.NetworkCache
import com.lichader.hipdanext.data.threads.ThreadListCache
import com.lichader.hipdanext.data.threads.ThreadListRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.threads.ThreadSummary
import com.lichader.hipdanext.forum.threads.ThreadType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A forum's thread list: its pages, paging and loading state. */
@HiltViewModel
class ThreadListViewModel @Inject constructor(
    private val repository: ThreadListRepository,
    private val errors: ForumErrorFormatter,
    private val saved: ThreadListCache,
    private val networkCache: NetworkCache,
) : ViewModel() {

    data class UiState(
        val threads: List<ThreadSummary> = emptyList(),
        val loading: Boolean = false,
        /** The forum's thread types, 全部 first, from its first page; empty if it has none. */
        val types: List<ThreadType> = emptyList(),
        /** The threads are the ones saved when the list was last shown, while the first page loads again. */
        val refreshingSaved: Boolean = false,
        /**
         * Why the forum can't be opened, when that is why the first page failed: the page says so in place of the list
         * until the user asks again.
         */
        val down: String? = null,
        /**
         * The phone has no network, so nothing was asked: the threads are the ones loaded at this time, in
         * milliseconds since the epoch, until the user asks again. Null otherwise.
         */
        val offline: Long? = null,
    )

    sealed interface Event {
        /** Page [page] loaded; page 1 replaced the list. */
        data class Loaded(val page: Int) : Event

        data class Failed(val message: String) : Event

        /** The session expired and logging in again failed. */
        object NotLoggedIn : Event

        /** The account's uid became known; the account header can show it. */
        object UidLearned : Event

        /** The forum no longer offers the type that was asked for; the list loads all types, and the type is forgotten. */
        object StaleType : Event

        /** The first page showed no threads; following pages load automatically. */
        object FirstPageEmpty : Event

        /** There was no network, so nothing was asked: the list shows what it had, or what was saved, or says why. */
        object Offline : Event
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    private var forumId = 0
    private var typeId: String? = null
    private var page = 1
    private var loadJob: Job? = null

    /** A later page added no threads, so the list has no more: [loadMore] asks nothing until page 1 loads again. */
    private var atEnd = false

    /** When the first page of the threads shown was loaded, and their type. */
    private var loadedAt = 0L
    private var shownType: String? = null

    /** The time now, for [UiState.offline]. */
    internal var clock: () -> Long = System::currentTimeMillis

    val isLoading: Boolean get() = _state.value.loading

    fun setForum(forumId: Int) {
        this.forumId = forumId
    }

    /** Shows threads of type [typeId] only, or of all types if it is empty; see [ThreadListRepository.page]. */
    fun setType(typeId: String?) {
        this.typeId = typeId
    }

    /** Loads the first page unless the list has threads, is loading, or says why the forum can't be opened. */
    fun start() {
        if (_state.value.threads.isEmpty() && !isLoading && _state.value.down == null) load(1)
    }

    fun refresh() {
        loadJob?.cancel()
        load(1)
    }

    fun loadMore() {
        if (!isLoading && _state.value.down == null && !atEnd) load(page + 1)
    }

    /**
     * 清除网络缓存后重试: clears the network cache, keeping the login, then loads the first page, with one request.
     */
    fun clearCacheAndRetry() {
        if (isLoading) return
        if (errors.offline) return refresh()
        loadJob?.cancel()
        _state.update { it.copy(loading = true, down = null) }
        loadJob = viewModelScope.launch {
            try {
                networkCache.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // What it cleared stays cleared; the request goes anyway.
            }
            fetch(1)
        }
    }

    /** Shows a thread's new title, if known, and reply count, after it was read or replied to. */
    fun updateThread(tid: String, title: String?, replyCount: Int) {
        _state.update { state ->
            state.copy(threads = state.threads.map { if (it.tid == tid) it.copy(title = title ?: it.title, replyCount = replyCount.toString()) else it })
        }
    }

    fun clear() {
        loadJob?.cancel()
        atEnd = false
        _state.value = UiState()
    }

    /**
     * Loads page [page]. An empty list first shows the first page as it was last shown, if it was. Without a network
     * it asks nothing; see [showOffline].
     */
    private fun load(page: Int) {
        if (errors.offline) {
            loadJob = viewModelScope.launch { showOffline(page) }
            return
        }
        val showSaved = page == 1 && _state.value.threads.isEmpty()
        // Asking again from the no-network banner refreshes the rows it was over, as pulling does.
        val again = page == 1 && _state.value.offline != null && shownType == typeId
        _state.update { it.copy(loading = true, down = null, offline = null, refreshingSaved = it.refreshingSaved || again) }
        loadJob = viewModelScope.launch {
            if (showSaved) {
                saved.read(forumId, typeId)?.takeIf { it.threads.isNotEmpty() }?.let { list ->
                    loadedAt = list.savedAt
                    shownType = typeId
                    _state.update { it.copy(threads = list.threads, types = it.types.ifEmpty { list.types }, refreshingSaved = true) }
                }
            }
            fetch(page)
        }
    }

    /**
     * No network, so nothing is asked: the list keeps its threads, or shows the first page saved for the forum and
     * type, with the time they were loaded. With neither, it says there is no network in place of the list.
     */
    private suspend fun showOffline(page: Int) {
        val shown = _state.value
        if (shown.threads.isNotEmpty() && shownType == typeId) {
            _state.update { it.copy(loading = false, refreshingSaved = false, down = null, offline = loadedAt) }
        } else if (page == 1) {
            val list = saved.read(forumId, typeId)?.takeIf { it.threads.isNotEmpty() }
            if (list != null) {
                loadedAt = list.savedAt
                shownType = typeId
                _state.value = UiState(list.threads, types = shown.types.ifEmpty { list.types }, offline = list.savedAt)
            } else {
                _state.value = UiState(types = shown.types, down = ForumErrorFormatter.NO_NETWORK)
            }
        }
        _events.send(Event.Offline)
    }

    private suspend fun fetch(page: Int) {
        try {
            val result = repository.page(forumId, page, typeId)
            if (page == 1 && !typeId.isNullOrEmpty() && result.types.none { it.id == typeId }) {
                typeId = ""
                _events.send(Event.StaleType)
                return fetch(1)
            }
            this.page = page
            if (page == 1) {
                loadedAt = clock()
                shownType = typeId
            }
            val old = _state.value.threads
            val threads = if (page == 1) result.threads else old + result.threads.filter { new -> old.none { it.tid == new.tid } }
            val types = if (page == 1) result.types else _state.value.types
            // A later page that adds no threads, as past the end of a small forum or type, ends the list: the pages
            // after it would only cost requests.
            atEnd = page > 1 && threads.size == old.size
            val fill = page <= AUTO_LOAD_PAGES && threads.size < MIN_THREADS && !atEnd
            _state.value = UiState(threads, loading = fill, types = types)
            if (page == 1) saved.save(forumId, typeId, result.threads, result.types)
            if (result.learnedUid) _events.send(Event.UidLearned)
            _events.send(Event.Loaded(page))
            // Fill a short list, as when many sticky or blacklisted threads were left out.
            if (fill) {
                if (page == 1 && threads.isEmpty()) _events.send(Event.FirstPageEmpty)
                fetch(page + 1)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ForumException.NotLoggedIn) {
            _state.value = UiState()
            _events.send(Event.NotLoggedIn)
        } catch (e: Exception) {
            // The network went while the page was on its way: the list stays, as when there was none to begin with.
            if (errors.offline && _state.value.threads.isNotEmpty() && shownType == typeId) return showOffline(page)
            // The first page failing because the forum can't be opened says so in place of the list.
            val down = if (page == 1) errors.forumDown(e) else null
            if (down != null) {
                _state.value = UiState(types = _state.value.types, down = down)
                return
            }
            _state.update { it.copy(loading = false, refreshingSaved = false) }
            _events.send(Event.Failed(if (e is ForumException.Parse) "页面加载失败" else errors.format(e)))
        }
    }

    private companion object {
        const val MIN_THREADS = 10
        const val AUTO_LOAD_PAGES = 5
    }
}
