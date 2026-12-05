package com.lichader.hipdanext.utils;

/**
 * Saves a crash log, then hands the crash to the default handler at once (TD-46). It used to start a
 * Looper thread for a toast and wait two seconds first.
 */
public class SimpleExceptionHandler implements Thread.UncaughtExceptionHandler {

    final private Thread.UncaughtExceptionHandler mDefaultHandler;

    public SimpleExceptionHandler() {
        this.mDefaultHandler = Thread.getDefaultUncaughtExceptionHandler();
    }

    @Override
    public void uncaughtException(Thread t, Throwable e) {
        try {
            Utils.saveCrashLog(e);
        } finally {
            if (mDefaultHandler != null)
                mDefaultHandler.uncaughtException(t, e);
        }
    }
}
