package com.lichader.hipdanext.ui

import android.widget.ImageView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestBuilder
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.davemorrissey.labs.subscaleview.decoder.CompatDecoderFactory
import com.davemorrissey.labs.subscaleview.decoder.ImageDecoder
import com.davemorrissey.labs.subscaleview.decoder.ImageRegionDecoder
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageDecoder
import com.davemorrissey.labs.subscaleview.decoder.SkiaImageRegionDecoder
import android.graphics.PointF
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.glide.ImageEvents
import com.lichader.hipdanext.ui.theme.WindowLayout
import com.lichader.hipdanext.ui.theme.currentWindowLayout
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The counter the top bar shows for the page at [page] (from 0) of [count], such as `3 / 12`. */
internal fun pageCounter(page: Int, count: Int) = "${page + 1} / $count"

/** The post a picture is in, such as `7# 骑行老张`, or null if the picture has no author. */
internal fun postLabel(image: ContentImg): String? {
    val author = image.author?.takeIf { it.isNotEmpty() } ?: return null
    return if (image.floor > 0) "${image.floor}# $author" else author
}

/**
 * The picture viewer: [images] on a black page, swiped sideways, opening at [startIndex]. A page asks [loadImage] for its
 * picture when it is composed, which is when it is next to the one shown. A tap shows or hides the bars,
 * a top bar with the counter, the post and 返回, and a bottom bar with 保存 and 分享. Half-folded, the picture is above
 * the hinge and the controls below it. The bars start shown; hiding them also hides the system bars.
 */
@Composable
fun ImageViewerScreen(
    images: List<ContentImg>,
    startIndex: Int,
    loadImage: (url: String) -> Unit,
    onClose: () -> Unit,
    onSave: (url: String) -> Unit,
    onShare: (url: String) -> Unit,
    layout: WindowLayout = currentWindowLayout(),
) {
    val pager = rememberPagerState(initialPage = startIndex) { images.size }
    var barsShown by rememberSaveable { mutableStateOf(true) }
    val tabletop = layout == WindowLayout.Tabletop
    SystemBars(barsShown)

    val current = images[pager.currentPage]
    val toggle = { barsShown = !barsShown }
    val picture: @Composable (Modifier) -> Unit = { modifier ->
        HorizontalPager(
            state = pager,
            // As the old viewer's: the neighbours load too.
            beyondViewportPageCount = 1,
            modifier = modifier,
        ) { page ->
            ViewerPage(images[page], thumbnailFirst = page == startIndex, loadImage = loadImage, onTap = toggle)
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (tabletop) {
            Column(Modifier.fillMaxSize()) {
                picture(Modifier.weight(1f).fillMaxWidth())
                Box(Modifier.weight(1f).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(BottomBarSides)), Alignment.Center) {
                    if (barsShown) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Info(pager.currentPage, images.size, current)
                            Actions(onClose, { onSave(current.content) }, { onShare(current.content) })
                        }
                    }
                }
            }
        } else {
            picture(Modifier.fillMaxSize())
            AnimatedVisibility(barsShown, modifier = Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(TopBarSides))
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(onClick = onClose) {
                        Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回", tint = Color.White)
                    }
                    Info(pager.currentPage, images.size, current, row = true)
                }
            }
            AnimatedVisibility(barsShown, modifier = Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.5f))
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(BottomBarSides)),
                    Alignment.Center,
                ) { Actions(null, { onSave(current.content) }, { onShare(current.content) }) }
            }
        }
    }
}

/** The top bar keeps clear of the status bar and the cutout, the bottom one of the navigation bar. */
private val TopBarSides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
private val BottomBarSides = WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal

/** Hides the system bars with the viewer's bars, and brings them back with them. */
@Composable
private fun SystemBars(shown: Boolean) {
    val context = LocalContext.current
    LaunchedEffect(shown) {
        val window = UIUtils.findActivity(context)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (shown) controller.show(WindowInsetsCompat.Type.systemBars()) else controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

/** The counter and the post of the picture shown; in the top bar they share a row. */
@Composable
private fun Info(page: Int, count: Int, image: ContentImg, row: Boolean = false) {
    val counter = pageCounter(page, count)
    val label = postLabel(image)
    if (row) {
        Text(counter, color = Color.White, style = MaterialTheme.typography.titleMedium)
        if (label != null) {
            Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    } else {
        Text(counter, color = Color.White, style = MaterialTheme.typography.titleMedium)
        if (label != null) Text(label, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** 保存 and 分享, and 返回 where the top bar is not there to have it. */
@Composable
private fun Actions(onBack: (() -> Unit)?, onSave: () -> Unit, onShare: () -> Unit) {
    Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回", tint = Color.White)
            }
        }
        TextButton(onClick = onSave, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
            Icon(painterResource(R.drawable.outline_file_download_24), contentDescription = null)
            Text("保存", modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = onShare, colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) {
            Icon(painterResource(R.drawable.outline_share_24), contentDescription = null)
            Text("分享", modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * One picture. Its download starts when the page does, as the old viewer's did, and reports through [ImageEvents]. The
 * first page shows its thumbnail from Glide's cache while the picture opens. A still picture can be zoomed by pinching
 * and double tap, and a long one opens at the width of the screen.
 */
@Composable
private fun ViewerPage(image: ContentImg, thumbnailFirst: Boolean, loadImage: (String) -> Unit, onTap: () -> Unit) {
    val url = image.content
    val info = remember(url) { ImageContainer.getImageInfo(url) }
    var status by remember(url) { mutableIntStateOf(info.status) }
    var progress by remember(url) { mutableIntStateOf(info.progress) }
    var thumbnailShown by remember(url) { mutableStateOf(thumbnailFirst) }

    LaunchedEffect(url) {
        // Listening first, so no result is missed.
        launch(start = CoroutineStart.UNDISPATCHED) {
            ImageEvents.events.filter { it.imageUrl == url }.collect { event ->
                when {
                    event.status == ImageInfo.SUCCESS || info.isSuccess -> status = ImageInfo.SUCCESS
                    event.status == ImageInfo.IN_PROGRESS -> {
                        if (event.progress > progress) progress = event.progress
                        status = ImageInfo.IN_PROGRESS
                    }
                    event.status == ImageInfo.FAIL -> status = ImageInfo.FAIL
                }
            }
        }
        // Whether the file is still there is read off the main thread; a picture whose file has gone loads again.
        if (!withContext(Dispatchers.IO) { info.isSuccess } && !info.isFail) {
            status = ImageInfo.IN_PROGRESS
            loadImage(url)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            // Taps where no picture is, such as the black around it or the progress.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onTap),
        Alignment.Center,
    ) {
        if (thumbnailShown && !info.isGif) Thumbnail(image)
        when {
            status == ImageInfo.SUCCESS && info.isDownloaded -> {
                if (info.isGif) {
                    GifPicture(url, info.width, info.height)
                } else {
                    ScalePicture(
                        info,
                        onTap = onTap,
                        onLoaded = { thumbnailShown = false },
                        // Not once the file was found gone and the picture is loading again.
                        onError = { if (status == ImageInfo.SUCCESS) status = ImageInfo.FAIL },
                    )
                }
            }
            status == ImageInfo.FAIL -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("图片加载失败", color = Color.White, modifier = Modifier.semantics { stateDescription = "加载失败" })
                // One request a tap; a failure is never asked for again by itself.
                TextButton(
                    onClick = {
                        progress = 0
                        status = ImageInfo.IN_PROGRESS
                        loadImage(url)
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                ) { Text("重试") }
            }
            progress > 0 -> CircularProgressIndicator(progress = { progress / 100f }, color = Color.White)
            else -> CircularProgressIndicator(color = Color.White)
        }
    }
}

/**
 * [builder] for a picture shown inside the screen: decoded to fit [screen], and never larger than the picture itself, so
 * its bitmap is no more than the screen's pixels however large the picture is.
 */
internal fun <T> screenRequest(builder: RequestBuilder<T>, width: Int, height: Int, screen: IntSize): RequestBuilder<T> {
    // A picture of unknown size is asked for at the screen's; Glide's GIF decoder samples by the size it is asked for.
    val scale = if (width > 0 && height > 0) minOf(1f, screen.width.toFloat() / width, screen.height.toFloat() / height) else 1f
    val fit = if (scale < 1f) IntSize((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1)) else if (width > 0 && height > 0) IntSize(width, height) else screen
    return builder.override(fit.width, fit.height).downsample(DownsampleStrategy.CENTER_INSIDE).dontTransform()
}

/** The small picture from Glide's cache, as the old viewer put on the first page, at the screen's size at most. */
@Composable
internal fun Thumbnail(image: ContentImg) {
    val screen = LocalWindowInfo.current.containerSize
    AndroidView(
        factory = { context -> ImageView(context) },
        update = { view ->
            val context = view.context
            val info = ImageContainer.getImageInfo(image.content)
            val thumb = ImageContainer.getImageInfo(image.thumbUrl)
            val shown = if (thumb.isSuccess) thumb else info
            if (!info.isGif && GlideHelper.isOkToLoad(context) && shown.isSuccess && view.tag != shown.url) {
                view.tag = shown.url
                screenRequest(Glide.with(context).asBitmap().load(shown.url), shown.width, shown.height, screen)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(view)
            }
        },
        onRelease = { view -> if (GlideHelper.isOkToLoad(view.context)) Glide.with(view.context).clear(view) },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * The room a GIF of [width] × [height] is fitted in. Glide samples a moving GIF's frames down by a power of two only, so
 * they could come out at up to twice the size asked for; it is asked for the picture over the smallest power of two
 * that fits it in [screen] instead.
 */
internal fun gifRoom(width: Int, height: Int, screen: IntSize): IntSize {
    if (width <= 0 || height <= 0) return screen
    var sample = 1
    while (width / sample > screen.width || height / sample > screen.height) sample *= 2
    return IntSize(width / sample, height / sample)
}

/** An animated picture, moving, its frames decoded at the screen's size at most. */
@Composable
internal fun GifPicture(url: String, width: Int, height: Int) {
    val screen = LocalWindowInfo.current.containerSize
    AndroidView(
        factory = { context -> ImageView(context) },
        update = { view ->
            if (GlideHelper.isOkToLoad(view.context) && view.tag != url) {
                view.tag = url
                screenRequest(Glide.with(view.context).load(url), width, height, gifRoom(width, height, screen))
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(view)
            }
        },
        onRelease = { view -> if (GlideHelper.isOkToLoad(view.context)) Glide.with(view.context).clear(view) },
        modifier = Modifier.fillMaxSize(),
    )
}

/** A still picture that pinch and double tap zoom, drawn by tiles so a large one needs no more memory than the screen. */
@Composable
private fun ScalePicture(info: ImageInfo, onTap: () -> Unit, onLoaded: () -> Unit, onError: () -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val loaded by rememberUpdatedState(onLoaded)
    val error by rememberUpdatedState(onError)
    val currentInfo by rememberUpdatedState(info)
    AndroidView(
        factory = { context ->
            SubsamplingScaleImageView(context).apply {
                setMinimumDpi(36)
                setMinimumTileDpi(160)
                orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                setBitmapDecoderFactory(CompatDecoderFactory<ImageDecoder>(SkiaImageDecoder::class.java, Utils.getBitmapConfig()))
                setRegionDecoderFactory(CompatDecoderFactory<ImageRegionDecoder>(SkiaImageRegionDecoder::class.java, Utils.getBitmapConfig()))
                setOnClickListener { tap() }
                setOnImageEventListener(object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                    override fun onImageLoaded() {
                        loaded()
                        if (currentInfo.isLongImage) {
                            val scale = width.toFloat() / currentInfo.width
                            // The center is in the picture's own pixels.
                            animateScaleAndCenter(scale, PointF(sWidth / 2f, 0f))
                                ?.withDuration(500)
                                ?.withEasing(SubsamplingScaleImageView.EASE_OUT_QUAD)
                                ?.withInterruptible(false)
                                ?.start()
                            setDoubleTapZoomScale(scale)
                        }
                    }

                    override fun onImageLoadError(e: Exception) = error()
                })
            }
        },
        update = update@{ view ->
            val path = info.path ?: return@update
            if (view.tag != path) {
                view.tag = path
                view.setImage(ImageSource.uri(path))
            }
        },
        onRelease = { view -> view.recycle() },
        modifier = Modifier.fillMaxSize(),
    )
}
