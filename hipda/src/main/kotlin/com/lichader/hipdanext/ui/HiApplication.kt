package com.lichader.hipdanext.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import android.text.TextUtils
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.data.UpgradeMigration
import com.lichader.hipdanext.okhttp.CachedDns
import com.lichader.hipdanext.okhttp.OkHttpHelper
import com.lichader.hipdanext.ui.main.MainScreenActivity
import com.lichader.hipdanext.ui.theme.AppFont
import com.lichader.hipdanext.utils.HiUtils
import com.lichader.hipdanext.utils.Logger
import com.lichader.hipdanext.utils.SimpleExceptionHandler
import com.lichader.hipdanext.utils.UIUtils
import com.lichader.hipdanext.utils.Utils
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject

@HiltAndroidApp
class HiApplication : Application(), Application.ActivityLifecycleCallbacks, Configuration.Provider {

    // Lazy keeps start-up as before: each service is created on first use.
    @Inject
    lateinit var mOkHttpHelper: Lazy<OkHttpHelper>

    @Inject
    lateinit var mSettings: Lazy<HiSettingsHelper>

    @Inject
    lateinit var mCachedDns: Lazy<CachedDns>

    @Inject
    lateinit var mUpgradeMigration: Lazy<UpgradeMigration>

    @Inject
    lateinit var mWorkerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        application = this
        registerActivityLifecycleCallbacks(this)

//        if (mSettings.get().isErrorReportMode()) {
        Thread.setDefaultUncaughtExceptionHandler(SimpleExceptionHandler())
//        }

        UIUtils.setLightDarkThemeMode(mSettings.get())
        updated = mUpgradeMigration.get().migrate()

        // No password is saved (#4): a stored username and the session cookie keep the account logged in.
        if (TextUtils.isEmpty(mSettings.get().username)) {
            mOkHttpHelper.get().clearCookies()
        }

        // A custom font whose file is gone is no longer chosen. One that is there is read now, off the main thread,
        // so that the first screen most likely finds it read.
        try {
            val font = mSettings.get().font
            if (!TextUtils.isEmpty(font)) {
                if (File(Utils.getFontsDir(), font).exists()) {
                    Thread({ AppFont.typeface(this) }, "AppFont").start()
                } else {
                    mSettings.get().font = ""
                }
            }
        } catch (e: Exception) {
            mSettings.get().font = ""
            Logger.e(e)
        }
        HiUtils.updateBaseUrls(mSettings.get())
    }

    /** WorkManager is initialized on first use with this configuration, see the manifest. */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(mWorkerFactory)
            .build()

    override fun onActivityCreated(activity: Activity, bundle: Bundle?) {
    }

    override fun onActivityDestroyed(activity: Activity) {
        // Not when it is only made again, as after a rotation.
        if (activity is MainScreenActivity && !activity.isChangingConfigurations) {
            mCachedDns.get().clearCache()
        }
    }

    override fun onActivityResumed(activity: Activity) {
        foregroundActivityCount++
    }

    override fun onActivityPaused(activity: Activity) {
        foregroundActivityCount--
    }

    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
    }

    override fun onActivityStarted(activity: Activity) {
        visibleActivityCount++
    }

    override fun onActivityStopped(activity: Activity) {
        visibleActivityCount--
    }

    // The static API keeps its getX()/setX() functions: Java and Kotlin callers call them as before.
    companion object {
        const val IDLE = 0
        const val RELOAD = 1
        const val RECREATE = 2
        const val RESTART = 3

        // The application itself, which lives as long as the process: holding it leaks nothing.
        private lateinit var application: Application
        private var notified = false
        private var updated = false
        private var settingStatus = 0

        private var visibleActivityCount = 0
        private var foregroundActivityCount = 0

        /** The application; set when it is created, before any screen, service or worker. */
        @JvmStatic
        fun getAppContext(): Context {
            return application
        }

        @JvmStatic
        fun getAppVersion(): String {
            var version = "0.0.00"
            try {
                version = application.packageManager.getPackageInfo(application.packageName, 0).versionName ?: version
            } catch (ignored: Exception) {
            }
            return version
        }

        @JvmStatic
        fun isNotified(): Boolean {
            return notified
        }

        @JvmStatic
        fun setNotified(b: Boolean) {
            notified = b
        }

        @JvmStatic
        fun isUpdated(): Boolean {
            return updated
        }

        @JvmStatic
        fun setUpdated(updated: Boolean) {
            this.updated = updated
        }

        @JvmStatic
        fun getSettingStatus(): Int {
            return settingStatus
        }

        @JvmStatic
        fun setSettingStatus(settingStatus: Int) {
            this.settingStatus = settingStatus
        }

        @JvmStatic
        fun isAppInForeground(): Boolean {
            return foregroundActivityCount > 0
        }

        @JvmStatic
        fun isAppVisible(): Boolean {
            return visibleActivityCount > 0
        }
    }
}
