package com.lichader.hipdanext.ui.post

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextPaint
import android.text.style.ReplacementSpan
import android.util.TypedValue
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.lichader.hipdanext.R

/** An uploaded image's code in a post's text, `[attachimg]ID[/attachimg]`, as the forum's editor writes it. */
private val ImageCode = Regex("""\[attachimg](\d+)\[/attachimg]""")

/** The codes of the images in [text], in order: where each is, and its attachment ID. */
internal fun imageCodes(text: CharSequence): Sequence<Pair<IntRange, String>> =
    ImageCode.findAll(text).map { it.range to it.groupValues[1] }

/** The attachment IDs of the images in [text], in order. */
internal fun imageIds(text: CharSequence): List<String> = imageCodes(text).map { it.second }.toList()

/**
 * How a post's text box shows the codes of its images: as 图片 N blocks, N from [numbers] by attachment ID, on
 * [container] in [content]. A code without a number stays text.
 */
internal data class ImageBlockStyle(val numbers: Map<String, Int>, @ColorInt val container: Int, @ColorInt val content: Int)

/**
 * An image's code drawn as a block: the image icon and 图片 [number], on a rounded chip centred on the line. Only the
 * drawing changes: the text keeps the code, which is sent as it is.
 */
internal class ImageBlockSpan(context: Context, val number: Int, @ColorInt private val container: Int, @ColorInt private val content: Int) :
    ReplacementSpan() {

    private val metrics = context.resources.displayMetrics
    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, metrics)

    private val label = "图片 $number"
    private val height = dp(28f)
    private val startPadding = dp(6f)
    private val endPadding = dp(10f)
    private val gap = dp(6f)
    private val iconSize = dp(18f)
    private val radius = dp(8f)
    private val labelSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, metrics)
    private val icon: Drawable = checkNotNull(ContextCompat.getDrawable(context, R.drawable.ic_image)).mutate().apply { setTint(content) }
    private val rect = RectF()

    private fun labelPaint(paint: Paint) = TextPaint(paint).apply {
        textSize = labelSize
        color = content
        typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Typeface.create(paint.typeface, 600, false) else Typeface.create(paint.typeface, Typeface.BOLD)
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) {
            // The line keeps the text's own height, made taller where the block needs it.
            paint.getFontMetricsInt(fm)
            val centre = (fm.ascent + fm.descent) / 2
            val half = (height / 2).toInt() + 1
            fm.ascent = minOf(fm.ascent, centre - half)
            fm.top = minOf(fm.top, fm.ascent)
            fm.descent = maxOf(fm.descent, centre + half)
            fm.bottom = maxOf(fm.bottom, fm.descent)
        }
        return (startPadding + iconSize + gap + labelPaint(paint).measureText(label) + endPadding).toInt() + 1
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val labelPaint = labelPaint(paint)
        val centre = y + (paint.ascent() + paint.descent()) / 2
        rect.set(x, centre - height / 2, x + getSize(paint, text, start, end, null), centre + height / 2)
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = container }
        canvas.drawRoundRect(rect, radius, radius, background)
        val iconLeft = (x + startPadding).toInt()
        val iconTop = (centre - iconSize / 2).toInt()
        icon.setBounds(iconLeft, iconTop, iconLeft + iconSize.toInt(), iconTop + iconSize.toInt())
        icon.draw(canvas)
        val baseline = centre - (labelPaint.ascent() + labelPaint.descent()) / 2
        canvas.drawText(label, x + startPadding + iconSize + gap, baseline, labelPaint)
    }
}
