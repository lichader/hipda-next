package com.lichader.hipdanext.okhttp

import com.lichader.hipdanext.utils.Logger
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException

class RetryIntercepter : Interceptor {

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.toString()

        val start = System.currentTimeMillis()
        var tryNum = 1

        var response: Response? = null
        while (response == null && tryNum <= MAX_TRY) {
            if (Logger.isDebug())
                Logger.v("$url, try#$tryNum")
            // Wait only before a retry; give up at once if the caller stopped waiting.
            if (tryNum > 1) {
                try {
                    Thread.sleep(RETRY_DELAY_MS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("Interrupted before retrying $url")
                }
            }
            try {
                response = chain.proceed(request)
                if (Logger.isDebug())
                    Logger.v("$url, try#$tryNum, ${response.code}")
            } catch (e: IOException) {
                Logger.v("$url, try#$tryNum, ${e.javaClass.name} : ${e.message}")
                if (tryNum == MAX_TRY ||
                    !"GET".equals(request.method, ignoreCase = true) ||
                    chain.call().isCanceled() ||
                    (System.currentTimeMillis() - start) > 1000 * MAX_TRY_SECS
                ) {
                    throw e
                }
            }
            tryNum++
        }
        // The loop ends with a response or the last try's exception.
        return response!!
    }

    private companion object {
        private const val MAX_TRY = 3
        private const val MAX_TRY_SECS = 20
        private const val RETRY_DELAY_MS = 500L
    }
}
