package com.lichader.hipdanext.glide

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Images' download progress and results, for the image views showing them. Only views listening
 * hear an event. It is one for the process because Glide creates its module, and the screens
 * create the views, outside Hilt.
 */
object ImageEvents {

    // Unlimited, so a result is never dropped behind progress events.
    private val flow = MutableSharedFlow<GlideImageEvent>(extraBufferCapacity = Int.MAX_VALUE)

    @JvmStatic
    val events: Flow<GlideImageEvent> = flow.asSharedFlow()

    /** From any thread. */
    @JvmStatic
    fun send(event: GlideImageEvent) {
        flow.tryEmit(event)
    }
}
