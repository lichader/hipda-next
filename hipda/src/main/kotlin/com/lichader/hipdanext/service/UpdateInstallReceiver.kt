package com.lichader.hipdanext.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.IntentCompat
import com.lichader.hipdanext.utils.UIUtils

/**
 * Receives the outcome of an update install (docs/update-channels.md): opens Android's confirmation when the installer
 * asks for it, and says why an install failed. After a success Android has already replaced the app.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            else -> UIUtils.toast(failureMessage(status))
        }
    }

    companion object {
        /** Where the installer reports [sessionId]'s outcome. */
        fun statusReceiver(context: Context, sessionId: Int): IntentSender {
            // The installer adds the status to the intent, so it has to be mutable; it is explicit, so only this
            // receiver gets it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(context, UpdateInstallReceiver::class.java)
            return PendingIntent.getBroadcast(context, sessionId, intent, flags).intentSender
        }

        fun failureMessage(status: Int): String = when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> "已取消更新"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "存储空间不足，无法安装更新"
            PackageInstaller.STATUS_FAILURE_BLOCKED -> "系统不允许安装更新"
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "更新和已安装的应用不兼容，无法安装"
            else -> "更新没有安装成功，请稍后再试"
        }
    }
}
