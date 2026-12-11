package com.lichader.hipdanext.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.bean.SearchBean
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.favorites.FavoritesRepository
import com.lichader.hipdanext.data.favorites.SavedChange
import com.lichader.hipdanext.data.lists.SimpleListRepository
import com.lichader.hipdanext.data.lists.SimpleListType
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.SavedThreads
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** One of the simple lists ([SimpleListType]): its pages and loading state. */
@HiltViewModel
class SimpleListViewModel @Inject constructor(
    private val repository: SimpleListRepository,
    favorites: FavoritesRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    data class UiState(
        val items: List<ListItem> = emptyList(),
        val loading: Boolean = false,
        /** Every page is loaded, so [items] is the whole list. */
        val complete: Boolean = false,
        /** Why the last page failed to load, until the next load starts. */
        val error: String? = null,
        /**
         * A search came back empty soon after the one before, so the forum may have refused it: the seconds left,
         * counting down to 0, before it may be sent again. Null otherwise.
         */
        val searchWait: Int? = null,
    )

    sealed interface Event {
        /** A page loaded; [empty] if it had no items. */
        data class Loaded(val empty: Boolean) : Event

        data class Failed(val message: String) : Event

        /** The session expired and logging in again failed. */
        object NotLoggedIn : Event
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val stale = MutableStateFlow(false)

    /**
     * True once when the list, favorites or attention, missed an addition it can't draw a row for and isn't loading:
     * the screen shows it, so it should load page 1. The list never loads on its own.
     */
    val reloadNeeded: Flow<Boolean> = combine(stale, _state) { stale, state -> stale && !state.loading }.distinctUntilChanged()

    private val _events = Channel<Event>(Channel.BUFFERED)
    val events: Flow<Event> = _events.receiveAsFlow()

    init {
        viewModelScope.launch { favorites.changes.collect(::onSavedChange) }
    }

    /** The list's type; set once by [init], changed by [switchType]. */
    var type: SimpleListType? = null
        private set
    private var page = 1
    private var maxPage = 0
    private var searchId: String? = null
    private var loadJob: Job? = null
    private var countdown: Job? = null

    /** The page 1 being loaded is to show every item as read. */
    private var allRead = false

    /** The search the list shows, for `TYPE_SEARCH` and `TYPE_SEARCH_USER_THREADS`. */
    var search: SearchBean? = null
        private set

    val isLoading: Boolean get() = _state.value.loading

    /** Sets the list's type, unless the view model already has one (after a configuration change). */
    fun init(type: SimpleListType) {
        if (this.type == null) this.type = type
    }

    /** Sets the search to load with [refresh]. */
    fun setSearch(search: SearchBean) {
        this.search = search
    }

    /** Empties the list, as when a new search starts. */
    fun clear() {
        loadJob?.cancel()
        countdown?.cancel()
        _state.value = UiState()
    }

    /** Shows another list, such as attention instead of favorites. */
    fun switchType(type: SimpleListType) {
        loadJob?.cancel()
        countdown?.cancel()
        this.type = type
        _state.value = UiState()
        refresh()
    }

    /** Loads the first page unless the list has items and isn't stale, or is loading. */
    fun start() {
        if ((_state.value.items.isEmpty() || stale.value) && !isLoading) refresh()
    }

    /** Loads page 1 again; new posts start a new search, so they show posts made since (S6). */
    fun refresh() = refresh(allRead = false)

    private fun refresh(allRead: Boolean) {
        loadJob?.cancel()
        countdown?.cancel()
        maxPage = 0
        searchId = null
        stale.value = false
        this.allRead = allRead
        load(1)
    }

    /**
     * Shows every item as read, without a request. With [reload], loads page 1 again first, one request, for items
     * the list hasn't shown yet, and shows those read too.
     */
    fun markAllRead(reload: Boolean) {
        if (reload) {
            refresh(allRead = true)
        } else {
            _state.update { state -> state.copy(items = state.items.map { if (it.isNew) it.copy(isNew = false) else it }) }
        }
    }

    /** Loads the next page; false if the list is on its last page. */
    fun loadMore(): Boolean {
        if (page >= maxPage) return false
        if (!isLoading) load(page + 1)
        return true
    }

    /**
     * Follows a change the forum confirmed to the list shown. A removed thread leaves the list without a request. An
     * added one, whose row the list can't draw (it lacks the latest post), makes the list stale: it loads page 1 when
     * next shown, once.
     */
    private fun onSavedChange(change: SavedChange) {
        val list = when (type) {
            SimpleListType.FAVORITES -> SavedThreads.FAVORITES
            SimpleListType.ATTENTION -> SavedThreads.ATTENTION
            else -> return
        }
        if (change.list != list) return
        val present = _state.value.items.any { it.tid == change.tid }
        if (change.added) {
            if (!present) stale.value = true
        } else if (present) {
            _state.update { state -> state.copy(items = state.items.filter { it.tid != change.tid }) }
        }
    }

    private fun load(page: Int) {
        _state.update { it.copy(loading = true, error = null, searchWait = null) }
        loadJob = viewModelScope.launch { fetch(page) }
    }

    private suspend fun fetch(page: Int) {
        try {
            val loaded = repository.page(requireNotNull(type) { "The list has no type" }, page, searchId, search)
            val result = if (allRead) loaded.copy(items = loaded.items.map { it.copy(isNew = false) }) else loaded
            allRead = false
            this.page = page
            val old = _state.value.items
            if (result.forumEmpty) {
                _state.value = UiState(if (page == 1) emptyList() else old, complete = true)
                if (result.searchWait > 0) countDown(result.searchWait)
                _events.send(Event.Loaded(empty = true))
                return
            }
            // A search ID comes only with new posts; the other lists keep none.
            searchId = result.searchId
            maxPage = result.maxPage
            _state.value = UiState(if (page == 1) result.items else old + newItems(old, result.items), complete = page >= maxPage)
            _events.send(Event.Loaded(empty = false))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ForumException.NotLoggedIn) {
            _state.value = UiState(error = errors.format(e))
            _events.send(Event.NotLoggedIn)
        } catch (e: Exception) {
            _state.update { it.copy(loading = false, error = errors.format(e)) }
            _events.send(Event.Failed(errors.format(e)))
        }
    }

    /**
     * The items of a later page that [old] doesn't have: a row moves on to the next page when one is added above it,
     * and would show twice.
     */
    private fun newItems(old: List<ListItem>, items: List<ListItem>): List<ListItem> {
        val seen = old.mapNotNullTo(HashSet()) { it.identity() }
        return items.filter { item -> item.identity()?.let(seen::add) ?: true }
    }

    /** What tells a row apart from the list's others; null if nothing does, as for a notice. */
    private fun ListItem.identity(): Any? = when (type) {
        SimpleListType.SMS -> uid
        SimpleListType.THREAD_NOTIFY -> null
        else -> tid?.let { it to pid }
    }

    /** Counts [seconds] down in [UiState.searchWait]; the search is sent again only when the user asks. */
    private fun countDown(seconds: Int) {
        countdown = viewModelScope.launch {
            for (left in seconds downTo 1) {
                _state.update { it.copy(searchWait = left) }
                delay(1000)
            }
            _state.update { it.copy(searchWait = 0) }
        }
    }
}
