package com.lichader.hipdanext.glide

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.TextUtils
import androidx.annotation.WorkerThread
import androidx.core.graphics.createBitmap
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.lichader.hipdanext.async.BackgroundTasks
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import com.mikepenz.google_material_typeface_library.GoogleMaterial
import com.mikepenz.iconics.IconicsDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object GlideHelper {

    private var AVATAR_CACHE_DIR: File? = null
        // Glide's own folder for it, which is there before Glide starts.
        get() = field ?: Glide.getPhotoCacheDir(HiApplication.getAppContext(), "avatar").also { field = it }

    private var DEFAULT_USER_ICON: Drawable? = null
    private var CURRENT_USER_ICON: Drawable? = null
    @JvmField
    var DEFAULT_AVATAR_FILE: File? = null

    internal const val AVATAR_CACHE_MILLS = 3L * 24 * 60 * 60 * 1000
    internal const val AVATAR_404_CACHE_MILLS = 24L * 60 * 60 * 1000

    @JvmStatic
    fun getAvatarFile(ctx: Context, avatarUrl: String?): File? {
        var f: File? = null
        try {
            f = Glide.with(ctx)
                .download(avatarUrl)
                .submit()
                .get()
        } catch (e: Exception) {
            Logger.e(e)
        }
        return f
    }

    @JvmStatic
    fun getAvatarFile(url: String): File? {
        if (url.contains(HiUtils.AvatarPath)) {
            val pathIndex = url.indexOf(HiUtils.AvatarPath)
            val markIndex = url.indexOf("?", pathIndex)
            val fn: String = if (markIndex > pathIndex) {
                url.substring(pathIndex + HiUtils.AvatarPath.length, markIndex)
            } else {
                url.substring(pathIndex + HiUtils.AvatarPath.length)
            }
            return File(AVATAR_CACHE_DIR, fn.replace("/", "_"))
        }
        return null
    }

    /** Deletes the avatar's cached file off the main thread, then makes the next load fetch it again. */
    suspend fun clearAvatarCache(url: String) {
        withContext(Dispatchers.IO) {
            val f = getAvatarFile(url)
            if (f != null && f.exists()) {
                f.delete()
            }
        }
        AvatarModel.markClearCache(url)
    }

    /** Deletes the downloaded avatars, and the default one, which is drawn again when next needed. */
    @JvmStatic
    @WorkerThread
    fun clearAvatarFiles() {
        AVATAR_CACHE_DIR?.listFiles()?.forEach { it.deleteRecursively() }
    }

    /** The default avatar's file, drawn now if it isn't there yet: Glide may need it before the start drew it, or after a clear. */
    @WorkerThread
    internal fun defaultAvatarFile(): File? {
        val file = DEFAULT_AVATAR_FILE ?: return null
        if (!file.exists()) writeDefaultFiles(file.parentFile)
        return file.takeIf { it.exists() }
    }

    @JvmStatic
    fun isOkToLoad(context: Context?): Boolean {
        val activity = UIUtils.findActivity(context)
        if (activity != null) {
            return !Utils.isDestroyed(activity)
        }
        return true
    }

    /**
     * Sets the default avatar, in a circle. Its file is written in the background if missing: compressing the image
     * on the main thread would hold up the screen.
     */
    @JvmStatic
    fun initDefaultFiles() {
        AVATAR_CACHE_DIR = Glide.getPhotoCacheDir(HiApplication.getAppContext(), "avatar")
        val dir = AVATAR_CACHE_DIR
        BackgroundTasks.EXECUTOR.execute { writeDefaultFiles(dir) }

        DEFAULT_USER_ICON = defaultAvatars()["circle"]
        DEFAULT_AVATAR_FILE = File(AVATAR_CACHE_DIR, "circle.png")
    }

    private fun defaultAvatars(): HashMap<String, Drawable> {
        val avatars = HashMap<String, Drawable>()
        avatars["circle"] = IconicsDrawable(HiApplication.getAppContext(), GoogleMaterial.Icon.gmd_account_circle).color(Color.LTGRAY).sizeDp(64)
        return avatars
    }

    // Draws its own copies of the avatars: drawing changes a drawable's bounds, and the screen may be drawing
    // DEFAULT_USER_ICON. Each file is renamed into place once whole, so a reader never gets part of one.
    @WorkerThread
    @JvmStatic
    @Synchronized
    private fun writeDefaultFiles(dir: File?) {
        val avatars = defaultAvatars()
        for ((key, drawable) in avatars) {
            val file = File(dir, "$key.png")
            if (file.exists())
                continue
            val part = File(dir, "$key.png.part")
            try {
                FileOutputStream(part).use { out ->
                    val b = drawableToBitmap(drawable)
                    b.compress(Bitmap.CompressFormat.PNG, 100, out)
                    b.recycle()
                }
            } catch (e: Exception) {
                Logger.e(e)
                continue
            }
            if (!part.renameTo(file))
                part.delete()
        }
    }

    private fun drawableToBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable) {
            return drawable.bitmap
        }

        val bitmap = createBitmap(drawable.intrinsicWidth, drawable.intrinsicHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)

        return bitmap
    }

    @JvmStatic
    fun getCurrentUserIcon(settings: HiSettingsHelper): Drawable? {
        if (CURRENT_USER_ICON == null)
            refreshUserIcon(HiApplication.getAppContext(), settings)
        return CURRENT_USER_ICON
    }

    @JvmStatic
    fun refreshUserIcon(context: Context, settings: HiSettingsHelper) {
        CURRENT_USER_ICON = null
        val avatarUrl = HiUtils.getAvatarUrlByUid(settings.uid)
        if (TextUtils.isEmpty(avatarUrl))
            return
        Glide.with(context)
            .asDrawable()
            .load(AvatarModel(avatarUrl))
            .diskCacheStrategy(DiskCacheStrategy.NONE)
            .circleCrop()
            .error(DEFAULT_USER_ICON)
            .into(object : CustomTarget<Drawable>() {
                override fun onResourceReady(resource: Drawable, transition: Transition<in Drawable>?) {
                    CURRENT_USER_ICON = resource
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                }
            })
    }
}
