package com.lichader.hipdanext.ui.thread

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.graphics.toColorInt
import androidx.core.text.HtmlCompat
import com.lichader.hipdanext.R
import com.lichader.hipdanext.cache.SmallImages
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.forum.thread.RunStyle
import com.lichader.hipdanext.glide.LongPicture
import com.lichader.hipdanext.glide.PictureTop
import com.lichader.hipdanext.ui.SizedImage
import com.lichader.hipdanext.ui.smiley.Smileys

/** What a tap in a post asks for. */
sealed interface PostTap {
    data class Link(val url: String) : PostTap
    /** A floor link: the post it points at. */
    data class Post(val pid: String, val tid: String) : PostTap
    /** A quote: the post it quotes, to show over the thread. */
    data class Quote(val pid: String, val tid: String) : PostTap
    /** A picture, by its full-size address: the page's pictures open at it in the viewer. */
    data class Image(val url: String) : PostTap
    data class Attachment(val url: String, val title: String) : PostTap
}

/**
 * A post's content, drawn from its parts: runs of text, links and floor links make paragraphs; quotes, images,
 * attachments and the rest are blocks between them. Quotes are drawn in [quoteColor], and a quote of post
 * [markedQuote] is outlined, as while it shows over the thread.
 */
@Composable
internal fun PostBody(
    parts: List<Part>,
    style: TextStyle,
    markedQuote: String? = null,
    quoteColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    /** What a folded quote says, as for a blacklisted user's post; null for a quote that shows. */
    foldQuote: (Part.Quote) -> String? = { null },
    onTap: (PostTap) -> Unit,
) {
    val blocks = remember(parts) { blocks(parts) }
    val column = LocalPostColumn.current ?: remember { PostColumn() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (block in blocks) {
            when (block) {
                is Block.Paragraph -> Paragraph(block.parts, style, onTap)
                is Block.Single -> {
                    val folded = (block.part as? Part.Quote)?.let(foldQuote)
                    if (folded != null) FoldedQuote(folded, quoteColor) { SingleBlock(block.part, style, markedQuote, quoteColor, column, onTap) }
                    else SingleBlock(block.part, style, markedQuote, quoteColor, column, onTap)
                }
            }
        }
    }
}

/**
 * How wide the posts' column is, in pixels, once a picture in one has been laid out; 0 before. The posts of a list
 * share one ([LocalPostColumn]), as they are all as wide: a post that comes into view asks for its pictures at that
 * width at once, rather than after its first layout.
 */
internal class PostColumn {
    var width by mutableIntStateOf(0)
}

/** The width the posts of a list share; null for a post on its own. */
internal val LocalPostColumn = staticCompositionLocalOf<PostColumn?> { null }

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
    for (original in parts) {
        // A picture the app has its own copy of shows in the line, as a smiley does.
        val part = if (original is Part.ExternalImage && SmallImages.contains(original.src)) Part.Smiley(original.src) else original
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
    val link = MaterialTheme.colorScheme.primary
    // Built once for the parts and the colour; a link tapped goes to the latest onTap.
    val tap by rememberUpdatedState(onTap)
    val text = remember(parts, link) { paragraph(parts, TextLinkStyles(SpanStyle(color = link))) { tap(it) } }
    Text(
        text,
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        inlineContent = remember(parts) { smilies(parts) },
    )
}

/** The paragraph's smilies, drawn from the app's own emoji, a line high; keyed by the forum's address. */
private fun smilies(parts: List<Part>): Map<String, InlineTextContent> =
    parts.filterIsInstance<Part.Smiley>().map { it.src }.distinct()
        .mapNotNull { src -> smileyRes(src).takeIf { it != 0 }?.let { src to it } }
        .associate { (src, res) ->
            src to InlineTextContent(Placeholder(1.25.em, 1.25.em, PlaceholderVerticalAlign.TextCenter)) {
                Image(painterResource(res), contentDescription = null, modifier = Modifier.fillMaxSize())
            }
        }

/** The app's emoji for a forum smiley; 0 if it has none. */
internal fun smileyRes(src: String): Int {
    if (SmallImages.contains(src)) return SmallImages.getDrawable(src)
    val start = src.indexOf(SMILIES_PATH).takeIf { it >= 0 }?.plus(SMILIES_PATH.length) ?: return 0
    val end = src.lastIndexOf('.').takeIf { it > start } ?: return 0
    return Smileys.withName(src.substring(start, end).replace('/', '_'))?.picture ?: 0
}

private const val SMILIES_PATH = "/forum/images/smilies/"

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
                // Drawn from the app's emoji where it has one; the alternate text otherwise.
                is Part.Smiley -> if (smileyRes(part.src) != 0) appendInlineContent(part.src, "[表情]").also { lineStart = false } else add("[表情]")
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
    val collapsed = text.replace(COLLAPSED_SPACES, " ")
    return if (atLineStart) collapsed.trimStart(' ') else collapsed
}

private val COLLAPSED_SPACES = Regex("[ \\t\\r\\n]+")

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
private fun SingleBlock(part: Part, style: TextStyle, markedQuote: String?, quoteColor: Color, column: PostColumn, onTap: (PostTap) -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (part) {
        is Part.Quote -> Quote(part, marked = part.pid.isNotEmpty() && part.pid == markedQuote, quoteColor, onTap)
        is Part.Video -> Paragraph(listOf(Part.Link("视频：" + part.url, part.url, false)), style, onTap)
        is Part.Locked -> Notice(part.text)
        Part.Missing -> Notice("帖子内容已缺失")
        is Part.Unparsed -> Text(remember(part.html) { plain(part.html) }, style = style, color = colors.onSurface)
        // Empty when the poll shows as its own card, as it always does now.
        is Part.PollSummary -> if (part.info.isNotBlank() || part.rows.any { it.isNotBlank() }) {
            Notice(part.info + "\n" + part.rows.joinToString("\n"))
        }
        is Part.AttachedImage -> Picture(part.thumbUrl.ifEmpty { part.url }, column) { onTap(PostTap.Image(part.url)) }
        is Part.ExternalImage -> Picture(part.src, column) { onTap(PostTap.Image(part.src)) }
        is Part.UnknownImage -> Picture(part.src, column) { onTap(PostTap.Image(part.src)) }
        is Part.Attachment -> Attachment(part) { onTap(PostTap.Attachment(part.url, part.title)) }
        else -> Unit
    }
}

/**
 * A quoted post as a card: who wrote it and when, then their words. Tapping it shows the quoted post over the
 * thread; while it shows, the card is [marked]. Long words show [QUOTE_LINES] lines, with a button that shows the
 * rest, so a quote doesn't push the reply away.
 */
@Composable
private fun Quote(quote: Part.Quote, marked: Boolean, color: Color, onTap: (PostTap) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var expanded by rememberSaveable(quote.html) { mutableStateOf(false) }
    // Whether the words are longer than the folded quote shows; known once they are laid out.
    var long by remember(quote.html) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        border = if (marked) BorderStroke(2.dp, colors.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (quote.pid.isNotEmpty()) Modifier.clickable(onClickLabel = "查看原楼") { onTap(PostTap.Quote(quote.pid, quote.tid)) }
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
            Text(
                remember(quote.html) { plain(quote.html) },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = if (expanded) Int.MAX_VALUE else QUOTE_LINES,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { if (!expanded) long = it.hasVisualOverflow },
            )
            // Unfolded before a rotation, the words lay out unfolded, which doesn't tell whether they are long.
            if (long || expanded) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 0.dp),
                    modifier = Modifier.semantics { contentDescription = if (expanded) "收起引用" else "展开引用" },
                ) { Text(if (expanded) "收起" else "展开") }
            }
        }
    }
}

/** A quote folded to what [label] says, in [color], until a tap shows it as [quote] draws it. */
@Composable
internal fun FoldedQuote(label: String, color: Color, quote: @Composable () -> Unit) {
    var open by rememberSaveable(label) { mutableStateOf(false) }
    if (open) {
        quote()
        return
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "查看引用") { open = true },
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_block), contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(16.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            Text("内容已折叠，点一下查看", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

/** The lines a folded quote shows. */
private const val QUOTE_LINES = 3

/**
 * A picture in a post: the forum's thumbnail where there is one, on any network; tapping opens the full size. It
 * takes its place before it loads: its own size once it has loaded before, or else a placeholder
 * [PICTURE_PLACEHOLDER] high, so a picture loading moves the posts as little as it can. Above the screen, in the
 * post at the top, a picture that changes height moves the list as much ([LocalPictureAnchor]). A long picture shows
 * only its top, with a label: tapping opens it whole ([LongPicture]).
 */
@Composable
private fun Picture(url: String, postColumn: PostColumn, onClick: () -> Unit) {
    if (LocalInspectionMode.current) return
    val size = PictureSizes[url]
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val anchor = LocalPictureAnchor.current
    val laidOut = remember(url) { LaidOutPicture() }
    SideEffect {
        if (laidOut.column == 0) return@SideEffect
        val height = with(density) { pictureBox(size, laidOut.column, window).height }
        if (height != laidOut.height) {
            anchor?.resized(laidOut.top, height - laidOut.height)
            laidOut.height = height
        }
    }
    // Asked for at the column's width once it is known, whatever the place the picture takes: so it is decoded once,
    // the same before and after its size is known, and never larger than it is.
    val column = postColumn.width
    val long = longPictures(column, window)
    val isLong = size != null && long?.isLong(size.width, size.height) == true
    Box(
        Modifier
            .then(if (size == null) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)) else Modifier)
            .onGloballyPositioned { laidOut.top = it.positionInRoot().y }
            .layout { measurable, constraints ->
                val box = pictureBox(size, constraints.maxWidth, window)
                laidOut.column = constraints.maxWidth
                laidOut.height = box.height
                postColumn.width = constraints.maxWidth
                val placeable = measurable.measure(Constraints.fixed(box.width, box.height))
                layout(box.width, box.height) { placeable.place(0, 0) }
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .semantics { contentDescription = "图片" },
    ) {
        // Asked again if the window's height changes what is long.
        key(long) {
            SizedImage(
                url,
                if (column > 0) IntSize(column, MAX_PICTURE_HEIGHT) else null,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = if (isLong) ContentScale.FillWidth else ContentScale.Fit,
                alignment = Alignment.TopStart,
                request = { if (long != null) set(LongPicture.OPTION, long) else this },
                onLoaded = {
                    // A long picture's own size, not its top's.
                    PictureSizes[url] = if (it is PictureTop) IntSize(it.sourceWidth, it.sourceHeight) else IntSize(it.intrinsicWidth, it.intrinsicHeight)
                },
            )
        }
        if (isLong) LongPictureMark()
    }
}

/** The foot of a long picture's top: it fades into the post, under a label saying a tap shows it whole. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BoxScope.LongPictureMark() {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(LONG_PICTURE_FADE)
            // Into the post card's colour.
            .background(Brush.verticalGradient(listOf(Color.Transparent, colors.surfaceContainerLowest))),
    )
    Surface(
        shape = CircleShape,
        color = colors.secondaryContainer,
        contentColor = colors.onSecondaryContainer,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 16.dp),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(painterResource(R.drawable.ic_image), contentDescription = null, modifier = Modifier.size(18.dp))
            Text("长图 · 点击查看全图", style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

/** How high the fade at the foot of a long picture's top is. */
private val LONG_PICTURE_FADE = 96.dp

/** Which pictures are long in a column [column] pixels wide, in a window [window] pixels high; null until both are known. */
private fun longPictures(column: Int, window: Int) = if (column > 0 && window > 0) LongPicture.forWindow(column, window) else null

/** Where a picture was laid out last, in pixels: its top in the window's root, the column's width and its height. */
private class LaidOutPicture {
    var top = 0f
    var column = 0
    var height = 0
}

/**
 * The sizes of the pictures loaded so far, by address, so a picture shown again takes its place at once: each its own
 * size in pixels, or, for one wider than the column, its proportions at the column's width; a long picture's whole
 * size, though only its top is decoded. Each address has its own state, so a picture loading recomposes only the
 * pictures from its address; the least recently used addresses are forgotten beyond [MAX_PICTURE_SIZES].
 */
internal object PictureSizes {
    private val sizes = object : LinkedHashMap<String, MutableState<IntSize?>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableState<IntSize?>>) = size > MAX_PICTURE_SIZES
    }

    @Synchronized
    private fun state(url: String) = sizes.getOrPut(url) { mutableStateOf(null) }

    operator fun get(url: String): IntSize? = state(url).value

    operator fun set(url: String, size: IntSize) {
        if (size.width <= 0 || size.height <= 0) return
        state(url).value = size
    }
}

private const val MAX_PICTURE_SIZES = 2000

/** The list the posts are in: it keeps what the reader sees in place when a picture above it changes height. */
internal fun interface PictureAnchor {
    /** A picture whose top was at [top] in the window's root changed height by [delta] pixels. */
    fun resized(top: Float, delta: Int)
}

internal val LocalPictureAnchor = staticCompositionLocalOf<PictureAnchor?> { null }

/** The height a picture takes before its size is known. */
private val PICTURE_PLACEHOLDER = 200.dp

/**
 * The place a picture of [size], or of a size not known yet, takes in a column [column] pixels wide, in a window
 * [window] pixels high: a long one's top fills the column, as high as its crop.
 */
private fun Density.pictureBox(size: IntSize?, column: Int, window: Int): IntSize {
    val long = longPictures(column, window)
    if (size != null && long != null && long.isLong(size.width, size.height)) return IntSize(column, long.crop)
    val width = pictureWidth(size?.width?.dp?.roundToPx() ?: 0, column)
    return IntSize(width, pictureHeight(width, size, PICTURE_PLACEHOLDER.roundToPx()))
}

/**
 * How wide a picture shows, given its own width (its pixels as dp) and the column's: a small one, such as an icon,
 * stays small, and one wider than half the column fills it.

 */
internal fun pictureWidth(natural: Int, column: Int): Int = if (natural <= 0 || natural > column / 2) column else natural

/** How tall a picture of [size] shows at [width], in its own proportions; [placeholder] while its size isn't known. */
internal fun pictureHeight(width: Int, size: IntSize?, placeholder: Int): Int =
    if (size == null || size.width <= 0) placeholder
    else (width.toLong() * size.height / size.width).coerceIn(1, MAX_PICTURE_HEIGHT.toLong()).toInt()

/** The tallest a picture shows, in pixels, within what a layout can measure. */
private const val MAX_PICTURE_HEIGHT = 32_000

/** An attachment: its name and the forum's note on it, such as its size; tapping downloads it. */
@Composable
private fun Attachment(attachment: Part.Attachment, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_attachment), contentDescription = null, tint = colors.primary)
            Column(Modifier.padding(start = 12.dp)) {
                Text(attachment.title, style = MaterialTheme.typography.bodyLarge, color = colors.primary)
                attachment.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }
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

/** A post's words as plain text, for replying to it, quoting, sharing and copying it; quotes are left out. */
internal fun postText(parts: List<Part>): String = buildString {
    for (part in parts) {
        when (part) {
            is Part.Text -> append(collapse(part.text, isEmpty() || last() == '\n'))
            is Part.Link -> append(part.text.ifBlank { part.url })
            is Part.Email -> append(part.address)
            is Part.FloorLink -> append(part.text)
            Part.LineBreak -> append('\n')
            Part.Space -> append(' ')
            is Part.AttachedImage, is Part.ExternalImage, is Part.UnknownImage -> append("[图片]")
            is Part.Attachment -> append(part.title)
            is Part.Video -> append(part.url)
            is Part.Unparsed -> append(plain(part.html))
            is Part.Locked -> append(part.text)
            else -> Unit
        }
    }
}.lines().joinToString("\n") { it.trimEnd() }.replace(EMPTY_LINES, "\n\n").trim()

/** HTML as plain text, its lines trimmed and runs of empty lines kept to one. */
internal fun plain(html: String): String =
    HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        .replace('\uFFFC', ' ')
        .lines().map { it.trim() }
        .joinToString("\n")
        .replace(EMPTY_LINES, "\n\n")
        .trim()

/** Two empty lines or more. */
private val EMPTY_LINES = Regex("\n{3,}")
