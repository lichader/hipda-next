package com.lichader.hipdanext.ui.thread

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.ForumErrorFormatter
import com.lichader.hipdanext.data.report.ReportRepository
import com.lichader.hipdanext.forum.report.ReportForm
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Reporting a post to the moderators, from a sheet. Opening it loads the report form (one request); sending is one
 * request. Nothing is ever repeated by itself: a failure is shown and the reader decides.
 */
@HiltViewModel
class ReportViewModel @Inject constructor(
    private val repository: ReportRepository,
    private val errors: ForumErrorFormatter,
) : ViewModel() {

    data class UiState(
        /** Whether the sheet shows. */
        val shown: Boolean = false,
        /** The post being reported, such as "#3 · 骑行老张". */
        val label: String = "",
        val form: ReportForm? = null,
        /** The form is loading. */
        val loading: Boolean = false,
        /** The report is being sent. */
        val sending: Boolean = false,
        val reason: String = "",
        /** Why the last request failed: the forum's message. The reason stays. */
        val error: String? = null,
        /** The forum's confirmation, once the report is in. */
        val sent: String? = null,
    ) {
        /** How many characters the reason may have. */
        val maxLength: Int get() = form?.maxLength ?: MAX_REASON

        val canSend: Boolean get() = form != null && !sending && sent == null && reason.isNotBlank()
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var job: Job? = null

    /** Opens the sheet for post [pid] and loads its form: one request. Does nothing while the sheet is open. */
    fun open(fid: Int, tid: String, pid: String, label: String) {
        if (_state.value.shown) return
        _state.value = UiState(shown = true, label = label, loading = true)
        job = viewModelScope.launch {
            val form = try {
                repository.form(fid, tid, pid)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = errors.format(e)) }
                return@launch
            }
            _state.update { it.copy(loading = false, form = form) }
        }
    }

    fun setReason(reason: String) {
        _state.update { if (it.sending || it.sent != null) it else it.copy(reason = reason.take(it.maxLength)) }
    }

    /** Sends the report: one request; ignored while one is on its way or after the forum accepted it. */
    fun send() {
        val state = _state.value
        val form = state.form
        if (!state.canSend || form == null) return
        _state.update { it.copy(sending = true, error = null) }
        job = viewModelScope.launch {
            val message = try {
                repository.submit(form, state.reason)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(sending = false, error = errors.format(e)) }
                return@launch
            }
            _state.update { it.copy(sending = false, sent = message.ifEmpty { "已举报" }) }
        }
    }

    /** Closes the sheet; a request on its way is dropped. */
    fun dismiss() {
        job?.cancel()
        _state.value = UiState()
    }

    private companion object {
        const val MAX_REASON = 200
    }
}
