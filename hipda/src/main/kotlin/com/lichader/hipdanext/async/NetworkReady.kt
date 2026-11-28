package com.lichader.hipdanext.async

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The network came back, so screens left empty can load again. Only screens listening hear it. */
@Singleton
class NetworkReady @Inject constructor() {

    private val flow = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val events: Flow<Unit> = flow.asSharedFlow()

    fun send() {
        flow.tryEmit(Unit)
    }
}
