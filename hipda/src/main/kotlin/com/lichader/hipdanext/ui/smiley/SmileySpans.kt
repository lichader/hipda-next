package com.lichader.hipdanext.ui.smiley

import android.content.Context
import android.graphics.drawable.Drawable
import android.text.Spannable
import android.text.style.DynamicDrawableSpan
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat

/**
 * Draws the smileys in the text of a post being written, each over its code. Only the drawing changes: the text stays
 * as it is sent. Ported from the `EmojiHandler` and `EmojiSpan` of the app's old copy of vanniktech/Emoji (Apache 2.0).
 */
object SmileySpans {

    /** Puts the smileys over their codes in [text], [size] pixels square, after taking away those put there before. */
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
            index++
        }
    }
}

/** A smiley's [picture], [size] pixels square, loaded when it is first drawn. */
internal class SmileySpan(private val context: Context, @DrawableRes val picture: Int, private val size: Int) : DynamicDrawableSpan() {

    private val loaded: Drawable by lazy { checkNotNull(ContextCompat.getDrawable(context, picture)).apply { setBounds(0, 0, size, size) } }

    override fun getDrawable(): Drawable = loaded
}
