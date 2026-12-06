package com.lichader.hipdanext.utils

import android.util.Log
import com.lichader.hipdanext.BuildConfig

/**
 * https://github.com/qii/weiciyuan/blob/0.50/src/org/qii/weiciyuan/support/debug/AppLogger.java
 */
object Logger {

    private const val TAG = "HiLogger"

    @JvmStatic
    fun v(msg: String?) {
        if (isDebug()) Log.v(TAG, buildMessage(msg))
    }

    @JvmStatic
    fun v(msg: String?, thr: Throwable?) {
        if (isDebug()) Log.v(TAG, buildMessage(msg), thr)
    }

    @JvmStatic
    fun d(msg: String?) {
        if (isDebug()) Log.d(TAG, buildMessage(msg))
    }

    @JvmStatic
    fun d(msg: String?, thr: Throwable?) {
        if (isDebug()) Log.d(TAG, buildMessage(msg), thr)
    }

    @JvmStatic
    fun i(msg: String?) {
        Log.i(TAG, buildMessage(msg))
    }

    @JvmStatic
    fun i(msg: String?, thr: Throwable?) {
        Log.i(TAG, buildMessage(msg), thr)
    }

    @JvmStatic
    fun w(msg: String?) {
        Log.w(TAG, buildMessage(msg))
    }

    @JvmStatic
    fun w(msg: String?, thr: Throwable?) {
        Log.w(TAG, buildMessage(msg), thr)
    }

    @JvmStatic
    fun w(thr: Throwable?) {
        Log.w(TAG, buildMessage("warining"), thr)
    }

    @JvmStatic
    fun e(msg: String?) {
        Log.e(TAG, buildMessage(msg))
    }

    @JvmStatic
    fun e(thr: Throwable?) {
        Log.e(TAG, buildMessage("error"), thr)
    }

    @JvmStatic
    fun e(msg: String?, thr: Throwable?) {
        Log.e(TAG, buildMessage(msg), thr)
    }

    // Called straight from the methods above, so the third frame is always their caller.
    private fun buildMessage(msg: String?): String {
        val caller = Throwable().fillInStackTrace().stackTrace[2]
        return caller.fileName + "." + caller.methodName + "(): " + msg
    }

    @JvmStatic
    fun isDebug(): Boolean = BuildConfig.DEBUG
}
