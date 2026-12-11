package com.lichader.hipdanext.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import com.lichader.hipdanext.ui.theme.AppFont

/**
 * https://gist.github.com/Folyd/b9412bb6e2b06eb511f7
 */
object DownloadManagerResolver {

    private const val DOWNLOAD_MANAGER_PACKAGE_NAME = "com.android.providers.downloads"

    /**
     * Resolve whether the DownloadManager is enable in current devices.
     *
     * @return true if DownloadManager is enable,false otherwise.
     */
    fun resolve(context: Context): Boolean {
        val enable = try {
            resolveEnable(context)
        } catch (e: IllegalArgumentException) {
            // The system has no download manager at all, so there is nothing to turn on.
            Logger.e(e)
            return false
        }
        if (!enable) {
            val alertDialog = createDialog(context)
            alertDialog.show()
            alertDialog.window?.decorView?.let { AppFont.applyTo(it) }
        }
        return enable
    }

    /**
     * Resolve whether the DownloadManager is enable in current devices.
     *
     * @param context
     * @return true if DownloadManager is enable,false otherwise.
     * @throws IllegalArgumentException if the system has no download manager
     */
    private fun resolveEnable(context: Context): Boolean {
        val state = context.packageManager
            .getApplicationEnabledSetting(DOWNLOAD_MANAGER_PACKAGE_NAME)

        return !(state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED)
    }

    private fun createDialog(context: Context): AlertDialog {
        val builder = AlertDialog.Builder(context)
            .setTitle("启用下载")
            .setMessage("\n下载管理器已停用，如需下载文件，请启用\n")
            .setPositiveButton(context.resources.getString(android.R.string.ok)) { _, _ ->
                enableDownloadManager(context)
            }.setCancelable(false)
        return builder.create()
    }

    /**
     * Start activity to enable DownloadManager in Settings.
     */
    private fun enableDownloadManager(context: Context) {
        try {
            //Open the specific App Info page:
            val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            intent.data = "package:$DOWNLOAD_MANAGER_PACKAGE_NAME".toUri()
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Logger.e(e)
            //Open the generic Apps page:
            val intent = Intent(android.provider.Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
            context.startActivity(intent)
        }
    }
}
