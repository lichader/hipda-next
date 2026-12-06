package com.lichader.hipdanext.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.WorkerThread
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.lichader.hipdanext.R
import com.lichader.hipdanext.async.BackgroundTasks
import com.lichader.hipdanext.async.StickyEvents
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.bean.NotificationBean
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.lists.ListItem
import com.lichader.hipdanext.forum.lists.ListPage
import com.lichader.hipdanext.forum.lists.ListsApi
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.ui.HiApplication
import com.lichader.hipdanext.ui.IntentActivity
import com.lichader.hipdanext.utils.Constants
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.Utils
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.runBlocking
import org.jsoup.nodes.Document
import javax.inject.Inject
import javax.inject.Singleton

/**
 * parse and fetch notifications
 */
@Singleton
class NotiHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: HiSettingsHelper,
    private val lists: ListsApi,
) {

    val currentNotification = NotificationBean()

    @Volatile
    private var holdFetchUntil = 0L

    /** New threads or messages were found; the thread list shows them. */
    val newNotifications = StickyEvents<Unit>()

    fun fetchNotification(doc: Document?) = fetchNotification(doc, -1)

    /**
     * @param pageNoticeCount the notice count already read from a page's header by the site
     *                        adapter, with a null doc; -1 to read it from doc
     */
    private fun fetchNotification(doc: Document?, pageNoticeCount: Int) {
        var page = doc
        var smsCount = -1
        var threadCount = pageNoticeCount
        var smsItem: ListItem? = null

        try {
            //check new sms
            if ((page == null && pageNoticeCount < 0) || settings.isCheckSms) {
                settings.setLastCheckSmsTime(System.currentTimeMillis())

                val newMessages = newMessages()
                smsCount = newMessages.items.size
                smsItem = newMessages.items.singleOrNull()
                // The new-messages page's header counts the notices, as a page passed in would.
                page = null
                threadCount = newMessages.header.noticeCount
            }

            if (page != null) {
                threadCount = 0
                val prompts = arrayOf("prompt_threads", "prompt_systempm", "prompt_friend")
                for (prompt in prompts) {
                    val promptES = page.select("div.promptcontent a#$prompt")
                    if (promptES.size > 0) {
                        threadCount += Utils.parseInt(Utils.getMiddleString(promptES.first()!!.text(), "(", ")"))
                    }
                }
            }
        } catch (e: Exception) {
            Logger.e(e)
        }

        update(threadCount, smsCount, smsItem)
    }

    /**
     * For [NotiWorker]: reads the new-messages page, then shows or clears the notification,
     * all before returning, so the worker's result covers the whole check (TD-28).
     *
     * @throws ForumException if the page couldn't be read; the counts are left as they were
     */
    @WorkerThread
    @Throws(ForumException::class)
    fun checkNow(context: Context) {
        settings.setLastCheckSmsTime(System.currentTimeMillis())
        val newMessages = newMessages()
        update(newMessages.header.noticeCount, newMessages.items.size, newMessages.items.singleOrNull())
        showNotification(context, true)
    }

    /** The new-messages page, read from the worker thread this is called on. */
    @WorkerThread
    private fun newMessages(): ListPage = runBlocking { lists.newMessages() }

    /** Takes the counts that were read; -1 means not read. */
    private fun update(threadCount: Int, smsCount: Int, smsItem: ListItem?) {
        if (threadCount >= 0)
            currentNotification.threadCount = threadCount

        if (smsCount >= 0) {
            currentNotification.smsCount = smsCount
            if (smsCount == 1 && smsItem != null) {
                currentNotification.username = smsItem.author
                currentNotification.uid = smsItem.uid
                currentNotification.content = smsItem.title
            } else {
                currentNotification.username = ""
                currentNotification.uid = ""
                currentNotification.content = ""
            }
        }

        if (threadCount > 0 || smsCount > 0) {
            newNotifications.send(Unit)
        }
    }

    fun showNotification(context: Context) = showNotification(context, false)

    /** @param now post the notification on this thread before returning, instead of on another one */
    private fun showNotification(context: Context, now: Boolean) {
        if (!HiApplication.isAppVisible()) {
            if (currentNotification.hasNew()) {
                if (now) {
                    sendNotificationInBackground(
                        context,
                        currentNotification.threadCount,
                        currentNotification.smsCount,
                        currentNotification.username,
                        currentNotification.uid,
                        currentNotification.content,
                    )
                } else {
                    sendNotification(
                        context,
                        currentNotification.threadCount,
                        currentNotification.smsCount,
                        currentNotification.username,
                        currentNotification.uid,
                        currentNotification.content,
                    )
                }
                HiApplication.setNotified(true)

                //clean count to avoid notification button on start up
                currentNotification.smsCount = 0
                currentNotification.threadCount = 0
            } else {
                cancelNotification(context)
            }
        }
    }

    private fun cancelNotification(context: Context) {
        if (HiApplication.isNotified()) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(0)
            HiApplication.setNotified(false)
        }
    }

    /**
     * Reads the notification counts from a page the app has just loaded, and shows a
     * notification if the app is in the background. Runs on a new thread.
     */
    fun fetchNotificationAsync(context: Context, doc: Document?) {
        Thread {
            if (System.currentTimeMillis() > holdFetchUntil) {
                fetchNotification(doc)
                showNotification(context)
            }
        }.start()
    }

    /**
     * [fetchNotificationAsync] for a page the site adapter has parsed:
     * takes the header's notice count instead of the page.
     */
    fun fetchNotificationAsync(context: Context, pageNoticeCount: Int) {
        Thread {
            if (System.currentTimeMillis() > holdFetchUntil) {
                fetchNotification(null, pageNoticeCount)
                showNotification(context)
            }
        }.start()
    }

    /** Skips [fetchNotificationAsync] for the next ten seconds. */
    fun holdFetchNotify() {
        holdFetchUntil = System.currentTimeMillis() + HOLD_FETCH_MILLIS
    }

    fun sendNotification(context: Context, threadCount: Int, smsCount: Int, username: String?, uid: String?, smsContent: String?) {
        BackgroundTasks.EXECUTOR.execute {
            sendNotificationInBackground(context, threadCount, smsCount, username, uid, smsContent)
        }
    }

    private fun sendNotificationInBackground(
        context: Context,
        threadCount: Int,
        smsCount: Int,
        username: String?,
        uid: String?,
        smsContent: String?,
    ) {
        val intent = Intent(context, IntentActivity::class.java)
        intent.action = Constants.INTENT_NOTIFICATION
        intent.putExtra(Constants.EXTRA_SMS_COUNT, smsCount)
        intent.putExtra(Constants.EXTRA_THREAD_COUNT, threadCount)
        if (!username.isNullOrEmpty())
            intent.putExtra(Constants.EXTRA_USERNAME, username)
        if (HiUtils.isValidId(uid))
            intent.putExtra(Constants.EXTRA_UID, uid)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, 0, intent, flags)

        var title = "HiPDA论坛提醒"
        var content: String? = getContentText(threadCount, smsCount)
        var icon: Bitmap? = null

        if (smsCount == 1 && threadCount == 0) {
            title = "$username 的短消息"
            content = smsContent
            val avatarFile = GlideHelper.getAvatarFile(context, HiUtils.getAvatarUrlByUid(uid))
            if (avatarFile != null && avatarFile.exists()) {
                val options = BitmapFactory.Options()
                options.inPreferredConfig = Bitmap.Config.ARGB_8888
                icon = Utils.getCircleBitmap(BitmapFactory.decodeFile(avatarFile.path, options))
            }
        }

        if (icon == null)
            icon = BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)

        val color = ContextCompat.getColor(context, R.color.icon_blue)
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.ic_stat_hi)
            .setLargeIcon(icon)
            .setColor(color)
            .setLights(color, 1000, 3000)

        val sound = settings.getStringValue(HiSettingsHelper.PERF_NOTI_SOUND, "")
        if (!sound.isNullOrEmpty())
            builder.setSound(sound.toUri())
        @Suppress("DEPRECATION") // As before; from Android 8 the channel's importance decides.
        builder.setPriority(Notification.PRIORITY_HIGH)
            .setVibrate(LongArray(0))

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(0, builder.build())
    }

    fun initNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (notificationManager.getNotificationChannel(CHANNEL_ID) == null) {
                val color = ContextCompat.getColor(context, R.color.icon_blue)
                val notificationChannel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH)
                notificationChannel.enableLights(true)
                notificationChannel.lightColor = color
                notificationChannel.enableVibration(false)
                notificationChannel.setBypassDnd(false)
                notificationManager.createNotificationChannel(notificationChannel)
            }
        }
    }

    fun clearNotification() {
        currentNotification.clearSmsCount()
        currentNotification.clearThreadCount()
    }

    companion object {
        const val DEFAUL_SLIENT_BEGIN = "22:00"
        const val DEFAUL_SLIENT_END = "08:00"
        const val CHANNEL_ID = "HIPDA_NOTI"
        const val CHANNEL_NAME = "论坛通知"

        private const val HOLD_FETCH_MILLIS = 10 * 1000L

        private fun getContentText(threadCount: Int, smsCount: Int): String {
            val sb = StringBuilder()
            sb.append("您有 ")
            sb.append(if (smsCount > 0) "$smsCount 条新的短消息" else "")
            if (smsCount > 0 && threadCount > 0)
                sb.append("， ")
            sb.append(if (threadCount > 0) "$threadCount 条新的帖子通知" else "")
            return sb.toString()
        }
    }
}
