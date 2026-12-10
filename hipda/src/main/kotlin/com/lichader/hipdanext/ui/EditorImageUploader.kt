package com.lichader.hipdanext.ui

import android.graphics.Bitmap
import android.net.Uri
import com.lichader.hipdanext.async.UploadImgHelper
import com.lichader.hipdanext.db.DraftImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Uploads the post editor's images one at a time, showing in [state] which one is being sent and which failed. An
 * image that went is [onUploaded]; one that didn't is [onFailed], and stays in [EditorState.failedImages].
 */
internal class EditorImageUploader(
    private val scope: CoroutineScope,
    private val uploaders: UploadImgHelper.Factory,
    private val state: MutableStateFlow<EditorState>,
    private val onUploaded: (imgId: String, thumb: Bitmap?, data: ByteArray?) -> Unit,
    private val onFailed: (message: String?, detail: String?) -> Unit,
) {
    private val uploaded = mutableSetOf<Uri>()

    /** Those of [uris] not uploaded already. */
    fun fresh(uris: List<Uri>): List<Uri> = uris.filter { it !in uploaded }

    /** Uploads [uris] with the forum editor's [uid] and [hash]; [original] sends them unchanged where the forum allows. */
    fun upload(uid: String?, hash: String?, uris: List<Uri>, original: Boolean) {
        state.update { it.copy(upload = 1 to uris.size) }
        val listener = object : UploadImgHelper.UploadImgListener {
            override fun updateProgress(total: Int, current: Int, percentage: Int) {
                state.update { it.copy(upload = current + 1 to total) }
            }

            override fun itemComplete(uri: Uri, total: Int, current: Int, message: String?, detail: String?, imgId: String?, thumbtail: Bitmap?) {
                // Here, off the main thread, the thumbnail is made into what the draft keeps.
                val data = thumbtail?.let(DraftImage::encode)
                scope.launch { imageDone(uri, imgId, thumbtail, data, message, detail) }
            }
        }
        // UploadImgHelper reads files and compresses them, blocking, and sends them; closing the editor stops it.
        scope.launch {
            withContext(Dispatchers.IO) { uploaders.create(listener, uid, hash, uris.toTypedArray(), original).upload() }
            state.update { it.copy(upload = null) }
        }
    }

    private fun imageDone(uri: Uri, imgId: String?, thumb: Bitmap?, data: ByteArray?, message: String?, detail: String?) {
        if (imgId.isNullOrEmpty() || imgId.length < 2 || !imgId.all(Char::isDigit)) {
            // It stays where it was in the row, or joins its end.
            state.update { state ->
                val failed = FailedImage(uri, thumb)
                val at = state.failedImages.indexOfFirst { it.uri == uri }
                state.copy(failedImages = if (at < 0) state.failedImages + failed else state.failedImages.toMutableList().apply { set(at, failed) })
            }
            onFailed(message, detail)
            return
        }
        uploaded += uri
        state.update { state -> state.copy(failedImages = state.failedImages.filter { it.uri != uri }) }
        onUploaded(imgId, thumb, data)
    }
}
