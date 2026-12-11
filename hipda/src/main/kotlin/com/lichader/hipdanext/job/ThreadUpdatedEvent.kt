package com.lichader.hipdanext.job

/** Thread [tid] in forum [fid] has [title] and [replyCount] replies, as its last page just said. */
data class ThreadUpdatedEvent(val fid: Int, val tid: String?, val title: String?, val replyCount: Int)
