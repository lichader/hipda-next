package com.lichader.hipdanext.ui;

import android.content.Intent;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.FragmentManager;

import com.google.android.material.appbar.AppBarLayout;

import com.lichader.hipdanext.R;
import com.lichader.hipdanext.ui.setting.AboutFragment;
import com.lichader.hipdanext.ui.setting.BlacklistFragment;
import com.lichader.hipdanext.ui.setting.SettingMainFragment;
import com.lichader.hipdanext.ui.setting.SettingNestedFragment;

import dagger.hilt.android.AndroidEntryPoint;

@AndroidEntryPoint
public class SettingActivity extends BaseActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_post);
        mRootView = findViewById(R.id.main_activity_root_view);
        mAppBarLayout = (AppBarLayout) findViewById(R.id.appbar_layout);

        mToolbar = (Toolbar) findViewById(R.id.toolbar);
        setSupportActionBar(mToolbar);

        if (getSupportActionBar() != null)
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        Bundle arguments = getIntent().getExtras();

        FragmentManager fragmentManager = getSupportFragmentManager();
        if (fragmentManager.findFragmentById(R.id.main_frame_container) == null) {
            if (arguments == null || arguments.containsKey(SettingMainFragment.EXTRA_CHECK_UPDATE)) {
                SettingMainFragment fragment = new SettingMainFragment();
                fragment.setArguments(arguments);
                fragmentManager.beginTransaction()
                        .add(R.id.main_frame_container, fragment).commit();
            } else if (arguments.containsKey(AboutFragment.TAG_KEY)) {
                AboutFragment fragment = new AboutFragment();
                fragment.setArguments(arguments);
                fragmentManager.beginTransaction()
                        .add(R.id.main_frame_container, fragment).commit();
            } else if (arguments.containsKey(BlacklistFragment.TAG_KEY)) {
                BlacklistFragment fragment = new BlacklistFragment();
                fragment.setArguments(arguments);
                fragmentManager.beginTransaction()
                        .add(R.id.main_frame_container, fragment).commit();
            } else {
                SettingNestedFragment fragment = new SettingNestedFragment();
                fragment.setArguments(arguments);
                fragmentManager.beginTransaction()
                        .add(R.id.main_frame_container, fragment).commit();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }
}
