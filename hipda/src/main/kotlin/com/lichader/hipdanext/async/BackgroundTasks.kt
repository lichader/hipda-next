package com.lichader.hipdanext.async

import java.util.concurrent.ExecutorService
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Runs short background tasks that Java screens start, such as a login or clearing a cache: one
 * executor for the app with at most two threads, which end when idle, instead of a new executor
 * per task (TD-27).
 */
object BackgroundTasks {

    internal const val MAX_THREADS = 2

    @JvmField
    val EXECUTOR: ExecutorService = create()

    internal fun create(): ExecutorService {
        val executor = ThreadPoolExecutor(
            MAX_THREADS, MAX_THREADS,
            30, TimeUnit.SECONDS, LinkedBlockingQueue(),
        )
        executor.allowCoreThreadTimeOut(true)
        return executor
    }
}
