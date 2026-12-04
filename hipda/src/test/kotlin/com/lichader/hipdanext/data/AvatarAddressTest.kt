package com.lichader.hipdanext.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.di.SingletonEntryPoint
import com.lichader.hipdanext.forum.HiPdaEndpoints
import com.lichader.hipdanext.utils.HiUtils
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.net.CookieManager

/** The site adapter's avatar addresses are the ones the current screens load through [HiUtils]. */
@RunWith(AndroidJUnit4::class)
class AvatarAddressTest {

    @Test
    fun theSameAddressAsHiUtils() {
        val settings = SingletonEntryPoint.get().settings()
        HiUtils.updateBaseUrls(settings)
        val endpoints = HiPdaEndpoints(SettingsForumConfig(settings, CookieManager().cookieStore))

        listOf("1", "641239", "123456789").forEach { uid ->
            assertEquals(uid, HiUtils.getAvatarUrlByUid(uid), endpoints.avatar(uid))
        }
    }
}
