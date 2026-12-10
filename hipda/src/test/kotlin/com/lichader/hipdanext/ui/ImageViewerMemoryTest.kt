package com.lichader.hipdanext.ui

import android.content.Context
import androidx.activity.ComponentActivity
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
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
import com.bumptech.glide.load.resource.gif.GifDrawable
import com.bumptech.glide.signature.ObjectKey
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageTypeSpecifier
import javax.imageio.metadata.IIOMetadataNode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The picture viewer's placeholder and its GIFs, which sit in memory beside the tiled picture: neither may be decoded
 * larger than the screen, whatever the picture is. The pictures are drawn in the test and handed to Glide by a loader
 * of its own, which records the size each load asks for.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi")
class ImageViewerMemoryTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Load(val model: Any, val width: Int, val height: Int, val downsample: DownsampleStrategy?)

    private val loads = CopyOnWriteArrayList<Load>()
    private val pictures = ConcurrentHashMap<String, ByteArray>()
    private val files = mutableListOf<File>()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // The window 891 dp by 411 dp at 3 pixels a dp.
    private val screenWidth = 1233
    private val screenHeight = 2673

    private inner class Loader : ModelLoader<String, InputStream> {
        override fun buildLoadData(model: String, width: Int, height: Int, options: Options): ModelLoader.LoadData<InputStream> {
            loads += Load(model, width, height, options.get(DownsampleStrategy.OPTION))
            return ModelLoader.LoadData(ObjectKey(model), object : DataFetcher<InputStream> {
                override fun loadData(priority: Priority, callback: DataFetcher.DataCallback<in InputStream>) {
                    callback.onDataReady(ByteArrayInputStream(pictures.getValue(model)))
                }

                override fun cleanup() = Unit
                override fun cancel() = Unit
                override fun getDataClass() = InputStream::class.java
                override fun getDataSource() = DataSource.REMOTE
            })
        }

        override fun handles(model: String) = model.startsWith(TEST)
    }

    @Before
    fun setUp() {
        Glide.tearDown()
        Glide.init(
            context,
            GlideBuilder().setMemoryCache(LruResourceCache(64L * 1024 * 1024)).setBitmapPool(LruBitmapPool(64L * 1024 * 1024)),
        )
        Glide.get(context).registry.prepend(String::class.java, InputStream::class.java, object : ModelLoaderFactory<String, InputStream> {
            override fun build(factories: MultiModelLoaderFactory): ModelLoader<String, InputStream> = Loader()
            override fun teardown() = Unit
        })
    }

    @After
    fun tearDown() {
        Glide.tearDown()
        ImageContainer.clear()
        files.forEach { it.delete() }
    }

    /** A downloaded picture [width] × [height] pixels at [url], in [format]. */
    private fun download(url: String, width: Int, height: Int, format: String): ContentImg {
        val bytes = if (format == "gif") animatedGif(width, height) else ByteArrayOutputStream().also {
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            image.createGraphics().apply { color = java.awt.Color.RED; fillRect(0, 0, width, height); dispose() }
            assertTrue(ImageIO.write(image, format, it))
        }.toByteArray()
        pictures[url] = bytes
        val file = File.createTempFile("viewer", ".$format").also { it.writeBytes(bytes); files += it }
        ImageContainer.getImageInfo(url).apply {
            setWidth(width)
            setHeight(height)
            setMime("image/$format")
            setPath(file.path)
            setStatus(ImageInfo.SUCCESS)
        }
        return ContentImg(url, bytes.size.toLong(), "")
    }

    /** A GIF of two frames, red then blue. */
    private fun animatedGif(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("gif").next()
        val stream = ImageIO.createImageOutputStream(out)
        writer.output = stream
        writer.prepareWriteSequence(null)
        for (color in listOf(java.awt.Color.RED, java.awt.Color.BLUE)) {
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            image.createGraphics().apply { this.color = color; fillRect(0, 0, width, height); dispose() }
            val param = writer.defaultWriteParam
            val metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param)
            val format = metadata.nativeMetadataFormatName
            val root = metadata.getAsTree(format) as IIOMetadataNode
            val control = (root.getElementsByTagName("GraphicControlExtension").item(0) as IIOMetadataNode)
            control.setAttribute("delayTime", "10")
            metadata.setFromTree(format, root)
            writer.writeToSequence(IIOImage(image, null, metadata), param)
        }
        writer.endWriteSequence()
        writer.dispose()
        stream.close()
        return out.toByteArray()
    }

    private fun imageViews(view: View, into: MutableList<ImageView> = mutableListOf()): List<ImageView> {
        if (view is ImageView) into += view
        if (view is ViewGroup) for (i in 0 until view.childCount) imageViews(view.getChildAt(i), into)
        return into
    }

    private fun shownImage(): ImageView? = imageViews(compose.activity.window.decorView).firstOrNull()

    private fun waitFor(what: String, done: () -> Boolean) {
        val end = System.currentTimeMillis() + 20_000
        while (!done()) {
            check(System.currentTimeMillis() < end) { "timed out waiting for $what: ${loads.size} loads, ${imageViews(compose.activity.window.decorView).map { it.drawable }}" }
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
            compose.waitForIdle()
        }
    }

    @Test
    fun aLongPlaceholderWithNoThumbnailIsDecodedInsideTheScreen() {
        val image = download("${TEST}1080x20000.png", 1080, 20_000, "png")
        var screen = 0 to 0
        compose.setContent {
            screen = LocalWindowInfo.current.containerSize.let { it.width to it.height }
            Thumbnail(image)
        }
        waitFor("the placeholder") { shownImage()?.drawable is BitmapDrawable }

        assertEquals(screenWidth to screenHeight, screen)
        val ask = loads.single()
        assertTrue("asked for ${ask.width} x ${ask.height}", ask.width <= screenWidth && ask.height <= screenHeight)
        assertEquals(DownsampleStrategy.CENTER_INSIDE, ask.downsample)
        val bitmap = (shownImage()!!.drawable as BitmapDrawable).bitmap
        assertTrue("${bitmap.width} x ${bitmap.height}", bitmap.width <= screenWidth && bitmap.height <= screenHeight)
        assertTrue("${bitmap.allocationByteCount} bytes", bitmap.allocationByteCount <= screenWidth * screenHeight * 4)
        // The picture whole is 86 MB.
        assertTrue(bitmap.allocationByteCount * 20 < 1080 * 20_000 * 4)
        assertEquals("still its proportions", 1080.0 / 20_000, bitmap.width.toDouble() / bitmap.height, 0.01)
    }

    @Test
    fun aThumbnailIsUsedWhereThereIsOne() {
        val thumb = download("${TEST}thumb.png", 400, 300, "png")
        download("${TEST}big.png", 3000, 3000, "png")
        val image = ContentImg("${TEST}big.png", 0, thumb.content)
        compose.setContent { Thumbnail(image) }
        waitFor("the placeholder") { shownImage()?.drawable is BitmapDrawable }

        val ask = loads.single()
        assertEquals("the thumbnail, not the picture", thumb.content, ask.model)
        assertEquals("its own size, which is under the screen's", 400 to 300, ask.width to ask.height)
    }

    @Test
    fun aSmallPlaceholderIsNotEnlarged() {
        val image = download("${TEST}small.png", 200, 100, "png")
        compose.setContent { Thumbnail(image) }
        waitFor("the placeholder") { shownImage()?.drawable is BitmapDrawable }

        val bitmap = (shownImage()!!.drawable as BitmapDrawable).bitmap
        assertEquals(200 to 100, bitmap.width to bitmap.height)
    }

    private fun shownGif(): GifDrawable = shownImage()!!.drawable as GifDrawable

    @Test
    fun aGifMoves() {
        val image = download("${TEST}moving.gif", 200, 100, "gif")
        compose.setContent { GifPicture(image.content, 200, 100) }
        waitFor("the gif") { shownImage()?.drawable != null }

        val gif = shownImage()!!.drawable
        assertTrue("an animation, not its first frame alone: $gif", gif is GifDrawable)
        assertEquals(2, (gif as GifDrawable).frameCount)
        assertTrue(gif.isRunning)
    }

    @Test
    fun aGifIsDecodedAtTheScreensSizeAtMost() {
        val image = download("${TEST}big.gif", 4000, 3000, "gif")
        compose.setContent { GifPicture(image.content, 4000, 3000) }
        waitFor("the gif") { shownImage()?.drawable is GifDrawable }

        val ask = loads.single()
        assertTrue("asked for ${ask.width} x ${ask.height}", ask.width <= screenWidth && ask.height <= screenHeight)
        val frame = shownGif().firstFrame
        assertTrue("${frame.width} x ${frame.height}", frame.width <= screenWidth && frame.height <= screenHeight)
        // 4000 x 3000 whole is 48 MB a frame.
        assertTrue("${frame.allocationByteCount} bytes", frame.allocationByteCount * 10 < 4000 * 3000 * 4)
    }

    @Test
    fun aTallGifIsBoundedToo() {
        val image = download("${TEST}tall.gif", 1080, 12_000, "gif")
        compose.setContent { GifPicture(image.content, 1080, 12_000) }
        waitFor("the gif") { shownImage()?.drawable is GifDrawable }

        val frame = shownGif().firstFrame
        assertTrue("${frame.width} x ${frame.height}", frame.height <= screenHeight && frame.width <= screenWidth)
        assertTrue("${frame.allocationByteCount} bytes", frame.allocationByteCount <= screenWidth * screenHeight * 4)
    }

    @Test
    fun aSmallGifIsNotEnlarged() {
        val image = download("${TEST}small.gif", 200, 100, "gif")
        compose.setContent { GifPicture(image.content, 200, 100) }
        waitFor("the gif") { shownImage()?.drawable is GifDrawable }

        assertEquals(200 to 100, loads.single().let { it.width to it.height })
        val frame = shownGif().firstFrame
        assertEquals(200 to 100, frame.width to frame.height)
    }

    @Test
    fun leavingThePageClearsTheRequests() {
        val gif = download("${TEST}leave.gif", 4000, 3000, "gif")
        val png = download("${TEST}leave.png", 1080, 20_000, "png")
        var page by mutableStateOf(true)
        compose.setContent {
            if (page) {
                GifPicture(gif.content, 4000, 3000)
                Thumbnail(png)
            }
        }
        waitFor("both") { imageViews(compose.activity.window.decorView).let { v -> v.size == 2 && v.all { it.drawable != null } } }
        val views = imageViews(compose.activity.window.decorView)

        compose.runOnIdle { page = false }
        compose.waitForIdle()
        assertTrue("both released, their drawables cleared", views.all { it.drawable == null })
        assertNull(shownImage())
    }

    @Test
    @Config(sdk = [24])
    fun closingTheViewerBeforeAndroid10DoesNotCrash() {
        // There the activity is marked destroyed before the pictures are released, and Glide refuses a destroyed one.
        val gif = download("${TEST}close.gif", 200, 100, "gif")
        val png = download("${TEST}close.png", 200, 100, "png")
        compose.setContent {
            GifPicture(gif.content, 200, 100)
            Thumbnail(png)
        }
        waitFor("both") { imageViews(compose.activity.window.decorView).let { v -> v.size == 2 && v.all { it.drawable != null } } }

        compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
        shadowOf(Looper.getMainLooper()).idle()
    }

    companion object {
        const val TEST = "test-picture:"
    }
}
