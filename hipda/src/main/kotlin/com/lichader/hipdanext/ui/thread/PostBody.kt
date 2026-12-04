package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.graphics.toColorInt
import androidx.core.text.HtmlCompat
import com.lichader.hipdanext.R
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.RunStyle

/** What a tap in a post asks for. */
sealed interface PostTap {
    data class Link(val url: String) : PostTap
    /** A floor link or a quote: the post it points at. */
    data class Post(val pid: String, val tid: String) : PostTap
}

/**
 * A post's content, drawn from its parts: runs of text, links and floor links make paragraphs; quotes, images,
 * attachments and the rest are blocks between them.
 */
@Composable
internal fun PostBody(parts: List<Part>, style: TextStyle, onTap: (PostTap) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (block in blocks(parts)) {
            when (block) {
                is Block.Paragraph -> Paragraph(block.parts, style, onTap)
                is Block.Single -> SingleBlock(block.part, style, onTap)
            }
        }
    }
}

private sealed interface Block {
    class Paragraph(val parts: List<Part>) : Block
    class Single(val part: Part) : Block
}

private fun Part.isInline() = when (this) {
    is Part.Text, is Part.Link, is Part.Email, is Part.FloorLink, is Part.Smiley, Part.LineBreak, Part.Space -> true
    else -> false
}

/** Groups the inline parts into paragraphs, with the other parts between them; drops empty paragraphs. */
private fun blocks(parts: List<Part>): List<Block> {
    val blocks = mutableListOf<Block>()
    val run = mutableListOf<Part>()
    fun flush() {
        if (run.any { it !is Part.LineBreak && it !is Part.Space && !(it is Part.Text && it.text.isBlank()) }) {
            blocks += Block.Paragraph(run.toList().trimBreaks())
        }
        run.clear()
    }
    for (part in parts) {
        if (part.isInline()) run += part else {
            flush()
            if (part != Part.Empty) blocks += Block.Single(part)
        }
    }
    flush()
    return blocks
}

/** Line breaks at a paragraph's ends would only add space the column's gaps already give. */
private fun List<Part>.trimBreaks() = dropWhile { it == Part.LineBreak }.dropLastWhile { it == Part.LineBreak }

@Composable
private fun Paragraph(parts: List<Part>, style: TextStyle, onTap: (PostTap) -> Unit) {
    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary))
    Text(paragraph(parts, linkStyle, onTap), style = style, color = MaterialTheme.colorScheme.onSurface)
}

/** The paragraph's text, without the spaces the forum leaves around it. */
private fun paragraph(parts: List<Part>, linkStyle: TextLinkStyles, onTap: (PostTap) -> Unit): AnnotatedString =
    rawParagraph(parts, linkStyle, onTap).trimmed()

private fun AnnotatedString.trimmed(): AnnotatedString {
    val start = text.indexOfFirst { !it.isWhitespace() }
    if (start < 0) return AnnotatedString("")
    return subSequence(start, text.indexOfLast { !it.isWhitespace() } + 1)
}

private fun rawParagraph(parts: List<Part>, linkStyle: TextLinkStyles, onTap: (PostTap) -> Unit): AnnotatedString =
    buildAnnotatedString {
        // Whether the next text starts a line, where a browser would drop its leading spaces.
        var lineStart = true
        fun add(text: String) {
            if (text.isEmpty()) return
            append(text)
            lineStart = text.last() == '\n'
        }
        for (part in parts) {
            when (part) {
                is Part.Text -> withStyle(part.style.toSpanStyle()) { add(collapse(part.text, lineStart)) }
                is Part.Link -> withLink(LinkAnnotation.Clickable(part.url, linkStyle) { onTap(PostTap.Link(part.url)) }) {
                    add(part.text.ifBlank { part.url })
                }
                is Part.Email -> withLink(LinkAnnotation.Url("mailto:" + part.address, linkStyle)) { add(part.address) }
                is Part.FloorLink -> withLink(LinkAnnotation.Clickable(part.pid, linkStyle) { onTap(PostTap.Post(part.pid, part.tid)) }) {
                    add(part.text)
                }
                // Smilies are drawn in a later step.
                is Part.Smiley -> add("[表情]")
                Part.LineBreak -> add("\n")
                Part.Space -> if (!lineStart) add(" ")
                else -> Unit
            }
        }
    }

/**
 * Spaces as a browser shows the forum's page: runs of ordinary spaces and newlines as one space, none at the start
 * of a line. The line breaks are parts of their own; non-breaking spaces stay.
 */
internal fun collapse(text: String, atLineStart: Boolean): String {
    val collapsed = text.replace(Regex("[ \\t\\r\\n]+"), " ")
    return if (atLineStart) collapsed.trimStart(' ') else collapsed
}

private fun RunStyle.toSpanStyle() = SpanStyle(
    fontWeight = if (bold) FontWeight.Bold else null,
    fontStyle = if (italic) FontStyle.Italic else null,
    textDecoration = when {
        underline && strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
        underline -> TextDecoration.Underline
        strike -> TextDecoration.LineThrough
        else -> null
    },
    fontSize = if (smallFont) 0.85.em else androidx.compose.ui.unit.TextUnit.Unspecified,
    // The innermost colour the app can read, as the model asks.
    color = colors.asReversed().firstNotNullOfOrNull { runCatching { Color(it.trim().toColorInt()) }.getOrNull() } ?: Color.Unspecified,
)

@Composable
private fun SingleBlock(part: Part, style: TextStyle, onTap: (PostTap) -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (part) {
        is Part.Quote -> Quote(part, onTap)
        is Part.Video -> Paragraph(listOf(Part.Link("视频：" + part.url, part.url, false)), style, onTap)
        is Part.Locked -> Notice(part.text)
        Part.Missing -> Notice("帖子内容已缺失")
        is Part.Unparsed -> Text(plain(part.html), style = style, color = colors.onSurface)
        is Part.PollSummary -> Notice(part.info + "\n" + part.rows.joinToString("\n"))
        // Pictures and attachments are drawn in a later step.
        is Part.AttachedImage, is Part.ExternalImage, is Part.UnknownImage -> Notice("[图片]")
        is Part.Attachment -> Notice("[附件] " + part.title)
        else -> Unit
    }
}

/** A quoted post as a card: who wrote it and when, then their words. Tapping it opens the quoted post. */
@Composable
private fun Quote(quote: Part.Quote, onTap: (PostTap) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (quote.pid.isNotEmpty()) Modifier.clickable(onClickLabel = "打开引用的帖子") { onTap(PostTap.Post(quote.pid, quote.tid)) }
                else Modifier,
            ),
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (quote.authorAndTime.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_format_quote), contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                    Text(
                        quote.authorAndTime,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
            Text(plain(quote.html), style = MaterialTheme.typography.bodyMedium, color = colors.onSurface)
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** HTML as plain text, its lines trimmed and runs of empty lines kept to one. */
internal fun plain(html: String): String =
    HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        .replace('\uFFFC', ' ')
        .lines().map { it.trim() }
        .joinToString("\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
