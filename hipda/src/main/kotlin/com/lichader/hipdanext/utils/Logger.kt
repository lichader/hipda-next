package com.lichader.hipdanext.utils

import android.util.Log
import com.lichader.hipdanext.BuildConfig

/**
 * https://github.com/qii/weiciyuan/blob/0.50/src/org/qii/weiciyuan/support/debug/AppLogger.java
 */
object Logger {

    private const val TAG = "HiLogger"

    fun v(msg: String?) {
        if (isDebug()) Log.v(TAG, buildMessage(msg))
    }

    fun v(msg: String?, thr: Throwable?) {
        if (isDebug()) Log.v(TAG, buildMessage(msg), thr)
    }

    fun d(msg: String?) {
        if (isDebug()) Log.d(TAG, buildMessage(msg))
    }

    fun d(msg: String?, thr: Throwable?) {
        if (isDebug()) Log.d(TAG, buildMessage(msg), thr)
    }

    fun i(msg: String?) {
        Log.i(TAG, buildMessage(msg))
    }

    fun i(msg: String?, thr: Throwable?) {
        Log.i(TAG, buildMessage(msg), thr)
    }

    fun w(msg: String?) {
        Log.w(TAG, buildMessage(msg))
    }

    fun w(msg: String?, thr: Throwable?) {
        Log.w(TAG, buildMessage(msg), thr)
    }

    fun w(thr: Throwable?) {
        Log.w(TAG, buildMessage("warining"), thr)
    }

    fun e(msg: String?) {
        Log.e(TAG, buildMessage(msg))
    }

    fun e(thr: Throwable?) {
        Log.e(TAG, buildMessage("error"), thr)
    }

    fun e(msg: String?, thr: Throwable?) {
        Log.e(TAG, buildMessage(msg), thr)
    }

    // Called straight from the methods above, so the third frame is always their caller. Only a debug build names
    // it: finding it fills in a stack trace on every call.
    private fun buildMessage(msg: String?): String {
        if (!isDebug()) return msg.toString()
        val caller = Throwable().fillInStackTrace().stackTrace[2]
        return caller.fileName + "." + caller.methodName + "(): " + msg
    }

    @JvmStatic
    fun isDebug(): Boolean = BuildConfig.DEBUG
}
