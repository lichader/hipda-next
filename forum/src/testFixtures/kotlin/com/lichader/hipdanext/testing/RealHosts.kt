package com.lichader.hipdanext.testing

import java.io.File
import java.net.InetAddress
import java.net.UnknownHostException
import java.net.spi.InetAddressResolver
import java.net.spi.InetAddressResolver.LookupPolicy
import java.net.spi.InetAddressResolverProvider
import java.util.stream.Stream

/**
 * Name resolution in the tests: this machine's names only. No test may reach the forum, its image server or any other
 * real host, so a real host's name is refused and recorded in [RealHosts]. Every look-up goes through it, whatever
 * makes it: OkHttp, Glide or `HttpURLConnection`. The JDK finds it as a service on the tests' class path.
 */
class LocalOnlyResolverProvider : InetAddressResolverProvider() {

    override fun get(configuration: Configuration): InetAddressResolver = LocalOnlyResolver(configuration.builtinResolver())

    override fun name() = "local only, for tests"
}

private class LocalOnlyResolver(private val builtin: InetAddressResolver) : InetAddressResolver {

    /** This machine's names for itself, which a test server's address can use. */
    private val local: Set<String> by lazy {
        val loopback = listOf(byteArrayOf(127, 0, 0, 1), ByteArray(15) + 1.toByte())
        setOf("localhost") + loopback.mapNotNull { runCatching { builtin.lookupByAddress(it) }.getOrNull()?.lowercase() }
    }

    override fun lookupByName(host: String, lookupPolicy: LookupPolicy): Stream<InetAddress> {
        val name = host.lowercase().trimEnd('.')
        // A name without a dot is a machine's, such as this one's own, which test servers look up.
        if (name in local || name.endsWith(".localhost") || '.' !in name) return builtin.lookupByName(host, lookupPolicy)
        if (!reserved(name)) RealHosts.record(host)
        throw UnknownHostException("$host: the tests may not reach real hosts")
    }

    override fun lookupByAddress(addr: ByteArray): String = builtin.lookupByAddress(addr)
}

/** Names that are never real hosts (RFC 2606), which tests use for addresses that must not load. */
private fun reserved(name: String): Boolean =
    listOf("invalid", "test", "example").any { name == it || name.endsWith(".$it") } ||
        listOf("example.com", "example.net", "example.org").any { name == it || name.endsWith(".$it") }

/**
 * The real hosts the tests asked for. A Robolectric test that asks for one fails at its end; any other, such as a
 * plain JVM test's or one asked for in the background after its test ended, fails the test task, which reads the file
 * the system property [LOG] names.
 */
object RealHosts {

    const val LOG = "hipda.realHostsLog"

    private val asked = mutableListOf<String>()

    @Synchronized
    fun record(host: String) {
        asked += host
        System.getProperty(LOG)?.let { File(it).apply { parentFile?.mkdirs() }.appendText(host + "\n") }
    }

    /** The real hosts asked for since the last call. */
    @Synchronized
    fun take(): List<String> = asked.toList().also { asked.clear() }
}
