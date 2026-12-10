package com.lichader.hipdanext.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.history.HistoryEntry
import com.lichader.hipdanext.data.history.HistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The main screen's 浏览记录 page: the threads the user has opened, from the device. */
@HiltViewModel
class HistoryViewModel @Inject constructor(private val repository: HistoryRepository) : ViewModel() {

    private val _entries = MutableStateFlow<List<HistoryEntry>?>(null)

    /** The threads, the last opened first; null until they are first read. */
    val entries: StateFlow<List<HistoryEntry>?> = _entries.asStateFlow()

    private var reading: Job? = null
    /** The last deletion; a read waits for it, so what it took out doesn't come back. */
    private var writing: Job? = null

    /** Reads the history again, as opening a thread changes it. */
    fun load() {
        reading?.cancel()
        val written = writing
        reading = viewModelScope.launch {
            written?.join()
            _entries.value = repository.entries()
        }
    }

    /** Takes thread [tid] out of the history; it leaves the list at once. */
    fun delete(tid: String) = write({ entries -> entries.filterNot { it.tid == tid } }) { repository.delete(tid) }

    /** Empties the history. */
    fun clear() = write({ emptyList() }) { repository.clear() }

    private fun write(change: (List<HistoryEntry>) -> List<HistoryEntry>, save: suspend () -> Unit) {
        // A read under way would bring back what is going.
        reading?.cancel()
        _entries.update { it?.let(change) }
        val previous = writing
        writing = viewModelScope.launch {
            previous?.join()
            save()
        }
    }
}
