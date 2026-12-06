package com.lichader.hipdanext.data.report

import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.report.ReportApi
import com.lichader.hipdanext.forum.report.ReportForm
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reporting posts to the moderators. Main-safe; throws [ForumException] if the forum refuses or a request fails.
 * Each report costs two requests, one for the form and one to send it, and neither is ever repeated.
 */
interface ReportRepository {

    /** Opens the report form of post [pid] in thread [tid] of forum [fid]: one request. */
    suspend fun form(fid: Int, tid: String, pid: String): ReportForm

    /** Sends the report: one request. Returns the forum's confirmation. */
    suspend fun submit(form: ReportForm, reason: String): String
}

@Singleton
class DefaultReportRepository @Inject constructor(private val api: ReportApi) : ReportRepository {

    override suspend fun form(fid: Int, tid: String, pid: String): ReportForm = api.form(fid, tid, pid)

    override suspend fun submit(form: ReportForm, reason: String): String = api.submit(form, reason.trim())
}
