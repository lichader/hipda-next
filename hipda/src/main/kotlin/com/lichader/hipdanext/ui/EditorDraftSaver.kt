package com.lichader.hipdanext.ui

import androidx.lifecycle.SavedStateHandle
import com.lichader.hipdanext.db.ContentDao
import com.lichader.hipdanext.db.Draft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * When the post editor saves its post's [Draft], kept under [key]: a moment after each change the user makes, and
 * when asked, as long as something [changed]; never once the post was sent or thrown away ([finished]).
 */
internal class EditorDraftSaver(
    private val scope: CoroutineScope,
    private val savedState: SavedStateHandle,
    private val drafts: ContentDao,
    private val key: String,
    /** The draft of the post as it is now. */
    private val draft: () -> Draft,
) {
    /** The user wrote, chose or uploaded something, or their draft was restored: the draft is saved. */
    var changed: Boolean = savedState[STATE_CHANGED] ?: false
        private set

    /** The post was sent or thrown away: its draft is no longer saved from here. */
    var finished = false
        private set

    private var pendingSave: Job? = null

    /** Saves the draft now, if the user wrote, chose or uploaded anything; one with nothing in it goes. */
    fun save() {
        pendingSave?.cancel()
        if (changed && !finished) drafts.saveDraftInBackground(draft())
    }

    /** The draft is saved now and goes on elsewhere; it is no longer saved from here. */
    fun handOver() {
        save()
        finished = true
    }

    /** The post is thrown away with its draft. */
    fun discard() {
        pendingSave?.cancel()
        finished = true
        drafts.deleteDraftInBackground(key)
    }

    /** The draft goes, and the editor starts again as if nothing had changed. */
    fun clear() {
        pendingSave?.cancel()
        drafts.deleteDraftInBackground(key)
        setChanged(false)
    }

    /** The post is sent as [sent]: that draft stays until the forum takes the post, and nothing is saved after it. */
    fun sent(sent: Draft) {
        pendingSave?.cancel()
        if (changed) drafts.saveDraftInBackground(sent)
        finished = true
    }

    /** The user changed the post: its draft is saved a moment later, once they pause. */
    fun changedByUser() {
        setChanged(true)
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(DRAFT_DELAY_MS)
            save()
        }
    }

    fun setChanged(value: Boolean) {
        changed = value
        savedState[STATE_CHANGED] = value
    }

    private companion object {
        const val STATE_CHANGED = "editor_changed"

        /** The draft is saved once the user pauses this long. */
        const val DRAFT_DELAY_MS = 1000L
    }
}
