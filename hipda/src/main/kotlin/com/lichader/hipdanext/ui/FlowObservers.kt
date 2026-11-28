package com.lichader.hipdanext.ui

import androidx.core.util.Consumer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Lets Java screens collect a ViewModel's flow while [LifecycleOwner] is started. */
object FlowObservers {

    @JvmStatic
    fun <T> collect(owner: LifecycleOwner, flow: Flow<T>, consumer: Consumer<T>) {
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { consumer.accept(it) } }
        }
    }

    /**
     * Collects [flow] on the main thread until the returned job is cancelled, for views, which have
     * no lifecycle. Called on the main thread, it is collecting when it returns.
     */
    @JvmStatic
    fun <T> collect(flow: Flow<T>, consumer: Consumer<T>): Job =
        CoroutineScope(Dispatchers.Main.immediate).launch { flow.collect { consumer.accept(it) } }
}
