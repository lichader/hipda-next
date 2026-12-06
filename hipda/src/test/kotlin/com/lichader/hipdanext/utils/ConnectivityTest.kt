package com.lichader.hipdanext.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkInfo
import android.telephony.TelephonyManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkInfo

/** What the app reads from the network: whether it is connected, over what, and how fast. */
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
        assertNull(Connectivity.getNetworkInfo(context))
        assertFalse(Connectivity.isConnected(context))
        assertFalse(Connectivity.isConnectedWifi(context))
        assertFalse(Connectivity.isConnectedMobile(context))
        assertFalse(Connectivity.isConnectedFast(context))
        assertEquals("-", Connectivity.getNetworkClass(context))
    }

    @Test
    fun wifiIsConnectedAndFast() {
        connect(ConnectivityManager.TYPE_WIFI)

        assertTrue(Connectivity.isConnected(context))
        assertTrue(Connectivity.isConnectedWifi(context))
        assertFalse(Connectivity.isConnectedMobile(context))
        assertTrue(Connectivity.isConnectedFast(context))
        assertEquals("WIFI", Connectivity.getNetworkClass(context))
    }

    @Test
    fun aMobileNetworkIsFastByItsSubtype() {
        connect(ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_LTE)

        assertTrue(Connectivity.isConnected(context))
        assertFalse(Connectivity.isConnectedWifi(context))
        assertTrue(Connectivity.isConnectedMobile(context))
        assertTrue(Connectivity.isConnectedFast(context))
        assertEquals("4G", Connectivity.getNetworkClass(context))

        connect(ConnectivityManager.TYPE_MOBILE, TelephonyManager.NETWORK_TYPE_EDGE)

        assertFalse(Connectivity.isConnectedFast(context))
        assertEquals("2G", Connectivity.getNetworkClass(context))
    }

    @Test
    fun aNetworkThatIsNotConnectedCountsAsNone() {
        connect(ConnectivityManager.TYPE_WIFI, connected = false)

        assertFalse(Connectivity.isConnected(context))
        assertFalse(Connectivity.isConnectedWifi(context))
        assertEquals("-", Connectivity.getNetworkClass(context))
    }

    @Test
    fun everyMobileSubtypeHasItsSpeedAndClass() {
        val fast = mapOf(
            TelephonyManager.NETWORK_TYPE_1xRTT to false, TelephonyManager.NETWORK_TYPE_CDMA to false,
            TelephonyManager.NETWORK_TYPE_EDGE to false, TelephonyManager.NETWORK_TYPE_EVDO_0 to true,
            TelephonyManager.NETWORK_TYPE_EVDO_A to true, TelephonyManager.NETWORK_TYPE_GPRS to false,
            TelephonyManager.NETWORK_TYPE_HSDPA to true, TelephonyManager.NETWORK_TYPE_HSPA to true,
            TelephonyManager.NETWORK_TYPE_HSUPA to true, TelephonyManager.NETWORK_TYPE_UMTS to true,
            TelephonyManager.NETWORK_TYPE_EHRPD to true, TelephonyManager.NETWORK_TYPE_EVDO_B to true,
            TelephonyManager.NETWORK_TYPE_HSPAP to true, TelephonyManager.NETWORK_TYPE_IDEN to false,
            TelephonyManager.NETWORK_TYPE_LTE to true, TelephonyManager.NETWORK_TYPE_UNKNOWN to false,
            99 to false,
        )
        for ((subType, expected) in fast) {
            assertEquals("subtype $subType", expected, Connectivity.isConnectionFast(ConnectivityManager.TYPE_MOBILE, subType))
        }
        assertTrue(Connectivity.isConnectionFast(ConnectivityManager.TYPE_WIFI, 0))
        assertFalse(Connectivity.isConnectionFast(ConnectivityManager.TYPE_ETHERNET, 0))

        val classes = mapOf(
            TelephonyManager.NETWORK_TYPE_GPRS to "2G", TelephonyManager.NETWORK_TYPE_IDEN to "2G",
            TelephonyManager.NETWORK_TYPE_UMTS to "3G", TelephonyManager.NETWORK_TYPE_HSPAP to "3G",
            TelephonyManager.NETWORK_TYPE_LTE to "4G", TelephonyManager.NETWORK_TYPE_UNKNOWN to "?",
        )
        for ((subType, expected) in classes) {
            connect(ConnectivityManager.TYPE_MOBILE, subType)
            assertEquals("subtype $subType", expected, Connectivity.getNetworkClass(context))
        }
        connect(ConnectivityManager.TYPE_ETHERNET)
        assertEquals("?", Connectivity.getNetworkClass(context))
    }
}
