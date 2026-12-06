package com.lichader.hipdanext.testing

import com.lichader.hipdanext.forum.thread.ThreadApi
import com.lichader.hipdanext.forum.threads.ThreadListApi

/** Thread pages and lists for tests that don't read them: the outbox reads them only for 检查. */
object NoForumPages : ThreadApi, ThreadListApi {
    override suspend fun page(tid: String, page: Int, authorId: String?) = error("not read")
    override suspend fun lastPage(tid: String) = error("not read")
    override suspend fun pageOfPost(pid: String, tid: String?) = error("not read")
    override suspend fun authorId(tid: String) = error("not read")
    override suspend fun read(html: String, tid: String?) = error("not read")
    override suspend fun warnings(tid: String, uid: String) = error("not read")
    override suspend fun page(forumId: Int, page: Int, typeId: String?, orderByPostTime: Boolean) = error("not read")
}
