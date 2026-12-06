package com.lichader.hipdanext.okhttp

import com.lichader.hipdanext.utils.Logger
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.util.Locale

/**
 * log interceptor for okhttp
 */
class LoggingInterceptor : Interceptor {
    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()

        val t1 = System.nanoTime()
        Logger.v(String.format(Locale.ROOT, "Sending request %s on %s%n%s",
            request.url, chain.connection(), describe(request.headers)))

        val response = chain.proceed(request)

        val t2 = System.nanoTime()
        Logger.v(String.format(Locale.ROOT, "Received response for %s in %.1fms%ncode: %s%n%s",
            response.request.url, (t2 - t1) / 1e6, response.code, describe(response.headers)))

        return response
    }

    companion object {
        /** The headers as log lines, with the values that log in, such as cookies, left out (TD-05). */
        internal fun describe(headers: Headers): String {
            val sb = StringBuilder()
            for (i in 0 until headers.size) {
                val name = headers.name(i)
                val secret = name.equals("Cookie", ignoreCase = true) ||
                    name.equals("Set-Cookie", ignoreCase = true) ||
                    name.equals("Authorization", ignoreCase = true)
                sb.append(name).append(": ").append(if (secret) "(hidden)" else headers.value(i)).append('\n')
            }
            return sb.toString()
        }
    }
}
