package com.lichader.hipdanext.di

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.account.AccountRepository
import com.lichader.hipdanext.data.favorites.FavoritesCache
import com.lichader.hipdanext.db.HistoryDao
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.HiApplication
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

/**
 * Access to app-wide Hilt bindings from code that Hilt cannot inject: jobs, views
 * inflated from layouts and static helpers. Prefer injection or passing a service in.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SingletonEntryPoint {

    fun okHttpHelper(): OkHttpHelper

    fun cachedDns(): CachedDns

    fun settings(): HiSettingsHelper

    fun favoritesCache(): FavoritesCache

    fun historyDao(): HistoryDao

    fun accountRepository(): AccountRepository

    fun notiHelper(): NotiHelper

    companion object {
        @JvmStatic
        fun get(): SingletonEntryPoint {
            return EntryPointAccessors.fromApplication(HiApplication.getAppContext(), SingletonEntryPoint::class.java)
        }
    }
}
