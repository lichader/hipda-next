package com.lichader.hipdanext;

import static org.junit.Assert.assertNotNull;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.lichader.hipdanext.async.PostHelper;
import com.lichader.hipdanext.bean.ContentImg;
import com.lichader.hipdanext.cache.ImageContainer;
import com.lichader.hipdanext.cache.ImageInfo;
import com.lichader.hipdanext.ui.main.MainScreenActivity;
import com.lichader.hipdanext.ui.thread.ThreadScreenActivity;
import com.lichader.hipdanext.ui.PostActivity;
import com.lichader.hipdanext.ui.SettingActivity;
import com.lichader.hipdanext.ui.SmsActivity;
import com.lichader.hipdanext.ui.ImageViewerActivity;
import com.lichader.hipdanext.ui.UserInfoActivity;
import com.lichader.hipdanext.ui.setting.BlacklistActivity;
import com.lichader.hipdanext.utils.Constants;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.util.ArrayList;

/**
 * Opens every screen of the app and checks that it gets to the resumed state, and survives
 * being recreated by a configuration change, without crashing. Network calls fail offline;
 * the screens must cope with that.
 */
@RunWith(AndroidJUnit4.class)
public class ActivityLaunchTest {

    @Before
    public void setUp() {
        TestSetup.initWorkManager();
        TestSetup.offline();
    }

    private static Context context() {
        return ApplicationProvider.getApplicationContext();
    }

    private static <A extends Activity> void assertLaunches(Intent intent) {
        try (ActivityScenario<A> scenario = ActivityScenario.launch(intent)) {
            ShadowLooper.idleMainLooper();
            scenario.moveToState(Lifecycle.State.RESUMED);
            scenario.onActivity(a -> assertNotNull(a.getWindow().getDecorView()));

            // A configuration change, such as a rotation or a dark mode switch, recreates the activity.
            scenario.recreate();
            ShadowLooper.idleMainLooper();
            scenario.onActivity(a -> assertNotNull(a.getWindow().getDecorView()));
        }
    }

    @Test
    public void mainScreenPreview() {
        assertLaunches(new Intent(context(), MainScreenActivity.class));
    }

    /** An unfolded foldable's width: the list and the thread side by side. */
    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    public void mainScreenPreviewUnfolded() {
        assertLaunches(new Intent(context(), MainScreenActivity.class));
    }

    /** A tablet's width: a wider list beside the thread. */
    @Test
    @Config(qualifiers = "w1300dp-h900dp")
    public void mainScreenPreviewTablet() {
        assertLaunches(new Intent(context(), MainScreenActivity.class));
    }

    @Test
    public void threadScreenPreview() {
        assertLaunches(ThreadScreenActivity.Companion.intent(context(), "3000001", "主题", 2, "200001", false));
    }

    /** The settings and their pages, which are in the same screen: SettingsScreenTest opens and recreates each. */
    @Test
    public void settingsMain() {
        assertLaunches(new Intent(context(), SettingActivity.class));
    }

    @Test
    public void settingsBlacklist() {
        assertLaunches(new Intent(context(), BlacklistActivity.class));
    }

    @Test
    public void userInfo() {
        assertLaunches(new Intent(context(), UserInfoActivity.class)
                .putExtra(UserInfoActivity.ARG_UID, "1")
                .putExtra(UserInfoActivity.ARG_USERNAME, "user"));
    }

    @Test
    public void imageViewer() {
        ArrayList<ContentImg> images = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            String url = TestSetup.NOWHERE + "/image" + i + ".jpg";
            // A picture that already failed is not asked for again, so the test starts no download.
            ImageContainer.getImageInfo(url).setStatus(ImageInfo.FAIL);
            images.add(new ContentImg(url, 0, ""));
        }
        assertLaunches(new Intent(context(), ImageViewerActivity.class)
                .putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, 1)
                .putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, images));
    }

    @Test
    public void sms() {
        assertLaunches(new Intent(context(), SmsActivity.class)
                .putExtra(SmsActivity.ARG_AUTHOR, "user")
                .putExtra(SmsActivity.ARG_UID, "1"));
    }

    /** The lists are pages of the main screen: each opens as a shortcut asks for it. */
    @Test
    public void mainScreenPages() {
        String[] pages = {Constants.INTENT_NEW_POSTS, Constants.INTENT_SEARCH, Constants.INTENT_SMS, Constants.INTENT_FAVORITE};
        for (String page : pages) {
            assertLaunches(new Intent(context(), MainScreenActivity.class).setAction(page));
        }
    }

    @Test
    public void newThread() {
        assertLaunches(new Intent(context(), PostActivity.class)
                .putExtra(PostActivity.ARG_MODE_KEY, PostHelper.MODE_NEW_THREAD)
                .putExtra(PostActivity.ARG_FID_KEY, 2)
                .putExtra(PostActivity.ARG_PARENT_ID, "test"));
    }
}
