package com.lichader.hipdanext.ui.post

import android.annotation.SuppressLint
import android.content.Context
import android.view.inputmethod.InputMethodManager
import com.vanniktech.emoji.EmojiEditText

/**
 * The post's text box: the emoji library's text box, which draws the forum's smileys and the uploaded images in the
 * text, as the editor always has. It tells [onSelection] where the cursor goes.
 */
@SuppressLint("ViewConstructor")
internal class PostTextBox(context: Context) : EmojiEditText(context) {

    var onSelection: ((Int) -> Unit)? = null

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        // Also called while the box is being made, before this class has set its fields.
        onSelection?.invoke(selStart)
    }

    private val keyboard get() = context.getSystemService(InputMethodManager::class.java)

    fun showKeyboard() {
        requestFocus()
        keyboard?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    fun hideKeyboard() {
        keyboard?.hideSoftInputFromWindow(windowToken, 0)
    }
}
