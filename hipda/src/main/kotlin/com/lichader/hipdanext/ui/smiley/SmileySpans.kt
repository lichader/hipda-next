package com.lichader.hipdanext.ui.smiley

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.style.DynamicDrawableSpan
import android.text.style.ImageSpan
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * Draws the pictures in the text of a post being written: each smiley's code as the smiley, and each
 * `[attachimg]id[/attachimg]` as the uploaded image's thumbnail, once [addThumbnail] has it. Only the drawing
 * changes: the text stays as it is sent. Ported from the `EmojiHandler` and `EmojiSpan` of the app's old copy of
 * vanniktech/Emoji (Apache 2.0).
 */
object SmileySpans {

    private const val IMAGE_START = "[attachimg]"
    private const val IMAGE_END = "[/attachimg]"

    /** The uploaded images' thumbnails by attachment id, for every editor: an editor that closes frees them all. */
    private val thumbnails = HashMap<String, Bitmap>()

    fun addThumbnail(id: String, thumbnail: Bitmap?) {
        if (thumbnail != null) thumbnails[id] = thumbnail
    }

    /** Frees the thumbnails, once no editor's text draws them. */
    fun recycleThumbnails() {
        thumbnails.values.forEach { if (!it.isRecycled) it.recycle() }
        thumbnails.clear()
    }

    /**
     * Puts the pictures over their codes in [text], the smileys [size] pixels square, after taking away the smileys
     * put there before. The thumbnails put there before stay, as the emoji library left them, so one whose code is
     * then cut short still shows.
     */
    fun update(context: Context, text: Spannable, size: Int) {
        text.getSpans(0, text.length, SmileySpan::class.java).forEach(text::removeSpan)
        var index = 0
        while (index < text.length) {
            val smiley = Smileys.at(text, index)
            if (smiley != null) {
                val end = index + smiley.code.length
                text.setSpan(SmileySpan(context, smiley.picture, size), index, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                index = end
                continue
            }
            val image = imageAt(text, index)
            if (image != null) {
                val (thumbnail, end) = image
                text.setSpan(ImageSpan(context, thumbnail), index, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                index = end
                continue
            }
            index++
        }
    }

    /** The thumbnail of the image whose code [text] has at [index], and where the code ends. */
    private fun imageAt(text: CharSequence, index: Int): Pair<Bitmap, Int>? {
        if (thumbnails.isEmpty() || !text.startsWith(IMAGE_START, index)) return null
        val idStart = index + IMAGE_START.length
        val idEnd = text.indexOf(IMAGE_END, idStart).takeIf { it >= 0 } ?: return null
        val thumbnail = thumbnails[text.substring(idStart, idEnd)] ?: return null
        return thumbnail to idEnd + IMAGE_END.length
    }
}

/** A smiley's [picture], [size] pixels square, loaded when it is first drawn. */
internal class SmileySpan(private val context: Context, @DrawableRes val picture: Int, private val size: Int) : DynamicDrawableSpan() {

    private val loaded: Drawable by lazy { checkNotNull(ContextCompat.getDrawable(context, picture)).apply { setBounds(0, 0, size, size) } }

    override fun getDrawable(): Drawable = loaded
}
