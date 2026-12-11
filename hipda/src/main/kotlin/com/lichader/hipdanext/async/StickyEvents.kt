package com.lichader.hipdanext.async

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Events for the screens, keeping the latest until a screen takes it, as EventBus's sticky events
 * did. A screen collecting [events] hears each event as it is sent; a screen that starts
 * collecting later hears the latest one, unless a screen took it.
 */
open class StickyEvents<T : Any> {

    private val flow = MutableSharedFlow<T>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val events: Flow<T> = flow.asSharedFlow()

    // Sending and taking one at a time, so an event sent while another is taken is never taken with it.
    private val lock = Any()

    /** Sends [event] and keeps it instead of the one before. From any thread. */
    fun send(event: T) {
        synchronized(lock) { flow.tryEmit(event) }
    }

    /** Takes [event] if it is still the one kept, so screens that start collecting later don't hear it. */
    fun take(event: T) {
        synchronized(lock) {
            if (flow.replayCache.firstOrNull() === event) flow.resetReplayCache()
        }
    }
}
