package com.lichader.hipdanext.utils

import android.text.Html
import android.text.Spanned

object HtmlCompat {

    @JvmStatic
    fun fromHtml(source: String?): Spanned = Html.fromHtml(source, Html.FROM_HTML_MODE_LEGACY)
}
