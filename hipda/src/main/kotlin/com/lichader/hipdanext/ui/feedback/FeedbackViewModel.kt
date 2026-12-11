package com.lichader.hipdanext.ui.feedback

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.lichader.hipdanext.data.feedback.BuildInfo
import com.lichader.hipdanext.data.feedback.CrashLogs
import com.lichader.hipdanext.data.feedback.CrashReport
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A crash from the last few days that 意见反馈 offers to attach: when it happened, and its report. */
data class RecentCrash(val crashed: Long, val report: CrashReport)

/** A crash log opened from 应用错误日志. */
data class OpenedLog(val name: String, val content: String)

/** What the screen tells the user about the crash logs: a toast, or an error with its detail. */
sealed interface FeedbackMessage {
    data class Toast(val text: String) : FeedbackMessage
    data class Error(val text: String, val detail: String?) : FeedbackMessage
}

/**
 * Reporting crashes and 意见反馈 as GitHub issues (docs/feedback.md), and 应用错误日志. The app only fills in the form
 * in the browser; nothing leaves the device unless the user submits it there. The logs are read off the main thread,
 * and what the dialogs show is kept here, so it outlives a rotation.
 */
@HiltViewModel
class FeedbackViewModel @Inject constructor(private val crashLogs: CrashLogs) : ViewModel() {

    private val _crashQuestion = MutableStateFlow<CrashReport?>(null)

    /** The recent crash the launch asks to report, until the user answers. */
    val crashQuestion: StateFlow<CrashReport?> = _crashQuestion.asStateFlow()

    private val _feedbackQuestion = MutableStateFlow<RecentCrash?>(null)

    /** The crash 意见反馈 offers to attach, until the user answers. */
    val feedbackQuestion: StateFlow<RecentCrash?> = _feedbackQuestion.asStateFlow()

    private val _logs = MutableStateFlow<List<File>?>(null)

    /** 应用错误日志's list, newest first, while it shows; empty when there are none. */
    val logs: StateFlow<List<File>?> = _logs.asStateFlow()

    private val _openedLog = MutableStateFlow<OpenedLog?>(null)

    /** The crash log shown from the list. */
    val openedLog: StateFlow<OpenedLog?> = _openedLog.asStateFlow()

    private val _urls = Channel<String>(Channel.BUFFERED)

    /** Forms to open in the browser. */
    val urls: Flow<String> = _urls.receiveAsFlow()

    private val _messages = Channel<FeedbackMessage>(Channel.BUFFERED)
    val messages: Flow<FeedbackMessage> = _messages.receiveAsFlow()

    /**
     * Offers to report the recent crash the user hasn't been asked about, if there is one. Asks once: showing the
     * question counts as the answer.
     */
    fun askAboutCrash() {
        viewModelScope.launch {
            _crashQuestion.value = withContext(Dispatchers.IO) {
                crashLogs.unasked()?.let { log ->
                    crashLogs.markAsked(log)
                    crashLogs.report(log)
                }
            } ?: return@launch
        }
    }

    fun closeCrashQuestion() {
        _crashQuestion.value = null
    }

    /** Opens the 意见反馈 form, first offering to attach a crash from the last few days. */
    fun giveFeedback() {
        viewModelScope.launch {
            val crash = withContext(Dispatchers.IO) {
                crashLogs.newestRecent()?.let { log -> RecentCrash(log.lastModified(), crashLogs.report(log)) }
            }
            if (crash == null) _urls.send(CrashReport.feedbackUrl(BuildInfo.current(), null)) else _feedbackQuestion.value = crash
        }
    }

    /** Answers 意见反馈's question: opens the form, with the crash's log if [attach]. */
    fun answerFeedback(attach: Boolean) {
        val crash = _feedbackQuestion.value ?: return
        _feedbackQuestion.value = null
        _urls.trySend(CrashReport.feedbackUrl(BuildInfo.current(), if (attach) crash.report else null))
    }

    fun closeFeedbackQuestion() {
        _feedbackQuestion.value = null
    }

    /** Shows 应用错误日志's list. */
    fun showLogs() {
        viewModelScope.launch {
            _logs.value = try {
                withContext(Dispatchers.IO) { Utils.getLogsDir().listFiles().orEmpty().sortedByDescending { it.lastModified() } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(FeedbackMessage.Error("发生错误", Utils.getStackTrace(e)))
                null
            }
        }
    }

    fun closeLogs() {
        _logs.value = null
    }

    /** Shows [log]. */
    fun openLog(log: File) {
        viewModelScope.launch {
            try {
                val content = withContext(Dispatchers.IO) { Utils.readFileContent(log) }
                _openedLog.value = OpenedLog(log.name, content)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.send(FeedbackMessage.Toast("不能打开文件 : " + e.message))
            }
        }
    }

    fun closeLog() {
        _openedLog.value = null
    }

    /** Deletes [log]. Its row goes at once, and comes back if the file stays. */
    fun deleteLog(log: File) {
        val before = _logs.value ?: return
        _logs.value = before - log
        viewModelScope.launch {
            val failure = try {
                if (withContext(Dispatchers.IO) { log.delete() }) null else FeedbackMessage.Toast(log.name + " 删除失败")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FeedbackMessage.Error(log.name + " 删除失败", e.message)
            }
            if (failure == null) {
                _messages.send(FeedbackMessage.Toast(log.name + " 已经删除"))
                return@launch
            }
            // The row comes back where it was, unless the list closed meanwhile.
            _logs.value?.let { now -> _logs.value = before.filter { it == log || it in now } }
            _messages.send(failure)
        }
    }
}
