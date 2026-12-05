package com.lichader.hipdanext

import android.content.Intent
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.async.PostHelper
import com.lichader.hipdanext.ui.PostActivity
import com.lichader.hipdanext.ui.PostFragment
import com.vanniktech.emoji.EmojiHandler
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
class PostEditorRecreationTest {

    @Before
    fun setUp() {
        TestSetup.initWorkManager()
        TestSetup.offline()
    }

    @Test
    fun anUploadedImagesThumbnailSurvivesARecreationAndGoesWithTheEditor() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), PostActivity::class.java)
            .putExtra(PostFragment.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
            .putExtra(PostFragment.ARG_FID_KEY, 2)
            .putExtra(PostFragment.ARG_PARENT_ID, "test")
        val thumb = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        ActivityScenario.launch<PostActivity>(intent).use { scenario ->
            ShadowLooper.idleMainLooper()
            // As PostFragment.imageDone() does for an uploaded image; the text then draws it.
            EmojiHandler.addImage("9000001", thumb)

            // A rotation or a dark mode switch: the recreated editor still draws the thumbnail.
            scenario.recreate()
            ShadowLooper.idleMainLooper()
            assertFalse(thumb.isRecycled)
        }
        // The editor closed: its thumbnails are freed.
        assertTrue(thumb.isRecycled)
    }
}
