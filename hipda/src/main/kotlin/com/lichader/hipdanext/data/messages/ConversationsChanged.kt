package com.lichader.hipdanext.data.messages

import com.lichader.hipdanext.async.StickyEvents
import javax.inject.Inject
import javax.inject.Singleton

/** A conversation was cleared, so the private message list should load again. */
@Singleton
class ConversationsChanged @Inject constructor() : StickyEvents<Unit>()
