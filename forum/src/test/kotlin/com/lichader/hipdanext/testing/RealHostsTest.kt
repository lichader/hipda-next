package com.lichader.hipdanext.testing

import java.net.InetAddress
import java.net.UnknownHostException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The tests resolve this machine's names only, and record any real host they ask for. */
class RealHostsTest {

    private var log: String? = null

    // These real hosts are asked for on purpose, so they don't go into the test task's log.
    @Before
    fun setUp() {
        log = System.clearProperty(RealHosts.LOG)
        RealHosts.take()
    }

    @After
    fun tearDown() {
        log?.let { System.setProperty(RealHosts.LOG, it) }
    }

    @Test
    fun theForumAndItsImageServerAreRefusedAndRecorded() {
        for (host in listOf("www.4d4y.com", "img02.4d4y.com", "www.hi-pda.com")) {
            assertThrows(UnknownHostException::class.java) { InetAddress.getAllByName(host) }
        }
        assertEquals(listOf("www.4d4y.com", "img02.4d4y.com", "www.hi-pda.com"), RealHosts.take())
    }

    @Test
    fun thisMachineResolvesAndNamesThatAreNeverRealAreRefusedQuietly() {
        assertTrue(InetAddress.getAllByName("localhost").all { it.isLoopbackAddress })
        InetAddress.getLocalHost()
        assertThrows(UnknownHostException::class.java) { InetAddress.getAllByName("img.invalid") }
        assertThrows(UnknownHostException::class.java) { InetAddress.getAllByName("www.example.com") }
        assertEquals(emptyList<String>(), RealHosts.take())
    }
}
