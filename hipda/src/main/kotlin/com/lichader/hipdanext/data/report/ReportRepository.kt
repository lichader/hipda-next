package com.lichader.hipdanext.data.report

import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.report.ReportApi
import com.lichader.hipdanext.forum.report.ReportForm
import java.util.WeakHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reporting posts to the moderators. Main-safe; throws [ForumException] if the forum refuses or a request fails.
 * Each report costs two requests, one for the form and one to send it, and neither is ever repeated.
 */
interface ReportRepository {

    /** Opens the report form of post [pid] in thread [tid] of forum [fid]: one request. */
    suspend fun form(fid: Int, tid: String, pid: String): ReportForm

    /**
     * Sends the report: one request. Returns the forum's confirmation.
     *
     * @throws AccountChangedException if the form was opened for an earlier account; nothing is sent
     */
    suspend fun submit(form: ReportForm, reason: String): String
}

@Singleton
class DefaultReportRepository @Inject constructor(
    private val api: ReportApi,
    private val account: AccountRepository,
) : ReportRepository {

    // The account generation each opened form belongs to: its token is that account's.
    private val formGenerations = WeakHashMap<ReportForm, Int>()

    override suspend fun form(fid: Int, tid: String, pid: String): ReportForm {
        val generation = account.generation.value
        val form = api.form(fid, tid, pid)
        if (account.generation.value != generation) throw AccountChangedException()
        synchronized(formGenerations) { formGenerations[form] = generation }
        return form
    }

    override suspend fun submit(form: ReportForm, reason: String): String {
        val generation = synchronized(formGenerations) { formGenerations[form] }
        if (generation != null && generation != account.generation.value) throw AccountChangedException()
        return api.submit(form, reason.trim())
    }
}
