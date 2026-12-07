package com.lichader.hipdanext.di

import android.content.Context
import com.bumptech.glide.Glide
import com.lichader.hipdanext.okhttp.AccountCookieJars
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.LoggingInterceptor
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.okhttp.PersistentCookieStore
import com.lichader.hipdanext.okhttp.RetryIntercepter
import com.lichader.hipdanext.utils.Logger
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.gotev.cookiestore.okhttp.JavaNetCookieJar
import okhttp3.Cache
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.CookieStore
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/** HTTP client and cookie storage for forum requests. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    private const val HTTP_CACHE_SIZE = 10 * 1024 * 1024L

    @Provides
    @Singleton
    fun providePersistentCookieStore(@ApplicationContext context: Context): PersistentCookieStore {
        return PersistentCookieStore.open(context)
    }

    @Provides
    fun provideCookieStore(store: PersistentCookieStore): CookieStore = store

    @Provides
    fun provideAccountCookieJars(store: PersistentCookieStore): AccountCookieJars = store

    @Provides
    @Singleton
    fun provideOkHttpClient(
        @ApplicationContext context: Context,
        dns: CachedDns,
        cookieStore: CookieStore,
        @ExtraInterceptors extraInterceptors: Set<@JvmSuppressWildcards Interceptor>,
    ): OkHttpClient {
        val cookieManager = CookieManager(cookieStore, CookiePolicy.ACCEPT_ALL)
        // Glide's folder can be null; OkHttp's Cache rejects a null folder, as it did before.
        val cache = Cache(Glide.getPhotoCacheDir(context, OkHttpHelper.CACHE_DIR_NAME)!!, HTTP_CACHE_SIZE)

        val builder = OkHttpClient.Builder()
            .connectTimeout(OkHttpHelper.CONNECT_TIMEOUT_SECS.toLong(), TimeUnit.SECONDS)
            .readTimeout(OkHttpHelper.READ_TIMEOUT_SECS.toLong(), TimeUnit.SECONDS)
            .writeTimeout(OkHttpHelper.WRITE_TIMEOUT_SECS.toLong(), TimeUnit.SECONDS)
            .dns(dns)
            .cache(cache)
            .cookieJar(JavaNetCookieJar(cookieManager))

        // Debug builds add the response recorder here (debug source set); release adds none.
        // First, so it sees the final response after the retries below.
        for (interceptor in extraInterceptors) {
            builder.addInterceptor(interceptor)
        }
        if (Logger.isDebug()) {
            builder.addInterceptor(LoggingInterceptor())
        }
        builder.addInterceptor(RetryIntercepter())
        return builder.build()
    }
}
