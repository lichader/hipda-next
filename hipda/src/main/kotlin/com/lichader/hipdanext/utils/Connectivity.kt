package com.lichader.hipdanext.utils

import android.content.Context
import android.net.ConnectivityManager

/**
 * Check device's network connectivity
 *
 * @author emil http://stackoverflow.com/users/220710/emil
 */
@Suppress("DEPRECATION")
object Connectivity {

    /**
     * Check if there is any connectivity
     */
    @JvmStatic
    fun isConnected(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val info = cm.activeNetworkInfo
        return info != null && info.isConnected
    }
}
