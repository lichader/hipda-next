package com.lichader.hipdanext.utils

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Environment
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.cache.ImageContainer
import com.lichader.hipdanext.cache.ImageInfo
import com.lichader.hipdanext.di.SingletonEntryPoint
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowToast
import java.io.File

/** The screens' helpers: the in-app browser, messages, dialogs, permissions, sharing and saving images, the theme. */
@RunWith(AndroidJUnit4::class)
class UIUtilsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val controller: ActivityController<FragmentActivity> = Robolectric.buildActivity(FragmentActivity::class.java)
        .also { it.get().setTheme(R.style.Theme_HiPda_Compose) }
        .setup()
    private val activity get() = controller.get()
    private val view: View get() = activity.findViewById(android.R.id.content)

    @Before
    fun setUp() {
        // FileProvider caches the roots it resolved in a static map, which outlives Robolectric's per-test directories.
        (FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as MutableMap<*, *>).clear()
        // On a device public Pictures is under external storage; Robolectric lays them out separately.
        ShadowEnvironment.setExternalStorageDirectory(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).parentFile!!.toPath(),
        )
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        ImageContainer.clear()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** Shares [url] and waits until the copy, made off the main thread, is done, and what follows it on the screen. */
    private fun shareAndWait(url: String) {
        UIUtils.shareImage(activity, view, url, null)
        UIUtils.SAVE_EXECUTOR.submit {}.get()
        idle()
    }

    private fun views(root: View): List<View> =
        listOf(root) + if (root is ViewGroup) (0 until root.childCount).flatMap { views(root.getChildAt(it)) } else emptyList()

    private fun shownDialog(): AlertDialog = (ShadowDialog.getLatestDialog() as AlertDialog).also { assertTrue(it.isShowing) }

    private fun AlertDialog.texts() =
        listOf(findViewById<TextView>(R.id.tv_dialog_title)!!.text.toString(), findViewById<TextView>(R.id.tv_dialog_content)!!.text.toString())

    /** The message of the snackbar on the screen, and its action button. */
    private fun snackbar(): Pair<TextView, TextView> {
        idle()
        val all = views(activity.window.decorView)
        return all.single { it.id == com.google.android.material.R.id.snackbar_text } as TextView to
            all.single { it.id == com.google.android.material.R.id.snackbar_action } as TextView
    }

    @Test
    fun aPageOpensInACustomTabOverTheActivity() {
        UIUtils.openUrlInApp(activity, "https://example.invalid/a")

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(Uri.parse("https://example.invalid/a"), started.data)
        assertEquals(CustomTabsIntent.SHOW_PAGE_TITLE, started.getIntExtra(CustomTabsIntent.EXTRA_TITLE_VISIBILITY_STATE, -1))
        assertTrue(started.hasExtra(CustomTabsIntent.EXTRA_EXIT_ANIMATION_BUNDLE))
        assertEquals(0, started.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun withoutAnActivityThePageOpensInANewTask() {
        UIUtils.openUrlInApp(context, "https://example.invalid/b")

        val started = shadowOf(activity.application).nextStartedActivity
        assertEquals(Uri.parse("https://example.invalid/b"), started.data)
        assertFalse(started.hasExtra(CustomTabsIntent.EXTRA_EXIT_ANIMATION_BUNDLE))
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, started.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    @Test
    fun withoutABrowserTheUserIsTold() {
        shadowOf(activity.application).checkActivities(true)

        UIUtils.openUrlInApp(activity, "https://example.invalid/c")

        assertTrue(ShadowToast.getTextOfLatestToast(), ShadowToast.getTextOfLatestToast().startsWith("没有找到浏览器应用 : "))
    }

    @Test
    fun aToastIsShort() {
        UIUtils.toast("你好")

        assertEquals("你好", ShadowToast.getTextOfLatestToast())
        assertEquals(android.widget.Toast.LENGTH_SHORT, ShadowToast.getLatestToast().duration)
    }

    @Test
    fun anErrorSnackbarIsYellowAndOpensItsDetails() {
        UIUtils.errorSnack(view, "出错了", "细节")

        val (message, action) = snackbar()
        assertEquals("出错了", message.text.toString())
        assertEquals(ContextCompat.getColor(context, R.color.md_yellow_500), message.currentTextColor)
        assertEquals("详情", action.text.toString())

        action.performClick()
        idle()
        assertEquals(listOf("详细信息", "出错了\n细节"), shownDialog().texts())
    }

    @Test
    fun anErrorWithoutDetailsHasNoAction() {
        UIUtils.errorSnack(view, "出错了", "")

        val (message, action) = snackbar()
        assertEquals("出错了", message.text.toString())
        assertEquals(View.GONE, action.visibility)
    }

    @Test
    fun anErrorWithoutAViewIsNotShown() {
        UIUtils.errorSnack(null, "出错了", "细节")
        idle()

        assertTrue(views(activity.window.decorView).none { it.id == com.google.android.material.R.id.snackbar_text })
    }

    @Test
    fun aMessageDialogCanCopyItsText() {
        UIUtils.showMessageDialog(activity, "标题", "内容", true)

        val dialog = shownDialog()
        assertEquals(listOf("标题", "内容"), dialog.texts())
        assertEquals("关闭", dialog.getButton(AlertDialog.BUTTON_POSITIVE).text.toString())
        assertEquals("复制", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).text.toString())

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        idle()
        val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!
        assertEquals("COPY FROM HiPDA", clip.description.label.toString())
        assertEquals("内容", clip.getItemAt(0).text.toString())
        assertEquals("内容已复制", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aMessageDialogThatCannotCopyOnlyCloses() {
        UIUtils.showMessageDialog(activity, "标题", "内容", false)

        val dialog = shownDialog()
        assertEquals(View.VISIBLE, dialog.getButton(AlertDialog.BUTTON_POSITIVE).visibility)
        assertEquals(View.GONE, dialog.getButton(AlertDialog.BUTTON_NEUTRAL).visibility)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertFalse(dialog.isShowing)
    }

    @Test
    fun theMessageDialogsTextIsSpacedLikeAPost() {
        val dialog = UIUtils.getMessageDialogBuilder(activity, "标题", "内容").show()

        val content = dialog.findViewById<TextView>(R.id.tv_dialog_content)!!
        assertEquals(Math.round(content.textSize * 1.5f), content.lineHeight)
        assertEquals(listOf("标题", "内容"), dialog.texts())
    }

    @Test
    fun lineSpacingIsOneAndAHalfTimesTheTextSize() {
        val text = TextView(activity).apply { setTextSize(TypedValue.COMPLEX_UNIT_PX, 21f) }

        UIUtils.setLineSpacing(text)

        assertEquals(32, text.lineHeight)
    }

    @Test
    fun theReleaseNotesFollowWhereToReport() {
        UIUtils.showReleaseNotesDialog(activity)

        assertEquals(
            listOf(
                "更新记录",
                "问题和建议请在“设置-意见反馈”提交。\n崩溃日志在“设置-其它-应用错误日志”中。\n\n" +
                    Utils.readFromAssets(context, "release-notes.txt"),
            ),
            shownDialog().texts(),
        )
    }

    @Test
    fun fromAndroid10StorageNeedsNoPermission() {
        assertFalse(UIUtils.askForStoragePermission(activity))
        assertNull(ShadowToast.getTextOfLatestToast())
    }

    @Test
    @Config(sdk = [24])
    fun beforeAndroid10StorageAsksForThePermission() {
        assertTrue(UIUtils.askForStoragePermission(activity))

        assertEquals("需要授予 \"存储空间\" 权限", ShadowToast.getTextOfLatestToast())
        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(200, request.requestCode)
        assertEquals(listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), request.requestedPermissions.toList())
    }

    @Test
    @Config(sdk = [24])
    fun withoutAnActivityThePermissionIsOnlyAskedAbout() {
        assertTrue(UIUtils.askForStoragePermission(context))

        assertEquals("需要授予 \"存储空间\" 权限", ShadowToast.getTextOfLatestToast())
    }

    @Test
    @Config(sdk = [24])
    fun withThePermissionStorageIsUsedAtOnce() {
        shadowOf(activity.application).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)

        assertFalse(UIUtils.askForStoragePermission(activity))
        assertNull(shadowOf(activity).lastRequestedPermission)
    }

    /** A downloaded image at a new address, of [mime]. */
    private fun readyImage(mime: String, bytes: ByteArray): String {
        val source = folder.newFile().apply { writeBytes(bytes) }
        val url = "https://img.invalid/${source.name}"
        ImageContainer.getImageInfo(url).apply {
            setPath(source.absolutePath)
            setMime(mime)
            setStatus(ImageInfo.SUCCESS)
        }
        return url
    }

    private fun checkSharedImage(started: Intent, bytes: ByteArray) {
        assertEquals(Intent.ACTION_CHOOSER, started.action)
        assertEquals("分享图片", started.getCharSequenceExtra(Intent.EXTRA_TITLE).toString())
        @Suppress("DEPRECATION")
        val send = started.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("image/png", send.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        @Suppress("DEPRECATION")
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertEquals(BuildConfig.APPLICATION_ID + ".provider", uri.authority)
        val copy = File(Utils.getShareDir(), uri.lastPathSegment!!)
        assertTrue(copy.name, copy.name.matches(Regex("Hi_Share__\\d{6}_\\d{6}\\.png")))
        assertTrue(bytes.contentEquals(copy.readBytes()))
    }

    @Test
    fun aDownloadedImageIsSharedAsACopyThroughTheFileProvider() {
        val bytes = byteArrayOf(1, 2, 3, 4)
        shareAndWait(readyImage("image/png", bytes))

        checkSharedImage(shadowOf(activity).nextStartedActivity, bytes)
    }

    @Test
    @Config(sdk = [24])
    fun onAndroid7AnImageIsSharedTheSameWay() {
        val bytes = byteArrayOf(5, 6, 7)
        shareAndWait(readyImage("image/png", bytes))

        checkSharedImage(shadowOf(activity).nextStartedActivity, bytes)
    }

    @Test
    fun aFailedShareShowsTheError() {
        val url = readyImage("image/png", byteArrayOf(1))
        // A file where the share directory should be: the copy cannot be written.
        val share = File(context.externalCacheDir, "share")
        share.deleteRecursively()
        share.writeText("")

        shareAndWait(url)

        assertNull(shadowOf(activity).nextStartedActivity)
        share.delete()
        val (message, action) = snackbar()
        assertEquals("分享时发生错误", message.text.toString())
        assertEquals("详情", action.text.toString())
    }

    @Test
    fun aCopyDoneAfterTheScreenClosedSharesNothing() {
        val url = readyImage("image/png", byteArrayOf(1))
        UIUtils.shareImage(activity, view, url, null)
        activity.finish()
        UIUtils.SAVE_EXECUTOR.submit {}.get()
        idle()

        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun nothingIsSharedWithoutAScreen() {
        val url = readyImage("image/png", byteArrayOf(1))

        UIUtils.shareImage(null, view, url, null)
        UIUtils.shareImage(activity, null, url, null)
        UIUtils.SAVE_EXECUTOR.submit {}.get()
        idle()

        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    @Config(sdk = [24])
    fun beforeAndroid10AnImageIsSavedToPicturesAndCanBeViewed() {
        shadowOf(activity.application).grantPermissions(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val bytes = byteArrayOf(9, 8, 7, 6, 5)

        UIUtils.saveImage(activity, view, readyImage("image/png", bytes), null)
        UIUtils.SAVE_EXECUTOR.submit {}.get()

        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "HiPDA")
        val saved = dir.listFiles()!!.single()
        assertTrue(saved.name, saved.name.matches(Regex("Hi_IMG_\\d{6}_\\d{6}\\.png")))
        assertTrue(bytes.contentEquals(saved.readBytes()))

        val (message, action) = snackbar()
        assertEquals("文件已保存至 Pictures/HiPDA 目录", message.text.toString())
        assertEquals(Color.WHITE, message.currentTextColor)
        assertEquals("查看", action.text.toString())
        action.performClick()
        val opened = shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, opened.action)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, opened.flags)
        assertEquals("image/png", opened.type)
        assertEquals("content", opened.data!!.scheme)
        assertEquals(BuildConfig.APPLICATION_ID + ".provider", opened.data!!.authority)
        assertEquals(saved.name, opened.data!!.lastPathSegment)
    }

    @Test
    @Config(sdk = [24])
    fun beforeAndroid10NothingIsSavedWithoutThePermission() {
        UIUtils.saveImage(activity, view, readyImage("image/png", byteArrayOf(1)), null)
        UIUtils.SAVE_EXECUTOR.submit {}.get()

        assertEquals("需要授予 \"存储空间\" 权限", ShadowToast.getTextOfLatestToast())
        assertFalse(File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "HiPDA").exists())
    }

    @Test
    fun theThemeSettingSetsTheNightMode() {
        val settings = SingletonEntryPoint.get().settings()
        for ((theme, mode) in listOf(
            HiSettingsHelper.THEME_MODE_LIGHT to AppCompatDelegate.MODE_NIGHT_NO,
            HiSettingsHelper.THEME_MODE_DARK to AppCompatDelegate.MODE_NIGHT_YES,
            HiSettingsHelper.THEME_MODE_AUTO to AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM,
            "other" to AppCompatDelegate.MODE_NIGHT_YES,
        )) {
            settings.theme = theme
            UIUtils.setLightDarkThemeMode(settings)
            assertEquals(theme, mode, AppCompatDelegate.getDefaultNightMode())
        }
    }

    @Test
    fun theActivityBehindAContextIsFound() {
        assertEquals(activity, UIUtils.findActivity(android.content.ContextWrapper(activity)))
        assertNull(UIUtils.findActivity(context))
        assertNull(UIUtils.findActivity(null))
        assertTrue(UIUtils.findActivity(activity) is Activity)
    }
}
