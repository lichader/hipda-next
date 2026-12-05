package com.lichader.hipdanext.ui.setting

import android.os.Bundle
import androidx.appcompat.widget.Toolbar
import com.google.android.material.appbar.AppBarLayout
import com.lichader.hipdanext.R
import com.lichader.hipdanext.ui.BaseActivity
import dagger.hilt.android.AndroidEntryPoint

/** The blacklist screen, opened from 设置 → 论坛选项. */
@AndroidEntryPoint
class BlacklistActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_post)
        mRootView = findViewById(R.id.main_activity_root_view)
        mAppBarLayout = findViewById<AppBarLayout>(R.id.appbar_layout)
        mToolbar = findViewById<Toolbar>(R.id.toolbar)
        setSupportActionBar(mToolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        // A recreated screen keeps the fragment it restored.
        if (supportFragmentManager.findFragmentById(R.id.main_frame_container) == null) {
            supportFragmentManager.beginTransaction().add(R.id.main_frame_container, BlacklistFragment()).commit()
        }
    }
}
