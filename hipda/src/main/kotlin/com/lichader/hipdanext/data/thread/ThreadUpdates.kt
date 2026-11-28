package com.lichader.hipdanext.data.thread

import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.job.ThreadUpdatedEvent
import javax.inject.Inject
import javax.inject.Singleton

/** A thread's new title and reply count, read from its last page, for the thread lists. */
@Singleton
class ThreadUpdates @Inject constructor() : StickyEvents<ThreadUpdatedEvent>()
