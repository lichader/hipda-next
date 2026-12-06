package com.lichader.hipdanext.di

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bumptech.glide.Glide
import com.lichader.hipdanext.okhttp.OkHttpHelper
import net.gotev.cookiestore.okhttp.JavaNetCookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The app's HTTP client as [NetworkModule] builds it; AppStartupTest checks its DNS and timeouts. */
@RunWith(AndroidJUnit4::class)
class NetworkModuleTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val client = SingletonEntryPoint.get().okHttpHelper().client

    @Test
    fun theHttpCacheTakesTenMegabytesInGlidesCacheFolder() {
        val cache = client.cache!!

        assertEquals(10L * 1024 * 1024, cache.maxSize())
        assertEquals(Glide.getPhotoCacheDir(context, OkHttpHelper.CACHE_DIR_NAME), cache.directory)
    }

    @Test
    fun theInterceptorsComeInTheirOrder() {
        // The debug build's recorder first, so it sees the response after the retries; the log in debug builds.
        assertEquals(
            listOf("ResponseRecorder", "LoggingInterceptor", "RetryIntercepter"),
            client.interceptors.map { it.javaClass.simpleName },
        )
        assertTrue(client.networkInterceptors.isEmpty())
    }

    @Test
    fun cookiesGoThroughTheCookieStore() {
        assertTrue(client.cookieJar is JavaNetCookieJar)
        assertSame(client, SingletonEntryPoint.get().okHttpHelper().client)
    }
}
