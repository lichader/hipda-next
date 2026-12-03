package com.lichader.hipdanext.data.feedback

import android.content.Context
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The crash logs that SimpleExceptionHandler saves in files/logs, and which of them the user has been asked to report
 * (docs/feedback.md). Only crashes from the last [RECENT_DAYS] days are offered, so an upgrade doesn't bring up an
 * old one.
 */
@Singleton
class CrashLogs internal constructor(context: Context, private val now: () -> Long) {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, System::currentTimeMillis)

    private val dir = File(context.filesDir, "logs")
    private val prefs = PreferenceManager.getDefaultSharedPreferences(context)

    /** The newest crash log from the last [RECENT_DAYS] days, or null. */
    fun newestRecent(): File? {
        val since = now() - TimeUnit.DAYS.toMillis(RECENT_DAYS)
        return dir.listFiles { file -> file.name.startsWith("crash-") && file.name.endsWith(".log") }
            ?.filter { it.lastModified() >= since }
            ?.maxByOrNull { it.lastModified() }
    }

    /** The recent crash the user hasn't been asked about yet, to ask about at launch. */
    fun unasked(): File? = newestRecent()?.takeIf { it.lastModified() > prefs.getLong(KEY_ASKED, 0) }

    /** Records that the user has been asked about [log], and so about every older crash. */
    fun markAsked(log: File) = prefs.edit { putLong(KEY_ASKED, log.lastModified()) }

    fun report(log: File): CrashReport = CrashReport.parse(log.readText())

    companion object {
        const val RECENT_DAYS = 7L
        private const val KEY_ASKED = "PERF_CRASH_ASKED"
    }
}
