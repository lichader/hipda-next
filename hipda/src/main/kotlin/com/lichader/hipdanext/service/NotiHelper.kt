package com.lichader.hipdanext.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    /** The counts last read; changed only here, under [lock], and read by the screens. */
    val currentNotification = NotificationBean()

    private val lock = Any()

    /** Each clearing of the counts, so that counts read before it don't come back after it; guarded by [lock]. */
    private var clears = 0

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
        val started = startRead()
        var page = doc
        var smsCount = -1
        var threadCount = pageNoticeCount
        var smsItem: ListItem? = null

        try {
            //check new sms
            if ((page == null && pageNoticeCount < 0) || settings.isCheckSms) {
                settings.lastCheckSmsTime = System.currentTimeMillis()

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

        update(started, threadCount, smsCount, smsItem)
    }

    /** What a read of the counts started under: the account, and the clears so far. */
    private class Read(val username: String, val clears: Int)

    private fun startRead() = synchronized(lock) { Read(settings.username, clears) }

    /**
     * For [NotiWorker]: reads the new-messages page, then shows or clears the notification,
     * all before returning, so the worker's result covers the whole check (TD-28).
     *
     * @throws ForumException if the page couldn't be read; the counts are left as they were
     */
    @WorkerThread
    @Throws(ForumException::class)
    fun checkNow(context: Context) {
        val started = startRead()
        settings.lastCheckSmsTime = System.currentTimeMillis()
        val newMessages = newMessages()
        update(started, newMessages.header.noticeCount, newMessages.items.size, newMessages.items.singleOrNull())
        showNotification(context, true)
    }

    /** The new-messages page, read from the worker thread this is called on. */
    @WorkerThread
    private fun newMessages(): ListPage = runBlocking { lists.newMessages() }

    /**
     * Takes the counts that were read since [started]; -1 means not read. Nothing is taken if the account changed or
     * the counts were cleared meanwhile: they are another account's, or older than the clearing.
     */
    private fun update(started: Read, threadCount: Int, smsCount: Int, smsItem: ListItem?) {
        synchronized(lock) {
            if (started.clears != clears || started.username != settings.username) return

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
        }

        if (threadCount > 0 || smsCount > 0) {
            newNotifications.send(Unit)
        }
    }

    fun showNotification(context: Context) = showNotification(context, false)

    /** @param now post the notification on this thread before returning, instead of on another one */
    private fun showNotification(context: Context, now: Boolean) {
        if (!HiApplication.isAppVisible()) {
            // Taken and cleared at once, so counts read meanwhile are neither lost nor shown twice.
            val noti = synchronized(lock) {
                if (!currentNotification.hasNew()) return@synchronized null
                NotificationBean().apply {
                    threadCount = currentNotification.threadCount
                    smsCount = currentNotification.smsCount
                    username = currentNotification.username
                    uid = currentNotification.uid
                    content = currentNotification.content
                    //clean count to avoid notification button on start up
                    currentNotification.smsCount = 0
                    currentNotification.threadCount = 0
                }
            }
            if (noti != null) {
                if (now) {
                    sendNotificationInBackground(context, noti.threadCount, noti.smsCount, noti.username, noti.uid, noti.content)
                } else {
                    sendNotification(context, noti.threadCount, noti.smsCount, noti.username, noti.uid, noti.content)
                }
                HiApplication.setNotified(true)
            } else {
                cancelNotification(context)
            }
        }
    }

    private fun cancelNotification(context: Context) {
        if (HiApplication.isNotified()) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.cancel(MESSAGES_ID)
            notificationManager.cancel(THREADS_ID)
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

    /** Posts 短消息 and 帖子提醒 each as its own notification, in its own category, as there are new ones of each. */
    private fun sendNotificationInBackground(
        context: Context,
        threadCount: Int,
        smsCount: Int,
        username: String?,
        uid: String?,
        smsContent: String?,
    ) {
        if (smsCount > 0 && NotifyCategory.allows(context, NotifyCategory.Messages)) {
            var title = "HiPDA论坛提醒"
            var content: String? = "您有 $smsCount 条新的短消息"
            var icon: Bitmap? = null
            if (smsCount == 1) {
                title = "$username 的短消息"
                content = smsContent
                val avatarFile = GlideHelper.getAvatarFile(context, HiUtils.getAvatarUrlByUid(uid))
                if (avatarFile != null && avatarFile.exists()) {
                    val options = BitmapFactory.Options()
                    options.inPreferredConfig = Bitmap.Config.ARGB_8888
                    // A file that can't be decoded leaves the app's icon.
                    icon = BitmapFactory.decodeFile(avatarFile.path, options)?.let(Utils::getCircleBitmap)
                }
            }
            val intent = notificationIntent(context, smsCount, 0)
            if (!username.isNullOrEmpty())
                intent.putExtra(Constants.EXTRA_USERNAME, username)
            if (HiUtils.isValidId(uid))
                intent.putExtra(Constants.EXTRA_UID, uid)
            post(context, NotifyCategory.Messages, MESSAGES_ID, intent, title, content, icon)
        }
        if (threadCount > 0 && NotifyCategory.allows(context, NotifyCategory.Threads)) {
            post(
                context, NotifyCategory.Threads, THREADS_ID, notificationIntent(context, 0, threadCount),
                "HiPDA论坛提醒", "您有 $threadCount 条新的帖子通知", null,
            )
        }
    }

    private fun notificationIntent(context: Context, smsCount: Int, threadCount: Int): Intent {
        val intent = Intent(context, IntentActivity::class.java)
        intent.action = Constants.INTENT_NOTIFICATION
        intent.putExtra(Constants.EXTRA_SMS_COUNT, smsCount)
        intent.putExtra(Constants.EXTRA_THREAD_COUNT, threadCount)
        return intent
    }

    /** Posts notification [id] in [category]; a tap opens [intent]. */
    private fun post(context: Context, category: NotifyCategory, id: Int, intent: Intent, title: String, content: String?, largeIcon: Bitmap?) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        // Each notification its own request code, so one's extras don't replace the other's.
        val pendingIntent = PendingIntent.getActivity(context, id, intent, flags)
        val icon = largeIcon ?: BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)

        val color = ContextCompat.getColor(context, R.color.icon_blue)
        val builder = NotificationCompat.Builder(context, category.channelId)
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
        notificationManager.notify(id, builder.build())
    }

    fun initNotificationChannel() = NotifyCategory.createChannels(context)

    fun clearNotification() {
        synchronized(lock) {
            clears++
            currentNotification.clearSmsCount()
            currentNotification.clearThreadCount()
        }
    }

    /** The messages were read: no new ones, until a later read of the counts. */
    fun clearSmsCount() {
        synchronized(lock) {
            clears++
            currentNotification.clearSmsCount()
        }
    }

    /** The notices were read: no new ones, until a later read of the counts. */
    fun clearThreadCount() {
        synchronized(lock) {
            clears++
            currentNotification.clearThreadCount()
        }
    }

    companion object {
        const val DEFAUL_SLIENT_BEGIN = "22:00"
        const val DEFAUL_SLIENT_END = "08:00"
        /** The notifications of new messages and of new notices; the update notification is 2. */
        private const val MESSAGES_ID = 0
        private const val THREADS_ID = 1

        private const val HOLD_FETCH_MILLIS = 10 * 1000L
    }
}
