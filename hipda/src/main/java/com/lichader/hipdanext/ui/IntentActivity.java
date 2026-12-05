package com.lichader.hipdanext.ui;

import android.content.Intent;
import android.os.Bundle;

import com.lichader.hipdanext.BuildConfig;
import com.lichader.hipdanext.service.NotiHelper;
import com.lichader.hipdanext.ui.main.MainScreenActivity;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import dagger.hilt.android.AndroidEntryPoint;
import javax.inject.Inject;

@AndroidEntryPoint
public class IntentActivity extends AppCompatActivity {

    @Inject
    NotiHelper mNotiHelper;
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        handleIntent();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent();
    }

    private void handleIntent() {
        Intent intent = new Intent(this, MainScreenActivity.class);
        Intent srcIntent = getIntent();
        if (srcIntent != null) {
            intent.setAction(srcIntent.getAction());
            intent.putExtras(srcIntent);
            intent.setData(srcIntent.getData());
        }

        //to send a test notification
        boolean finished = false;
        if (BuildConfig.DEBUG) {
            if ("test_sms".equals(intent.getAction())) {
                mNotiHelper.sendNotification(this, 0, 1, "绿皮怪兽", "723379", "测试短消息内容");
                finished = true;
                finish();
            } else if ("test_thread".equals(intent.getAction())) {
                mNotiHelper.sendNotification(this, 1, 0, "", "", "");
                finished = true;
                finish();
            } else if ("test_all".equals(intent.getAction())) {
                mNotiHelper.sendNotification(this, 1, 1, "", "", "");
                finished = true;
                finish();
            }
        }

        if (!finished) {
            boolean clearActivities = !HiApplication.isAppVisible();
            FragmentArgs args = FragmentUtils.parse(intent);
            if (!clearActivities) {
                clearActivities = args != null && args.getType() == FragmentArgs.TYPE_FORUM;
            }
            if (clearActivities) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                ActivityCompat.startActivity(this, intent, null);
            } else if (args != null && args.isMainScreenPage()) {
                // The page is in the main screen, which comes back to the front and opens it.
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                ActivityCompat.startActivity(this, intent, null);
            } else {
                if (args != null) {
                    FragmentUtils.show(this, args);
                }
            }
            finish();
        }
    }
}
