package com.lichader.hipdanext.data.post

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountChangedException
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.post.EditorKind
import com.lichader.hipdanext.forum.post.EditorPage
import com.lichader.hipdanext.forum.post.ImageUpload
import com.lichader.hipdanext.forum.post.PostApi
import com.lichader.hipdanext.forum.post.PostForm
import com.lichader.hipdanext.forum.post.PostResult
import com.lichader.hipdanext.forum.post.PostTarget
import javax.inject.Inject
import javax.inject.Singleton

/** The post editor, image uploads and posting. Main-safe; throws [ForumException] if a request fails. */
interface PostRepository {

    /**
     * The editor of [kind]; remembers the largest upload the forum accepts.
     *
     * @throws AccountChangedException if the account changed meanwhile
     */
    suspend fun editor(kind: EditorKind): EditorPage

    /** @throws AccountChangedException if [hash] came from an editor loaded for an earlier account */
    suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray): ImageUpload

    /**
     * Sends a post, once.
     *
     * @throws AccountChangedException if the form's token came from an editor loaded for an earlier account
     */
    suspend fun submit(target: PostTarget, form: PostForm): PostResult
}

@Singleton
class DefaultPostRepository @Inject constructor(
    private val api: PostApi,
    private val settings: HiSettingsHelper,
    private val account: AccountRepository,
) : PostRepository {

    // The account generation that each loaded editor's form and upload tokens belong to, newest kept.
    private val tokenGenerations = object : LinkedHashMap<String, Int>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Int>?) = size > MAX_TOKENS
    }

    override suspend fun editor(kind: EditorKind): EditorPage {
        val generation = account.generation.value
        val page = api.editor(kind)
        if (account.generation.value != generation) throw AccountChangedException()
        synchronized(tokenGenerations) {
            tokenGenerations[page.formhash] = generation
            page.hash?.let { tokenGenerations[it] = generation }
        }
        page.maxUploadSize?.let { settings.setMaxUploadFileSize(it) }
        return page
    }

    override suspend fun uploadImage(uid: String, hash: String, fileName: String, mimeType: String, bytes: ByteArray): ImageUpload {
        checkSameAccount(hash)
        return api.uploadImage(uid, hash, fileName, mimeType, bytes)
    }

    override suspend fun submit(target: PostTarget, form: PostForm): PostResult {
        checkSameAccount(form.formhash)
        return api.submit(target, form)
    }

    /**
     * Refuses a token from an editor loaded for an earlier account: it would go out with the current
     * account's session (TD-22). A token this repository didn't load is let through.
     */
    private fun checkSameAccount(token: String) {
        val generation = synchronized(tokenGenerations) { tokenGenerations[token] } ?: return
        if (generation != account.generation.value) throw AccountChangedException()
    }

    private companion object {
        const val MAX_TOKENS = 32
    }
}
