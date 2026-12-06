package com.lichader.hipdanext.async

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** TD-27: background tasks share one bounded executor whose threads end when idle. */
class BackgroundTasksTest {

    @Test
    fun atMostTwoTasksRunAtOnceAndTheRestWait() {
        val executor = BackgroundTasks.create()
        val running = AtomicInteger()
        val most = AtomicInteger()
        val release = CountDownLatch(1)
        try {
            val tasks = (1..6).map {
                executor.submit {
                    most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    release.await(5, TimeUnit.SECONDS)
                    running.decrementAndGet()
                }
            }
            Thread.sleep(200)
            assertEquals(BackgroundTasks.MAX_THREADS, most.get())
            release.countDown()
            tasks.forEach { it.get(5, TimeUnit.SECONDS) }
            assertEquals(BackgroundTasks.MAX_THREADS, most.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun idleThreadsEnd() {
        val executor = BackgroundTasks.EXECUTOR as ThreadPoolExecutor

        assertTrue(executor.allowsCoreThreadTimeOut())
        assertEquals(BackgroundTasks.MAX_THREADS, executor.maximumPoolSize)
    }

    @Test
    fun threadsEndAfterThirtyIdleSecondsAndTasksQueueWithoutLimit() {
        val executor = BackgroundTasks.create() as ThreadPoolExecutor
        try {
            assertEquals(BackgroundTasks.MAX_THREADS, executor.corePoolSize)
            assertEquals(30L, executor.getKeepAliveTime(TimeUnit.SECONDS))
            assertTrue(executor.queue is LinkedBlockingQueue<*>)
            assertEquals(Int.MAX_VALUE, executor.queue.remainingCapacity())
        } finally {
            executor.shutdownNow()
        }
    }
}
