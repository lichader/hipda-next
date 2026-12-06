package com.lichader.hipdanext.data.site

import com.lichader.hipdanext.bean.HiSettingsHelper
import com.lichader.hipdanext.forum.ForumException
import com.lichader.hipdanext.forum.site.SiteApi
import com.lichader.hipdanext.utils.HiUtils
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The forum server and the image host, as the settings keep them. Main-safe; call it on the main thread, because
 * [HiSettingsHelper] is not thread-safe.
 */
interface ForumServerRepository {

    /**
     * Resets the forum server to the app's own and reads the image host from the site. Without [force], nothing is
     * done if the image host was read in the last hour.
     *
     * @throws ForumException if the site can't be read; the server is reset anyway, as before
     */
    suspend fun update(force: Boolean)
}

@Singleton
class DefaultForumServerRepository @Inject constructor(
    private val settings: HiSettingsHelper,
    private val siteApi: SiteApi,
) : ForumServerRepository {

    override suspend fun update(force: Boolean) {
        val imageHost = settings.getStringValue(HiSettingsHelper.PERF_IMAGE_HOST, "")
        val updatedAt = settings.getLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, 0)
        if (!force && !imageHost.isNullOrEmpty() && imageHost.contains("://") &&
            System.currentTimeMillis() - updatedAt <= HOUR_MILLIS
        ) return

        settings.forumServer = HiUtils.ForumServer
        // A site that names no image host leaves the last known one, else the default: never null.
        settings.imageHost = siteApi.imageHost() ?: settings.imageHost ?: HiUtils.ImageHost
        HiUtils.updateBaseUrls(settings)
        settings.setLongValue(HiSettingsHelper.PERF_IMAGE_HOST_UPDATE_TIME, System.currentTimeMillis())
    }

    private companion object {
        const val HOUR_MILLIS = 60 * 60 * 1000L
    }
}
