package com.lichader.hipdanext.ui

import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlin.math.roundToInt

/**
 * A picture Glide loads for a space of [size] pixels, drawn into this composable by [contentScale] and [alignment].
 * Glide decodes it to fit [size], and never larger than the picture itself: drawing scales it from there. Nothing
 * shows until it has loaded, nor when it fails; with [size] null nothing is asked for yet. Leaving the composition
 * clears the request, so Glide takes the bitmap back. An animated GIF plays.
 *
 * [request] adds to the request, such as its cache or another downsample that doesn't enlarge; [onLoaded] is told the
 * picture Glide gives.
 */
@Composable
internal fun SizedImage(
    model: Any,
    size: IntSize?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    alignment: Alignment = Alignment.Center,
    request: RequestBuilder<Drawable>.() -> RequestBuilder<Drawable> = { this },
    onLoaded: (Drawable) -> Unit = {},
) {
    var painter by remember(model, size) { mutableStateOf<DrawablePainter?>(null) }
    if (size != null && size.width > 0 && size.height > 0) {
        val context = LocalContext.current
        val glide = remember(context) { Glide.with(context) }
        val loaded by rememberUpdatedState(onLoaded)
        DisposableEffect(glide, model, size) {
            val target = object : CustomTarget<Drawable>(size.width, size.height) {
                override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                    painter?.stop()
                    painter = DrawablePainter(resource).also { it.start() }
                    loaded(resource)
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    painter?.stop()
                    painter = null
                }
            }
            sizedRequest(glide.load(model), size).request().into(target)
            onDispose { glide.clear(target) }
        }
    }
    painter?.let { Image(it, contentDescription, modifier, alignment, contentScale) }
}

/** [builder] for a space of [size] pixels: decoded to fit it, and never larger than the picture itself. */
internal fun <T> sizedRequest(builder: RequestBuilder<T>, size: IntSize): RequestBuilder<T> =
    builder.override(size.width, size.height).downsample(DownsampleStrategy.CENTER_INSIDE)

/** Draws a drawable Glide gives, and plays it while started if it is animated, as a GIF is. */
private class DrawablePainter(private val drawable: Drawable) : Painter() {
    // Counts the frames an animated picture asks to have drawn; reading it in onDraw draws each.
    private var frame by mutableIntStateOf(0)
    private val handler = Handler(Looper.getMainLooper())
    private val callback = object : Drawable.Callback {
        override fun invalidateDrawable(who: Drawable) {
            frame++
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, time: Long) {
            handler.postAtTime(what, time)
        }

        override fun unscheduleDrawable(who: Drawable, what: Runnable) {
            handler.removeCallbacks(what)
        }
    }

    fun start() {
        drawable.callback = callback
        drawable.setVisible(true, true)
        (drawable as? Animatable)?.start()
    }

    fun stop() {
        (drawable as? Animatable)?.stop()
        drawable.setVisible(false, false)
        drawable.callback = null
    }

    override val intrinsicSize: Size
        get() = if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
            Size(drawable.intrinsicWidth.toFloat(), drawable.intrinsicHeight.toFloat())
        } else {
            Size.Unspecified
        }

    override fun DrawScope.onDraw() {
        frame
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.roundToInt(), size.height.roundToInt())
            drawable.draw(canvas.nativeCanvas)
        }
    }
}
