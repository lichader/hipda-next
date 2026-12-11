package com.lichader.hipdanext.utils

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.core.util.Consumer
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.FragmentActivity
import com.google.android.material.snackbar.Snackbar
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.glide.ImageLoader
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.theme.AppFont
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

object UIUtils {

    private const val PERMISSIONS_REQUEST_CODE_STORAGE = 200

    /**
     * Opens a web page in a Custom Tab, so it shows inside the app instead of
     * switching to the browser app. Without a browser that supports Custom Tabs,
     * the default browser opens it as usual.
     */
    @JvmStatic
    fun openUrlInApp(context: Context, url: String) {
        try {
            val builder = CustomTabsIntent.Builder()
            builder.setShowTitle(true)
            if (context is Activity) {
                builder.setStartAnimations(context, R.anim.slide_in_right, 0)
                builder.setExitAnimations(context, 0, R.anim.slide_out_right)
            }
            val customTabsIntent = builder.build()
            if (context !is Activity) {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            customTabsIntent.launchUrl(context, url.toUri())
        } catch (e: Exception) {
            toast("没有找到浏览器应用 : " + e.message)
        }
    }

    private const val IMAGES_DIR = "HiPDA"

    @JvmStatic
    fun errorSnack(view: View?, message: CharSequence, detail: CharSequence?) {
        if (view != null) {
            makeSnack(
                view, message, detail, Snackbar.LENGTH_LONG,
                ContextCompat.getColor(HiApplication.getAppContext(), R.color.md_yellow_500),
            )
                .show()
        }
    }

    private fun makeSnack(view: View, message: CharSequence, detail: CharSequence?, length: Int, textColor: Int): Snackbar {
        val snackbar = Snackbar.make(view, message, length)
        setSnackbarMessageTextColor(snackbar, textColor)
        AppFont.applyTo(snackbar.view)

        if (!TextUtils.isEmpty(detail)) {
            snackbar.setAction("详情") {
                showMessageDialog(
                    view.context,
                    "详细信息",
                    "$message\n$detail", true,
                )
                snackbar.dismiss()
            }
        }
        return snackbar
    }

    @JvmStatic
    fun makeSnackbar(view: View, sequence: CharSequence, duration: Int, textColor: Int): Snackbar {
        val snackbar = Snackbar.make(view, sequence, duration)
        setSnackbarMessageTextColor(snackbar, textColor)
        AppFont.applyTo(snackbar.view)
        return snackbar
    }

    @JvmStatic
    fun setSnackbarMessageTextColor(snackbar: Snackbar, color: Int) {
        val view = snackbar.view
        view.findViewById<TextView>(R.id.snackbar_text).setTextColor(color)
    }

    @JvmStatic
    fun getMessageDialogBuilder(context: Context, message: String?, detail: String?): AlertDialog.Builder {
        val inflater = context.getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        val viewlayout = inflater.inflate(R.layout.item_simple_dialog, null)

        val builder = AlertDialog.Builder(context)

        val tvTitle = viewlayout.findViewById<TextView>(R.id.tv_dialog_title)
        tvTitle.text = message

        val textView = viewlayout.findViewById<TextView>(R.id.tv_dialog_content)
        textView.text = detail
        setLineSpacing(textView)

        builder.setView(viewlayout)
        return builder
    }

    @JvmStatic
    fun showMessageDialog(context: Context, message: String?, detail: String?, copyable: Boolean) {
        val builder = getMessageDialogBuilder(context, message, detail)
        builder.setPositiveButton(context.resources.getString(R.string.action_close), null)
        if (copyable) {
            builder.setNeutralButton(context.resources.getString(R.string.action_copy)) { _, _ ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = ClipData.newPlainText("COPY FROM HiPDA", detail)
                clipboard.setPrimaryClip(clip)
                toast("内容已复制")
            }
        }
        val dialog = builder.create()
        dialog.show()
        // Its buttons are there once it shows.
        dialog.window?.decorView?.let { AppFont.applyTo(it) }
    }

    @JvmStatic
    fun showReleaseNotesDialog(activity: Activity) {
        var releaseNotes: String?
        try {
            releaseNotes = Utils.readFromAssets(activity, "release-notes.txt")
        } catch (e: Exception) {
            releaseNotes = e.message
        }

        val info = "问题和建议请在“设置-意见反馈”提交。\n崩溃日志在“设置-其它-应用错误日志”中。\n\n"

        showMessageDialog(activity, "更新记录", info + releaseNotes, false)
    }

    /**
     * The Activity behind a context, unwrapping [ContextWrapper]s such as the one
     * Hilt gives `@AndroidEntryPoint` fragments and their views; null if none.
     */
    @JvmStatic
    fun findActivity(context: Context?): Activity? {
        var c = context
        while (c is ContextWrapper) {
            if (c is Activity)
                return c
            c = c.baseContext
        }
        return null
    }

    @JvmStatic
    fun askForStoragePermission(ctx: Context): Boolean {
        // Scoped storage (API 29+): MediaStore and DownloadManager writes need no permission,
        // and WRITE_EXTERNAL_STORAGE is not requested there (maxSdkVersion 28).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            return false
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            toast("需要授予 \"存储空间\" 权限")
            val activity = findActivity(ctx)
            if (activity != null)
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    PERMISSIONS_REQUEST_CODE_STORAGE,
                )
            return true
        }
        return false
    }

    /** Lines one and a half times the text size apart, as post text has; set the text size first. */
    @JvmStatic
    fun setLineSpacing(textView: TextView) {
        TextViewCompat.setLineHeight(textView, Math.round(textView.textSize * 1.5f))
    }

    @JvmStatic
    fun shareImage(activity: FragmentActivity?, view: View?, url: String, imageLoader: ImageLoader?) {
        if (activity == null || view == null)
            return

        val imageInfo = ImageContainer.getImageInfo(url)
        if (!imageInfo.isSuccess) {
            imageLoader!!.downloadWithProgress(activity, url, Consumer { error ->
                if (imageInfo.isSuccess)
                    shareImage(activity, view, imageInfo)
                else
                    errorSnack(view, "分享时发生错误", if (error != null) error.message else "")
            })
        } else {
            shareImage(activity, view, imageInfo)
        }
    }

    // The copy is made off the main thread; the chooser opens only if the screen is still there.
    private fun shareImage(activity: Activity, view: View, imageInfo: ImageInfo) {
        SAVE_EXECUTOR.execute {
            try {
                val filename = Utils.getImageFileName(Constants.FILE_SHARE_PREFIX, imageInfo.mime!!)
                val destFile = File(Utils.getShareDir(), filename)
                Utils.copy(File(imageInfo.path), destFile)

                val uri = FileProvider.getUriForFile(
                    activity,
                    BuildConfig.APPLICATION_ID + ".provider",
                    destFile,
                )

                val shareIntent = Intent(Intent.ACTION_SEND)
                shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                shareIntent.type = imageInfo.mime
                shareIntent.putExtra(Intent.EXTRA_STREAM, uri)
                view.post {
                    if (activity.isGone()) return@post
                    try {
                        activity.startActivity(Intent.createChooser(shareIntent, "分享图片"))
                    } catch (e: Exception) {
                        Logger.e(e)
                        errorSnack(view, "分享时发生错误", e.message)
                    }
                }
            } catch (e: Exception) {
                Logger.e(e)
                view.post { if (!activity.isGone()) errorSnack(view, "分享时发生错误", e.message) }
            }
        }
    }

    /** The screen is closing or closed: what was started for it no longer shows. */
    private fun Activity.isGone() = isFinishing || isDestroyed

    @JvmStatic
    fun saveImage(activity: FragmentActivity?, view: View?, url: String, imageLoader: ImageLoader?) {
        if (activity == null || view == null)
            return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            askForStoragePermission(activity)
        )
            return

        val imageInfo = ImageContainer.getImageInfo(url)
        if (!imageInfo.isSuccess) {
            imageLoader!!.downloadWithProgress(activity, url, Consumer { error ->
                if (imageInfo.isSuccess) {
                    saveImage(activity, view, imageInfo)
                } else {
                    errorSnack(view, "保存时发生错误", if (error != null) error.message else "")
                }
            })
        } else {
            saveImage(activity, view, imageInfo)
        }
    }

    // Saves and shares copy files, so they run here, one at a time, instead of on the main thread (TD-38).
    @JvmField
    internal val SAVE_EXECUTOR: ExecutorService = Executors.newSingleThreadExecutor()

    private fun saveImage(activity: Activity, view: View, imageInfo: ImageInfo) {
        SAVE_EXECUTOR.execute {
            try {
                val destUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                    saveImageQ(activity, imageInfo)
                else
                    saveImageToPictures(activity, imageInfo)
                view.post { if (!activity.isGone()) snackViewSaveImage(activity, view, destUri, imageInfo.mime) }
            } catch (e: Exception) {
                Logger.e(e)
                view.post { if (!activity.isGone()) errorSnack(view, "保存文件时发生错误", e.message) }
            }
        }
    }

    /** Before scoped storage: copies the image into Pictures and has the media scanner add it. */
    @Throws(IOException::class)
    private fun saveImageToPictures(activity: Activity, imageInfo: ImageInfo): Uri {
        val filename = Utils.getImageFileName("Hi_IMG", imageInfo.mime!!)

        val imagesDir = getImagesDir()
        val destFile = File(imagesDir, filename)
        Utils.copy(File(imageInfo.path), destFile)
        MediaScannerConnection.scanFile(activity, arrayOf(destFile.path), null, null)

        return FileProvider.getUriForFile(activity, BuildConfig.APPLICATION_ID + ".provider", destFile)
    }

    /**
     * Adds the image to MediaStore as pending, copies its bytes, then publishes it; a failed save
     * removes its row, so galleries never see a partial image.
     */
    @RequiresApi(api = Build.VERSION_CODES.Q)
    @Throws(IOException::class)
    private fun saveImageQ(activity: Activity, imageInfo: ImageInfo): Uri {
        val resolver = activity.contentResolver
        var destUri: Uri? = null
        try {
            val filename = Utils.getImageFileName("Hi_IMG", imageInfo.mime!!)
            val contentValues = ContentValues()
            contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, filename)
            contentValues.put(MediaStore.MediaColumns.MIME_TYPE, imageInfo.mime)
            contentValues.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + IMAGES_DIR)
            contentValues.put(MediaStore.MediaColumns.IS_PENDING, 1)
            destUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues)
            if (destUri == null)
                throw IOException("无法创建图片文件")

            FileInputStream(imageInfo.path).use { fis ->
                resolver.openOutputStream(destUri).use { fos ->
                    if (fos == null)
                        throw IOException("无法写入图片文件")
                    val buf = ByteArray(8192)
                    var len: Int
                    while (fis.read(buf).also { len = it } != -1) {
                        fos.write(buf, 0, len)
                    }
                }
            }

            val published = ContentValues()
            published.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(destUri, published, null, null)
            return destUri
        } catch (e: Exception) {
            // Only IOException and RuntimeException can reach here, as in Java's multi-catch.
            if (destUri != null) {
                try {
                    resolver.delete(destUri, null, null)
                } catch (ignored: Exception) {
                }
            }
            throw e
        }
    }

    private fun snackViewSaveImage(activity: Activity, view: View, destUri: Uri, mime: String?) {
        val snackbar = makeSnackbar(
            view, "文件已保存至 Pictures/$IMAGES_DIR 目录",
            Snackbar.LENGTH_LONG, Color.WHITE,
        )

        snackbar.setAction("查看") { clicked ->
            try {
                val intent = Intent()
                intent.action = Intent.ACTION_VIEW
                intent.flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                intent.setDataAndType(destUri, mime)
                activity.startActivity(intent)
            } catch (e: Exception) {
                errorSnack(clicked, "打开文件发生错误", e.message)
            }
        }
        snackbar.show()
    }

    @Throws(IOException::class)
    private fun getImagesDir(): File {
        @Suppress("DEPRECATION")
        val imagesDir =
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).toString() +
                "/" + IMAGES_DIR
        val destDir = File(imagesDir)
        if (destDir.isFile)
            destDir.delete()
        if (!destDir.exists()) {
            if (!destDir.mkdirs())
                throw IOException("不能创建目录 $imagesDir")
        }
        return destDir
    }

    @JvmStatic
    fun toast(text: String?) {
        Toast.makeText(HiApplication.getAppContext(), text, Toast.LENGTH_SHORT).show()
    }

    @JvmStatic
    fun setLightDarkThemeMode(settings: HiSettingsHelper) {
        if (HiSettingsHelper.THEME_MODE_AUTO == settings.theme) {
            AppCompatDelegate.setDefaultNightMode(
                AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            )
        } else if (HiSettingsHelper.THEME_MODE_LIGHT == settings.theme) {
            AppCompatDelegate.setDefaultNightMode(
                AppCompatDelegate.MODE_NIGHT_NO,
            )
        } else {
            AppCompatDelegate.setDefaultNightMode(
                AppCompatDelegate.MODE_NIGHT_YES,
            )
        }
    }

}

/** The activity this context is of, through the [ContextWrapper]s around it, such as those of Compose and Hilt. */
fun Context.requireActivity(): Activity = checkNotNull(UIUtils.findActivity(this)) { "Not in an activity: $this" }

/** Hides the activity's soft keyboard, and takes the focus from the view that had it. */
fun Activity.hideKeyboard() {
    val focused = currentFocus ?: window.decorView
    getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(focused.windowToken, 0)
    focused.clearFocus()
}
