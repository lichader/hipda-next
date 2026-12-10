package com.lichader.hipdanext.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkInfo

/** What the app reads from the network: whether it is connected. */
@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION")
class ConnectivityTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    @Before
    fun noNetwork() {
        shadowOf(manager).setActiveNetworkInfo(null)
    }

    private fun connect(type: Int, subType: Int = 0, connected: Boolean = true) {
        val state = if (connected) NetworkInfo.State.CONNECTED else NetworkInfo.State.DISCONNECTED
        shadowOf(manager).setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, subType, true, state),
        )
    }

    @Test
    fun withoutANetworkNothingIsConnected() {
        assertFalse(Connectivity.isConnected(context))
    }

    @Test
    fun wifiAndMobileNetworksAreConnected() {
        connect(ConnectivityManager.TYPE_WIFI)
        assertTrue(Connectivity.isConnected(context))

        connect(ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_LTE)
        assertTrue(Connectivity.isConnected(context))
    }

    @Test
    fun aNetworkThatIsNotConnectedCountsAsNone() {
        connect(ConnectivityManager.TYPE_WIFI, connected = false)

        assertFalse(Connectivity.isConnected(context))
    }
}
