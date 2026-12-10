package com.lichader.hipdanext.ui.feedback

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.lichader.hipdanext.data.feedback.BuildInfo
import com.lichader.hipdanext.data.feedback.CrashLogs
import com.lichader.hipdanext.data.feedback.CrashReport
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Date

/**
 * Reporting crashes and 意见反馈 as GitHub issues (docs/feedback.md). The app only fills in the form in the browser;
 * nothing leaves the device unless the user submits it there.
 */
object FeedbackDialogs {

    /**
     * Offers to report the recent crash the user hasn't been asked about, if there is one. Asks once: showing the
     * question counts as the answer. The logs are read off the main thread.
     */
    suspend fun askAboutCrash(context: Context, crashLogs: CrashLogs) {
        val report = withContext(Dispatchers.IO) {
            crashLogs.unasked()?.let { log ->
                crashLogs.markAsked(log)
                crashLogs.report(log)
            }
        } ?: return
        AlertDialog.Builder(context)
            .setTitle("应用上次意外退出")
            .setMessage("HiPDA Next 上次意外退出，报告这个问题可以帮助修复它。\n\n报告会在 GitHub 打开一个填好的问题表单，提交前可以看到并修改全部内容。")
            .setPositiveButton("报告") { _, _ -> report(context, report) }
            .setNeutralButton("复制报告") { _, _ -> copy(context, report) }
            .setNegativeButton("不用了", null)
            .show()
    }

    /** Opens the crash form filled in with [report]. */
    @JvmStatic
    fun report(context: Context, report: CrashReport) = UIUtils.openUrlInApp(context, report.issueUrl())

    /** Copies [report], for those who can't reach GitHub and post it elsewhere. */
    @JvmStatic
    fun copy(context: Context, report: CrashReport) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("HiPDA Next 崩溃报告", report.text()))
        UIUtils.toast("报告已复制")
    }

    /** Opens the 意见反馈 form, first offering to attach a crash from the last few days. The logs are read off the main thread. */
    suspend fun giveFeedback(context: Context, crashLogs: CrashLogs) {
        val build = BuildInfo.current()
        val crash = withContext(Dispatchers.IO) {
            crashLogs.newestRecent()?.let { log -> log.lastModified() to crashLogs.report(log) }
        }
        if (crash == null) {
            UIUtils.openUrlInApp(context, CrashReport.feedbackUrl(build, null))
            return
        }
        val (crashed, report) = crash
        AlertDialog.Builder(context)
            .setTitle("意见反馈")
            .setMessage("应用在 ${Utils.formatDate(Date(crashed), "MM-dd HH:mm")} 崩溃过一次。要把这次的错误日志附在反馈里吗？")
            .setPositiveButton("附上") { _, _ ->
                UIUtils.openUrlInApp(context, CrashReport.feedbackUrl(build, report))
            }
            .setNegativeButton("不附上") { _, _ ->
                UIUtils.openUrlInApp(context, CrashReport.feedbackUrl(build, null))
            }
            .show()
    }
}
