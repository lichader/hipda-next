package com.lichader.hipdanext.ui.conversation

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.em
import com.lichader.hipdanext.ui.thread.smileyRes
import com.lichader.hipdanext.utils.Utils

/** A message's words, and the smileys drawn in them, keyed as the text names them. */
internal class MessageText(val text: AnnotatedString, val smileys: Map<String, InlineTextContent>)

private val ImageTag = Regex("<img\\b[^>]*?\\bsrc=\"([^\"]*)\"[^>]*>", RegexOption.IGNORE_CASE)

/**
 * A message's HTML as the old screen showed it: leading spaces and breaks dropped, bare web addresses made links,
 * the forum's smileys as the app's own pictures in the line, and other pictures as [图片]. Links go to [onLink].
 */
internal fun messageText(html: String, links: TextLinkStyles, onLink: (String) -> Unit): MessageText {
    var text = html.trim()
    while (text.startsWith("&nbsp;") || text.startsWith("<br>")) {
        text = text.removePrefix("&nbsp;").removePrefix("<br>").trim()
    }
    if ("<a" !in text && "http" in text) text = Utils.textToHtmlConvertingURLsToLinks(text)
    val listener = LinkInteractionListener { link -> (link as? LinkAnnotation.Url)?.let { onLink(it.url) } }
    val smileys = mutableMapOf<String, InlineTextContent>()
    val words = buildAnnotatedString {
        var last = 0
        for (image in ImageTag.findAll(text)) {
            append(AnnotatedString.fromHtml(text.substring(last, image.range.first), links, listener))
            val src = image.groupValues[1]
            val picture = smileyRes(src)
            if (picture != 0) {
                appendInlineContent(src, "[表情]")
                smileys[src] = InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) {
                    Image(painterResource(picture), contentDescription = null, modifier = Modifier.fillMaxSize())
                }
            } else {
                append("[图片]")
            }
            last = image.range.last + 1
        }
        append(AnnotatedString.fromHtml(text.substring(last), links, listener))
    }
    return MessageText(words.trimEnd(), smileys)
}

/** The text without the line breaks the forum leaves at its end. */
private fun AnnotatedString.trimEnd(): AnnotatedString {
    var end = length
    while (end > 0 && this[end - 1].isWhitespace()) end--
    return subSequence(0, end)
}
