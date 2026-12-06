package com.lichader.hipdanext

import android.app.Activity
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lichader.hipdanext.glide.GlideHelper
import com.lichader.hipdanext.utils.UIUtils
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

/** Hilt fragments hand out a ContextWrapper; Activity checks must see through it. */
@RunWith(AndroidJUnit4::class)
class FindActivityTest {

    @Test
    fun unwrapsContextWrappers() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val wrapped = ContextWrapper(ContextWrapper(activity))

        assertSame(activity, UIUtils.findActivity(activity))
        assertSame(activity, UIUtils.findActivity(wrapped))
        assertNull(UIUtils.findActivity(activity.applicationContext))
        assertNull(UIUtils.findActivity(null))

        assertTrue(GlideHelper.isOkToLoad(wrapped))
        controller.pause().stop().destroy()
        assertFalse("must not load into a destroyed activity", GlideHelper.isOkToLoad(wrapped))
    }
}
