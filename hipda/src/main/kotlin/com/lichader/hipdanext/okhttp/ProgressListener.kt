package com.lichader.hipdanext.okhttp

fun interface ProgressListener {
    fun update(url: String?, bytesRead: Long, contentLength: Long, done: Boolean)
}
