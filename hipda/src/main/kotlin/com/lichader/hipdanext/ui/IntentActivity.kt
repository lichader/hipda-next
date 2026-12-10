package com.lichader.hipdanext.ui

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import com.lichader.hipdanext.BuildConfig
import com.lichader.hipdanext.service.NotiHelper
import com.lichader.hipdanext.ui.main.MainScreenActivity
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class IntentActivity : AppCompatActivity() {

    @Inject
    lateinit var mNotiHelper: NotiHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent()
    }

    private fun handleIntent() {
        val intent = Intent(this, MainScreenActivity::class.java)
        val srcIntent = getIntent()
        if (srcIntent != null) {
            intent.action = srcIntent.action
            intent.putExtras(srcIntent)
            intent.data = srcIntent.data
        }

        //to send a test notification
        var finished = false
        if (BuildConfig.DEBUG) {
            if ("test_sms" == intent.action) {
                mNotiHelper.sendNotification(this, 0, 1, "绿皮怪兽", "723379", "测试短消息内容")
                finished = true
                finish()
            } else if ("test_thread" == intent.action) {
                mNotiHelper.sendNotification(this, 1, 0, "", "", "")
                finished = true
                finish()
            } else if ("test_all" == intent.action) {
                mNotiHelper.sendNotification(this, 1, 1, "", "", "")
                finished = true
                finish()
            }
        }

        if (!finished) {
            var clearActivities = !HiApplication.isAppVisible()
            val args = FragmentUtils.parse(intent)
            if (!clearActivities) {
                clearActivities = args != null && args.type == FragmentArgs.TYPE_FORUM
            }
            if (clearActivities) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ActivityCompat.startActivity(this, intent, null)
            } else if (args != null && args.isMainScreenPage) {
                // The page is in the main screen, which comes back to the front and opens it.
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                ActivityCompat.startActivity(this, intent, null)
            } else {
                if (args != null) {
                    FragmentUtils.show(this, args)
                }
            }
            finish()
        }
    }
}
