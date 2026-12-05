package com.lichader.hipdanext.utils

/**
 * Saves a crash log, then hands the crash to the default handler at once (TD-46). It used to start a
 * Looper thread for a toast and wait two seconds first.
 */
class SimpleExceptionHandler : Thread.UncaughtExceptionHandler {

    private val mDefaultHandler: Thread.UncaughtExceptionHandler? = Thread.getDefaultUncaughtExceptionHandler()

    override fun uncaughtException(t: Thread?, e: Throwable?) {
        try {
            Utils.saveCrashLog(e)
        } finally {
            mDefaultHandler?.uncaughtException(t, e)
        }
    }
}
