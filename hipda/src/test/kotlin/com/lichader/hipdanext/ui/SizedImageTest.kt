package com.lichader.hipdanext.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Glide
import com.bumptech.glide.GlideBuilder
import com.bumptech.glide.Priority
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.data.DataFetcher
import com.bumptech.glide.load.engine.bitmap_recycle.LruBitmapPool
import com.bumptech.glide.load.engine.cache.LruResourceCache
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.target.Target
import com.bumptech.glide.signature.ObjectKey
import com.lichader.hipdanext.forum.thread.Part
import com.lichader.hipdanext.glide.AvatarModel
import com.lichader.hipdanext.glide.LongPicture
import com.lichader.hipdanext.glide.PictureTop
import com.lichader.hipdanext.ui.main.Avatar
import com.lichader.hipdanext.ui.thread.PictureSizes
import com.lichader.hipdanext.ui.thread.PostTap
import com.lichader.hipdanext.ui.thread.PostBody
import java.io.ByteArrayInputStream
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Pictures and avatars loaded by Glide at the size they take on the screen. The pictures are drawn in the test and
 * handed to Glide by a loader of its own, which also records the size each load asks for.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class SizedImageTest {

    @get:Rule
    val compose = createComposeRule()

    private class Load(val model: Any, val width: Int, val height: Int, val downsample: DownsampleStrategy?)

    private val loads = CopyOnWriteArrayList<Load>()
    private val pictures = ConcurrentHashMap<String, ByteArray>()
    private val memoryCache = LruResourceCache(64L * 1024 * 1024)
    private val bitmapPool = LruBitmapPool(64L * 1024 * 1024)

    private inner class Loader<M : Any>(private val address: (M) -> String) : ModelLoader<M, InputStream> {
        override fun buildLoadData(model: M, width: Int, height: Int, options: Options): ModelLoader.LoadData<InputStream> {
            loads += Load(model, width, height, options.get(DownsampleStrategy.OPTION))
            return ModelLoader.LoadData(ObjectKey(model), object : DataFetcher<InputStream> {
                override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
                    callback.onDataReady(ByteArrayInputStream(pictures.getValue(address(model))))
                }

                override fun cleanup() = Unit
                override fun cancel() = Unit
                override fun getDataClass() = InputStream::class.java
                override fun getDataSource() = DataSource.REMOTE
            })
        }

        override fun handles(model: M) = address(model).startsWith(TEST)
    }

    private fun <M : Any> factory(address: (M) -> String) = object : ModelLoaderFactory<M, InputStream> {
        override fun build(factories: MultiModelLoaderFactory): ModelLoader<M, InputStream> = Loader(address)
        override fun teardown() = Unit
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Glide.tearDown()
        Glide.init(context, GlideBuilder().setMemoryCache(memoryCache).setBitmapPool(bitmapPool))
        Glide.get(context).registry
            .prepend(String::class.java, InputStream::class.java, factory<String> { it })
            .prepend(AvatarModel::class.java, InputStream::class.java, factory<AvatarModel> { it.url })
    }

    @After
    fun tearDown() = Glide.tearDown()

    /** A picture [width] × [height] pixels at [url]. */
    private fun picture(url: String, width: Int, height: Int) {
        pictures[url] = ByteArrayOutputStream().also {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.RED) }
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
    }

    /** A picture [width] × [height] pixels at [url], red, green and blue in bands 1000 rows high. */
    private fun banded(url: String, width: Int, height: Int) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint()
        for (y in 0 until height step 1000) {
            paint.color = BANDS[(y / 1000) % BANDS.size]
            canvas.drawRect(0f, y.toFloat(), width.toFloat(), y + 1000f, paint)
        }
        pictures[url] = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
    }

    /** Waits for Glide's threads, then for what they post to the screen, until [done]. */
    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
    }

    private fun showPicture(url: String, column: androidx.compose.ui.unit.Dp) {
        compose.setContent {
            Box(Modifier.width(column)) { PostBody(listOf(Part.ExternalImage(url)), TextStyle.Default) {} }
        }
    }

    @Test
    fun aPictureIsAskedForOnceAtTheColumnsWidthAndNotDecodedLargerThanItIs() {
        val url = "$TEST/600x800.png"
        picture(url, 600, 800)
        // 300 dp at 3 pixels a dp: a column 900 pixels wide, wider than the picture.
        showPicture(url, 300.dp)
        waitFor("the picture") { PictureSizes[url] != null }

        assertEquals("its own size, not stretched to the column", IntSize(600, 800), PictureSizes[url])
        val asked = loads.filter { it.model == url }
        assertEquals("one load, the same before and after its place is known", 1, asked.map { it.width to it.height }.distinct().size)
        assertEquals("the column's width", 900, asked.first().width)
        assertTrue("never the picture's own size nor the display's", asked.none { it.width == Target.SIZE_ORIGINAL || it.width >= 2400 })
        assertEquals(DownsampleStrategy.CENTER_INSIDE, asked.first().downsample)

        // Drawn at the column's width in its own proportions, as before, and whole.
        val bounds = compose.onNodeWithContentDescription("图片").getUnclippedBoundsInRoot()
        assertEquals(300f, bounds.width.value, 0.5f)
        assertEquals(400f, bounds.height.value, 0.5f)
        compose.onNodeWithText(LONG_LABEL).assertDoesNotExist()
    }

    @Test
    fun aLongPictureShowsItsTopWithALabelAndATapOpensItWhole() {
        val url = "$TEST/1080x20000.png"
        banded(url, 1080, 20_000)
        val taps = mutableListOf<PostTap>()
        var window = 0
        val scroll = ScrollState(0)
        compose.setContent {
            window = LocalWindowInfo.current.containerSize.height
            Column(Modifier.width(300.dp).verticalScroll(scroll)) {
                PostBody(listOf(Part.ExternalImage(url)), TextStyle.Default) { taps += it }
            }
        }
        waitFor("the picture") { PictureSizes[url] != null }
        compose.waitForIdle()

        assertEquals("its own size, for its place", IntSize(1080, 20_000), PictureSizes[url])
        // The column 900 pixels wide; the window 891 dp high at 3 pixels a dp, and the top 1.2 windows high.
        assertEquals(2673, window)
        val picture = compose.onNodeWithContentDescription("图片")
        val bounds = picture.getUnclippedBoundsInRoot()
        assertEquals(300f, bounds.width.value, 0.5f)
        assertEquals(window * 6 / 5 / 3f, bounds.height.value, 0.5f)
        compose.onNodeWithText(LONG_LABEL).assertIsDisplayed()

        // Red, green, blue down from the top, at 900 / 1080 of their size.
        val left = 20
        val top = picture.captureToImage().asAndroidBitmap()
        assertEquals(android.graphics.Color.RED, top.getPixel(left, 400))
        assertEquals(android.graphics.Color.GREEN, top.getPixel(left, 1200))
        assertEquals(android.graphics.Color.BLUE, top.getPixel(left, 2000))
        // Scrolled to its foot, taller than the window: red there (its rows 3000 to 3848), faded into the post, white, at the very foot.
        compose.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
        val foot = picture.captureToImage().asAndroidBitmap()
        val bottom = foot.height - 1
        assertEquals(android.graphics.Color.RED, foot.getPixel(left, bottom - 96 * 3 - 10))
        val fading = foot.getPixel(left, bottom - 96 * 3 / 2)
        assertTrue("half way: ${Integer.toHexString(fading)}", android.graphics.Color.green(fading) in 60..200)
        val end = foot.getPixel(left, bottom)
        assertTrue("the post's colour: ${Integer.toHexString(end)}", android.graphics.Color.green(end) >= 250 && android.graphics.Color.blue(end) >= 250)

        picture.performClick()
        assertEquals(listOf<PostTap>(PostTap.Image(url)), taps)
    }

    @Test
    fun aLongPicturesTopIsDecodedAloneAndGoesBackToGlide() {
        val url = "$TEST/long.png"
        banded(url, 1080, 20_000)
        val rule = LongPicture.forWindow(900, 2400)
        var shown by mutableStateOf(true)
        var loaded: Drawable? = null
        compose.setContent {
            if (shown) {
                SizedImage(
                    url, IntSize(900, 32_000), contentDescription = null,
                    request = { set(LongPicture.OPTION, rule) }, onLoaded = { loaded = it },
                )
            }
        }
        waitFor("the picture") { loaded != null }

        val top = loaded as PictureTop
        assertEquals(1080, top.sourceWidth)
        assertEquals(20_000, top.sourceHeight)
        assertEquals("the column by the crop", 900 to rule.crop, top.bitmap.width to top.bitmap.height)
        assertTrue(top.bitmap.allocationByteCount <= 900 * rule.crop * 4)

        // Left: kept in Glide's memory cache, then put back in its pool once the cache lets it go.
        shown = false
        compose.waitForIdle()
        assertEquals(top.bitmap.allocationByteCount.toLong(), memoryCache.currentSize)
        bitmapPool.clearMemory()
        memoryCache.clearMemory()
        // Glide recycles it on the main thread.
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(top.bitmap.allocationByteCount.toLong(), bitmapPool.currentSize)
    }

    @Test
    fun aPictureWiderThanTheColumnIsDecodedAtTheColumnsWidth() {
        val url = "$TEST/2000x1000.png"
        picture(url, 2000, 1000)
        showPicture(url, 200.dp)
        waitFor("the picture") { PictureSizes[url] != null }

        assertEquals(IntSize(600, 300), PictureSizes[url])
    }

    @Test
    fun noUpscaling() {
        // The decode keeps a picture smaller than its space at its own size, whatever the space.
        assertEquals(1f, DownsampleStrategy.CENTER_INSIDE.getScaleFactor(600, 800, 1500, 32_000), 0f)
        val builder = sizedRequest(Glide.with(ApplicationProvider.getApplicationContext<Context>()).asDrawable(), IntSize(300, 200))
        assertEquals(300, builder.overrideWidth)
        assertEquals(200, builder.overrideHeight)
        assertEquals(DownsampleStrategy.CENTER_INSIDE, builder.options.get(DownsampleStrategy.OPTION))
    }

    @Test
    fun anAvatarIsAskedForAtItsOwnSize() {
        picture("$TEST/avatar-1.png", 200, 200)
        compose.setContent { Avatar("1", "骑行老张", 40.dp, avatars = { "$TEST/avatar-$it.png" }) }
        waitFor("the avatar's load") { loads.isNotEmpty() }

        val load = loads.single()
        // 40 dp at 3 pixels a dp.
        assertEquals(120, load.width)
        assertEquals(120, load.height)
        // Cropped to the circle: decoded with its shorter side no smaller than the circle, and never enlarged.
        val downsample = load.downsample!!
        assertEquals(DownsampleStrategy.AT_LEAST, downsample)
        assertEquals("a small one stays its size", 1f, downsample.getScaleFactor(64, 64, 120, 120), 0f)
        assertTrue("a wide one still fills the circle", 240 * downsample.getScaleFactor(400, 240, 120, 120) >= 120)
    }

    @Test
    fun leavingTheScreenGivesTheBitmapBackToGlide() {
        val url = "$TEST/leaves.png"
        picture(url, 600, 800)
        var shown by mutableStateOf(true)
        var loaded: Drawable? = null
        compose.setContent {
            if (shown) SizedImage(url, IntSize(300, 300), contentDescription = null, onLoaded = { loaded = it })
        }
        waitFor("the picture") { loaded != null }
        assertTrue("fits its space", loaded!!.intrinsicWidth <= 300 && loaded!!.intrinsicHeight <= 300)
        assertEquals("in use, not in Glide's cache", 0L, memoryCache.currentSize)

        shown = false
        compose.waitForIdle()
        assertTrue("back in Glide's cache", memoryCache.currentSize > 0)
    }

    /** A picture that plays, as a GIF does: it counts the frames drawn. */
    private class Playing : Drawable(), Animatable {
        var running = false
        var drawn = 0

        override fun start() {
            running = true
        }

        override fun stop() {
            running = false
        }

        override fun isRunning() = running
        override fun draw(canvas: Canvas) {
            drawn++
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
        override fun getIntrinsicWidth() = 10
        override fun getIntrinsicHeight() = 10
    }

    @Test
    fun anAnimatedPicturePlaysWhileItShows() {
        val playing = Playing()
        var shown by mutableStateOf(true)
        compose.setContent {
            if (shown) SizedImage(playing, IntSize(10, 10), contentDescription = "动图", modifier = Modifier.width(10.dp))
        }
        waitFor("the picture") { playing.running }
        assertNotNull(playing.callback)

        // Its next frame is drawn.
        val drawn = playing.drawn
        compose.runOnIdle { playing.invalidateSelf() }
        compose.waitForIdle()
        assertTrue("${playing.drawn} > $drawn", playing.drawn > drawn)

        shown = false
        compose.waitForIdle()
        assertFalse(playing.running)
    }

    private companion object {
        const val TEST = "test-picture:"
        const val LONG_LABEL = "长图 · 点击查看全图"
        val BANDS = intArrayOf(android.graphics.Color.RED, android.graphics.Color.GREEN, android.graphics.Color.BLUE)
    }
}
