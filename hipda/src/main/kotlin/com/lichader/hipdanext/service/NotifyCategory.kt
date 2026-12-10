package com.lichader.hipdanext.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.preference.PreferenceManager
import android.provider.Settings
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.lichader.hipdanext.R
import com.lichader.hipdanext.bean.HiSettingsHelper

/**
 * The kinds of notification the app posts. From Android 8 each is a notification channel, which the user turns on
 * and off in the system's settings; before, an in-app switch saved under [pref].
 */
enum class NotifyCategory(val channelId: String, val title: String, val description: String?, val pref: String) {
    /** Keeps the id of the one channel the app had before ("论坛通知"), so the user's settings for it stay. */
    Messages("HIPDA_NOTI", "短消息", null, "PERF_NOTIFY_MESSAGES"),
    Threads("HIPDA_THREAD_NOTICES", "帖子提醒", "回复、引用我，收藏的帖子有新回复", "PERF_NOTIFY_THREADS"),
    Updates("update", "应用更新", null, "PERF_NOTIFY_UPDATES"),
    ;

    companion object {

        /** Whether the categories are the system's channels; before Android 8 they are the app's switches. */
        @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.O)
        val hasChannels: Boolean
            get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

        /**
         * Makes each category's channel, and names the existing ones as they are named now. 帖子提醒 was part of the
         * old channel, now 短消息: it starts as the user had left that one, on or off.
         */
        fun createChannels(context: Context) {
            if (!hasChannels) return
            val manager = context.getSystemService(NotificationManager::class.java)
            val color = ContextCompat.getColor(context, R.color.icon_blue)
            for (category in entries) {
                val existing = manager.getNotificationChannel(category.channelId)
                val importance = existing?.importance ?: when (category) {
                    Messages -> NotificationManager.IMPORTANCE_HIGH
                    Threads -> manager.getNotificationChannel(Messages.channelId)?.importance ?: NotificationManager.IMPORTANCE_HIGH
                    Updates -> NotificationManager.IMPORTANCE_DEFAULT
                }
                val channel = NotificationChannel(category.channelId, category.title, importance)
                channel.description = category.description
                if (category != Updates) {
                    channel.enableLights(true)
                    channel.lightColor = color
                    channel.enableVibration(false)
                    channel.setBypassDnd(false)
                }
                // For a channel that exists, only its name and description change.
                manager.createNotificationChannel(channel)
            }
        }

        /** Whether [category]'s notifications show: the app's notifications are on, and so is the category. */
        fun isOn(context: Context, category: NotifyCategory): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            if (!hasChannels) return prefs(context).getBoolean(category.pref, true)
            val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(category.channelId)
            return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
        }

        /** The in-app switch of [category], before Android 8. */
        fun setOn(context: Context, category: NotifyCategory, on: Boolean) = prefs(context).edit { putBoolean(category.pref, on) }

        /** Before Android 8, whether the app's own switch lets [category] post; from then the system decides. */
        fun allows(context: Context, category: NotifyCategory): Boolean =
            hasChannels || prefs(context).getBoolean(category.pref, true)

        /** The app's settings, where [HiSettingsHelper] keeps them. */
        @Suppress("DEPRECATION")
        private fun prefs(context: Context) = PreferenceManager.getDefaultSharedPreferences(context)

        /** The system's settings of [category]'s channel; from Android 8. */
        @RequiresApi(Build.VERSION_CODES.O)
        fun settingsIntent(context: Context, category: NotifyCategory): Intent =
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(Settings.EXTRA_CHANNEL_ID, category.channelId)
    }
}
