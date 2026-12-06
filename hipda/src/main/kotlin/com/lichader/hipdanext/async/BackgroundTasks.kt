package com.lichader.hipdanext.async;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Runs short background tasks that Java screens start, such as a login or clearing a cache: one
 * executor for the app with at most two threads, which end when idle, instead of a new executor
 * per task (TD-27).
 */
public final class BackgroundTasks {

    static final int MAX_THREADS = 2;

    public static final ExecutorService EXECUTOR = create();

    private BackgroundTasks() {
    }

    static ExecutorService create() {
        ThreadPoolExecutor executor = new ThreadPoolExecutor(MAX_THREADS, MAX_THREADS,
                30, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }
}
