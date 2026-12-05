package com.lichader.hipdanext.ui

import android.content.Context
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.IntentCompat
import com.lichader.hipdanext.bean.ContentImg
import com.lichader.hipdanext.glide.ImageLoader
import com.lichader.hipdanext.ui.theme.HiPdaTheme
import com.lichader.hipdanext.ui.theme.TextScale
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The picture viewer, drawn in Compose by [ImageViewerScreen]: the pictures of a thread at [KEY_IMAGES], opening at
 * [KEY_IMAGE_INDEX]. Saving and sharing are the app's own helpers.
 */
@AndroidEntryPoint
class ImageViewerActivity : AppCompatActivity() {

    @Inject lateinit var imageLoader: ImageLoader

    /** Saves the picture at an address to the gallery; a test replaces it. */
    internal var save: (String) -> Unit = { url -> UIUtils.saveImage(this, contentView(), url, imageLoader) }

    /** Shares the picture at an address; a test replaces it. */
    internal var share: (String) -> Unit = { url -> UIUtils.shareImage(this, contentView(), url, imageLoader) }

    private fun contentView(): View = findViewById(android.R.id.content)

    // The app's 字体大小, in place of the system's when the user chose one.
    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(TextScale.wrap(this, newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        // Black bars with light icons: the pictures go behind them.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val images = IntentCompat.getParcelableArrayListExtra(intent, KEY_IMAGES, ContentImg::class.java).orEmpty()
        if (images.isEmpty()) {
            finish()
            return
        }
        val index = intent.getIntExtra(KEY_IMAGE_INDEX, 0).coerceIn(0, images.lastIndex)
        setContent {
            // Always on black, whatever the theme.
            HiPdaTheme(darkTheme = true) {
                ImageViewerScreen(images, index, { imageLoader.load(it, true) }, onClose = ::finish, onSave = { save(it) }, onShare = { share(it) })
            }
        }
    }

    override fun onDestroy() {
        Handler(Looper.getMainLooper()).post(Utils::cleanShareTempFiles)
        super.onDestroy()
    }

    companion object {
        const val KEY_IMAGES = "images"
        const val KEY_IMAGE_INDEX = "imageIndex"

        /** Where the picture was in the thread; no longer used, as the viewer does not animate from it, but callers still pass it. */
        const val KEY_ORI_IMAGE_RECT = "imageRect"
    }
}
