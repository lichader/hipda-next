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
import kotlinx.coroutines.launch

/** The main screen's 浏览记录 page: the threads the user has opened, from the device. */
@HiltViewModel
class HistoryViewModel @Inject constructor(private val repository: HistoryRepository) : ViewModel() {

    private val _entries = MutableStateFlow<List<HistoryEntry>?>(null)

    /** The threads, the last opened first; null until they are first read. */
    val entries: StateFlow<List<HistoryEntry>?> = _entries.asStateFlow()

    private var reading: Job? = null

    /** Reads the history again, as opening a thread changes it. */
    fun load() {
        reading?.cancel()
        reading = viewModelScope.launch { _entries.value = repository.entries() }
    }
}
