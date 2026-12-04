package com.lichader.hipdanext.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.activity.result.ActivityResultLauncher;
import android.os.Build;
import android.Manifest;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.coordinatorlayout.widget.CoordinatorLayout;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.iconics.IconicsDrawable;
import com.mikepenz.materialdrawer.AccountHeader;
import com.mikepenz.materialdrawer.AccountHeaderBuilder;
import com.mikepenz.materialdrawer.Drawer;
import com.mikepenz.materialdrawer.DrawerBuilder;
import com.mikepenz.materialdrawer.holder.BadgeStyle;
import com.mikepenz.materialdrawer.holder.StringHolder;
import com.mikepenz.materialdrawer.model.DividerDrawerItem;
import com.mikepenz.materialdrawer.model.ExpandableDrawerItem;
import com.mikepenz.materialdrawer.model.PrimaryDrawerItem;
import com.mikepenz.materialdrawer.model.ProfileDrawerItem;
import com.mikepenz.materialdrawer.model.interfaces.IDrawerItem;
import com.mikepenz.materialdrawer.model.interfaces.IProfile;
import com.mikepenz.materialdrawer.util.AbstractDrawerImageLoader;
import com.mikepenz.materialdrawer.util.DrawerImageLoader;
import com.vanniktech.emoji.EmojiHandler;

import com.lichader.hipdanext.R;
import com.lichader.hipdanext.async.BackgroundTasks;
import com.lichader.hipdanext.async.LoginEvent;
import com.lichader.hipdanext.async.LoginHelper;
import com.lichader.hipdanext.async.NetworkReady;
import com.lichader.hipdanext.async.TaskHelper;
import com.lichader.hipdanext.bean.Forum;
import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.bean.Profile;
import com.lichader.hipdanext.bean.ProfileComparator;
import com.lichader.hipdanext.data.feedback.CrashLogs;
import com.lichader.hipdanext.glide.GlideHelper;
import com.lichader.hipdanext.okhttp.CachedDns;
import com.lichader.hipdanext.service.NotiHelper;
import com.lichader.hipdanext.data.update.UpdateSettings;
import com.lichader.hipdanext.service.NotiWorker;
import com.lichader.hipdanext.service.UpdateCheckWorker;
import com.lichader.hipdanext.ui.feedback.FeedbackDialogs;
import com.lichader.hipdanext.ui.widget.BottomDialog;
import com.lichader.hipdanext.ui.widget.FABHideOnScrollBehavior;
import com.lichader.hipdanext.ui.widget.HiProgressDialog;
import com.lichader.hipdanext.ui.widget.LoginDialog;
import com.lichader.hipdanext.ui.widget.OnSingleClickListener;
import com.lichader.hipdanext.ui.widget.SettingSwitchDrawerItem;
import com.lichader.hipdanext.ui.widget.ThemeSettingDialog;
import com.lichader.hipdanext.ui.widget.ValueChagerView;
import com.lichader.hipdanext.utils.Constants;
import com.lichader.hipdanext.utils.DrawerHelper;
import com.lichader.hipdanext.utils.HiUtils;
import com.lichader.hipdanext.utils.UIUtils;
import com.lichader.hipdanext.utils.Utils;


import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import dagger.hilt.android.AndroidEntryPoint;
import javax.inject.Inject;

@AndroidEntryPoint
public class MainFrameActivity extends BaseActivity {

    @Inject
    CachedDns mCachedDns;
    @Inject
    LoginHelper mLoginHelper;
    @Inject
    NetworkReady mNetworkReady;
    @Inject
    NotiHelper mNotiHelper;
    @Inject
    TaskHelper mTaskHelper;
    @Inject
    UpdateSettings mUpdateSettings;
    @Inject
    CrashLogs mCrashLogs;

    public final static int PERMISSIONS_REQUEST_CODE_STORAGE = 200;
    private final static int DRAG_SENSITIVITY = Utils.dpToPx(32);
    // Switching accounts is hidden for now: with no saved password (#4) it asks for the other account's password,
    // which hasn't been tried with a second account. The drawer shows only the current account.
    private final static boolean ACCOUNT_SWITCHING = false;

    private Drawer mDrawer;
    private AccountHeader mAccountHeader;

    private NetworkStateReceiver mNetworkReceiver;
    private LoginDialog mLoginDialog;
    private HiProgressDialog mLoginProgressDialog;

    // Asked at most once per process; the system stops showing the prompt after repeated denials.
    private static boolean sNotiPermissionAsked;
    private final ActivityResultLauncher<String> mRequestNotiPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!Boolean.TRUE.equals(granted))
                    UIUtils.toast("未授予通知权限，将无法显示新消息提醒");
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_main_frame);
        mRootView = findViewById(R.id.main_activity_root_view);
        mMainFrameContainer = findViewById(R.id.main_frame_container);
        mAppBarLayout = findViewById(R.id.appbar_layout);

        mToolbar = findViewById(R.id.toolbar);
        setSupportActionBar(mToolbar);

        GlideHelper.initDefaultFiles(mSettings);
        GlideHelper.refreshUserIcon(MainFrameActivity.this, mSettings);
        EmojiHandler.init(UIUtils.isInLightThemeMode(MainFrameActivity.this));
        mNotiHelper.initNotificationChannel();

        FlowObservers.collect(this, mLoginHelper.getEvents().getEvents(), this::onLoginEvent);
        setupDrawer();
        updateAppBarScrollFlag();

        mMainFab = findViewById(R.id.fab_main);
        mNotiificationFab = findViewById(R.id.fab_notification);

        //hack, to avoid MainFrameActivity be created more than once
        if (HiApplication.getMainActivityCount() > 1) {
            finish();
            return;
        }

        if (UIUtils.isTablet(this)) {
            mMainFab.setSize(FloatingActionButton.SIZE_NORMAL);
            mNotiificationFab.setSize(FloatingActionButton.SIZE_NORMAL);
        }

        updateFabGravity();

        mNetworkReceiver = new NetworkStateReceiver();
        registerReceiver(mNetworkReceiver,
                new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));

        if (savedInstanceState == null) {
            mTaskHelper.updateImageHost();

            int fid = mSettings.getLastForumId();
            FragmentArgs args = FragmentUtils.parse(getIntent());
            if (args != null && args.getType() == FragmentArgs.TYPE_FORUM) {
                fid = args.getFid();
            }
            FragmentUtils.showForum(getSupportFragmentManager(), fid);

            if (args != null && args.getType() != FragmentArgs.TYPE_FORUM) {
                args.setSkipEnterAnim(true);
                args.setFid(fid);
                if (args.getType() == FragmentArgs.TYPE_NEW_THREAD)
                    args.setParentId(mSessionId);
                FragmentUtils.show(this, args);
            }

            mTaskHelper.runDailyTask(false);
            NotiWorker.scheduleOrCancelWork(getApplicationContext(), mSettings);
            UpdateCheckWorker.scheduleOrCancel(getApplicationContext(), mUpdateSettings.getAutoCheck());
            requestNotificationPermissionIfNeeded();

            if (HiApplication.isUpdated()) {
                HiApplication.setUpdated(false);
                UIUtils.showReleaseNotesDialog(this);
            }

            File crash = mCrashLogs.unasked();
            if (crash != null)
                FeedbackDialogs.askAboutCrash(this, mCrashLogs, crash);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (isFinishing())
            return;
        FragmentArgs args = FragmentUtils.parse(intent);
        if (args != null) {
            mNotiHelper.holdFetchNotify();
            args.setSkipEnterAnim(true);
            FragmentUtils.show(this, args);
        }
    }

    private void setupDrawer() {
        DrawerImageLoader.init(new AbstractDrawerImageLoader() {
            @Override
            public void set(ImageView imageView, Uri uri, Drawable placeholder) {
                GlideHelper.loadAvatar(Glide.with(MainFrameActivity.this), imageView, uri.toString(), mSettings);
            }

            @Override
            public void cancel(ImageView imageView) {
            }

            @Override
            public Drawable placeholder(Context ctx) {
                return new IconicsDrawable(ctx, GoogleMaterial.Icon.gmd_account_circle).color(Color.WHITE).sizeDp(48);
            }
        });

        // Create the AccountHeader
        mAccountHeader = new AccountHeaderBuilder()
                .withActivity(this)
                .withAccountHeader(R.layout.material_drawer_account_header)
                .withHeaderBackground(R.drawable.header)
                .withTextColor(ContextCompat.getColor(this, R.color.md_grey_300))
                .withDividerBelowHeader(false)
                .withCompactStyle(false)
                .withSelectionListEnabled(false)
                .withThreeSmallProfileImages(true)
                .withOnAccountHeaderProfileImageListener(new ProfileImageListener())
                .build();

        ImageView addAccountImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_account_add);
        ImageView logoutAccountImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_account_logout);
        ImageView themeSettingImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_theme_setting);
        ImageView fontSettingImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_font_setting);

        addAccountImageView.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                closeDrawer();
                showLoginDialog();
            }
        });

        logoutAccountImageView.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                closeDrawer();
                if (mLoginHelper.isLoggedIn()) {
                    showLogoutDialog();
                }
            }
        });

        themeSettingImageView.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                mDrawer.closeDrawer();
                showThemeSettingsDialog();
            }
        });

        fontSettingImageView.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                mDrawer.closeDrawer();
                showFontSettingDialog();
            }
        });

        updateAccountHeader();

        ArrayList<IDrawerItem> drawerItems = new ArrayList<>();
        drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.SMS));
        drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.THREAD_NOTIFY));
        drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.HISTORIES));
        drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.NEW_POSTS));

        Set<String> freqMenuIds = mSettings.getFreqMenus();
        Collection<IDrawerItem> subItems = new ArrayList<>();
        if (freqMenuIds.contains("" + DrawerHelper.DrawerItem.MY_POST.id))
            drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.MY_POST));
        else
            subItems.add(DrawerHelper.getSecondaryMenuItem(DrawerHelper.DrawerItem.MY_POST));

        if (freqMenuIds.contains("" + DrawerHelper.DrawerItem.MY_REPLY.id))
            drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.MY_REPLY));
        else
            subItems.add(DrawerHelper.getSecondaryMenuItem(DrawerHelper.DrawerItem.MY_REPLY));

        if (freqMenuIds.contains("" + DrawerHelper.DrawerItem.MY_FAVORITES.id))
            drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.MY_FAVORITES));
        else
            subItems.add(DrawerHelper.getSecondaryMenuItem(DrawerHelper.DrawerItem.MY_FAVORITES));


        if (subItems.size() > 0)
            drawerItems.add(
                    new ExpandableDrawerItem()
                            .withName(R.string.title_drawer_expandable)
                            .withIcon(GoogleMaterial.Icon.gmd_more_horiz)
                            .withIdentifier(Constants.DRAWER_NO_ACTION)
                            .withSelectable(false)
                            .withSubItems(subItems.toArray(new IDrawerItem[0])
                            ));

        drawerItems.add(new DividerDrawerItem());
        if (HiSettingsHelper.THEME_MODE_AUTO.equals(mSettings.getTheme())) {
            drawerItems.add(DrawerHelper.getPrimaryMenuItem(DrawerHelper.DrawerItem.SETTINGS));
        } else {
            drawerItems.add(new SettingSwitchDrawerItem()
                    .withName(R.string.title_drawer_setting)
                    .withIdentifier(Constants.DRAWER_SETTINGS)
                    .withIcon(GoogleMaterial.Icon.gmd_settings)
                    .withChecked(UIUtils.isInDarkThemeMode(MainFrameActivity.this))
                    .withOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View view) {
                            final DrawerLayout.DrawerListener nightModeDrawerListener = new DrawerLayout.SimpleDrawerListener() {
                                @Override
                                public void onDrawerClosed(View drawerView) {
                                    mDrawer.getDrawerLayout().removeDrawerListener(this);
                                    UIUtils.setLightDarkThemeMode(mSettings);
                                }
                            };
                            mSettings.setTheme(UIUtils.isInLightThemeMode(MainFrameActivity.this) ? HiSettingsHelper.THEME_MODE_DARK : HiSettingsHelper.THEME_MODE_LIGHT);
                            mDrawer.getDrawerLayout().addDrawerListener(nightModeDrawerListener);
                            mDrawer.closeDrawer();
                        }
                    }));
        }
        drawerItems.add(new DividerDrawerItem());
        List<Integer> forums = mSettings.getForums();
        for (int fid : forums) {
            Forum forum = HiUtils.getForumByFid(fid);
            if (forum != null)
                drawerItems.add(new PrimaryDrawerItem().withName(forum.getName())
                        .withIdentifier(forum.getId())
                        .withIcon(forum.getIcon()));
        }

        mDrawer = new DrawerBuilder()
                .withActivity(this)
                .withToolbar(mToolbar)
                .withAccountHeader(mAccountHeader)
                .withTranslucentStatusBar(true)
                .withDrawerItems(drawerItems)
                .withStickyFooterDivider(false)
                .withStickyFooterShadow(false)
                .withOnDrawerItemClickListener(new DrawerItemClickListener())
                .build();

        mDrawer.getRecyclerView().setVerticalScrollBarEnabled(false);

        // Back closes an open drawer; otherwise it is the system's, with its predictive animation.
        OnBackPressedCallback closeDrawerOnBack = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                mDrawer.closeDrawer();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, closeDrawerOnBack);
        mDrawer.getDrawerLayout().addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(View drawerView) {
                closeDrawerOnBack.setEnabled(true);
            }

            @Override
            public void onDrawerClosed(View drawerView) {
                closeDrawerOnBack.setEnabled(false);
            }
        });

        mToolbar.setNavigationOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mDrawer.isDrawerOpen())
                    mDrawer.closeDrawer();
                else
                    mDrawer.openDrawer();
            }
        });

        mToolbar.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                //get top displaying fragment
                Fragment fg = getSupportFragmentManager().findFragmentById(R.id.main_frame_container);
                if (fg instanceof BaseFragment) {
                    ((BaseFragment) fg).scrollToTop();
                }
            }
        });

    }

    public void updateFabGravity() {
        CoordinatorLayout.LayoutParams mainFabParams = (CoordinatorLayout.LayoutParams) mMainFab.getLayoutParams();
        CoordinatorLayout.LayoutParams notiFabParams = (CoordinatorLayout.LayoutParams) mNotiificationFab.getLayoutParams();
        if (mSettings.isFabLeftSide()) {
            mainFabParams.anchorGravity = Gravity.BOTTOM | Gravity.LEFT | Gravity.END;
        } else {
            mainFabParams.anchorGravity = Gravity.BOTTOM | Gravity.RIGHT | Gravity.END;
        }
        if (mSettings.isFabAutoHide()) {
            mainFabParams.setBehavior(new FABHideOnScrollBehavior());
            notiFabParams.setBehavior(new FABHideOnScrollBehavior());
        } else {
            mainFabParams.setBehavior(null);
            notiFabParams.setBehavior(null);
            mMainFab.show();
        }
    }

    public void updateAccountHeader() {
        if (mAccountHeader != null) {
            ProfileDrawerItem[] items = getProfileDrawerItems();
            mAccountHeader.clear();
            mAccountHeader.addProfiles(items);

            ImageView addAccountImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_account_add);
            addAccountImageView.setVisibility(!ACCOUNT_SWITCHING || items.length >= 4 ? View.INVISIBLE : View.VISIBLE);

            ImageView logoutImageView = mAccountHeader.getView().findViewById(R.id.material_drawer_account_logout);
            if (logoutImageView != null) {
                if (mLoginHelper.isLoggedIn()) {
                    logoutImageView.setVisibility(View.VISIBLE);
                } else {
                    logoutImageView.setVisibility(View.INVISIBLE);
                }
            }
        }
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        if (HiApplication.getSettingStatus() == HiApplication.RESTART) {
            HiApplication.setSettingStatus(HiApplication.IDLE);
            Utils.restartActivity(this);
        } else if (HiApplication.getSettingStatus() == HiApplication.RECREATE) {
            HiApplication.setSettingStatus(HiApplication.IDLE);
            recreateActivity();
        } else if (HiApplication.getSettingStatus() == HiApplication.RELOAD) {
            HiApplication.setSettingStatus(HiApplication.IDLE);
            updateAppBarScrollFlag();
            updateFabGravity();

            Fragment fg = getSupportFragmentManager().findFragmentByTag(ThreadListFragment.class.getName());
            if (fg instanceof ThreadListFragment) {
                ((ThreadListFragment) fg).notifyDataSetChanged();
            }
        } else {
//            if (!mLoginHelper.isLoggedIn())
//                showLoginDialog();
        }
    }

    @Override
    public void onDestroy() {
        if (mNetworkReceiver != null)
            unregisterReceiver(mNetworkReceiver);
        dismissLoginDialog();
        super.onDestroy();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        // Inflate the menu; this adds items to the action bar if it is present.
        //getMenuInflater().inflate(R.menu.main_frame, menu);
        return false;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            case android.R.id.home:
                UIUtils.hideSoftKeyboard(this);
                break;
            default:
                break;
        }
        return super.onOptionsItemSelected(item);
    }

    private float mStartX;
    private float mStartY;

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        int action = ev.getAction();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                mStartX = ev.getX();
                mStartY = ev.getY();
                break;
            case MotionEvent.ACTION_UP:
                float deltaX = ev.getX() - mStartX;
                float deltaY = Math.abs(ev.getY() - mStartY);

                if (deltaX >= DRAG_SENSITIVITY && deltaY < 0.5 * deltaX) {
                    if (!mDrawer.isDrawerOpen()) {
                        mDrawer.openDrawer();
                    }
                }
                break;
        }
        return super.dispatchTouchEvent(ev);
    }

    private class DrawerItemClickListener implements Drawer.OnDrawerItemClickListener {
        @Override
        public boolean onItemClick(View view, int position, IDrawerItem iDrawerItem) {

            if (iDrawerItem.getIdentifier() == Constants.DRAWER_NO_ACTION)
                return false;

            switch ((int) iDrawerItem.getIdentifier()) {
                case Constants.DRAWER_NEW_POSTS:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_NEW_POSTS);
                    break;
                case Constants.DRAWER_MYPOST:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_MYPOST);
                    break;
                case Constants.DRAWER_MYREPLY:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_MYREPLY);
                    break;
                case Constants.DRAWER_FAVORITES:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_FAVORITES);
                    break;
                case Constants.DRAWER_HISTORIES:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_HISTORIES);
                    break;
                case Constants.DRAWER_SMS:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_SMS);
                    break;
                case Constants.DRAWER_THREADNOTIFY:
                    FragmentUtils.showSimpleListActivity(MainFrameActivity.this, false, SimpleListTypes.TYPE_THREAD_NOTIFY);
                    break;
                case Constants.DRAWER_SETTINGS:
                    Intent intent = new Intent(MainFrameActivity.this, SettingActivity.class);
                    ActivityCompat.startActivity(MainFrameActivity.this, intent,
                            FragmentUtils.getAnimBundle(MainFrameActivity.this, false));
                    break;
                default:
                    int forumId = (int) iDrawerItem.getIdentifier();
                    FragmentUtils.showForum(getSupportFragmentManager(), forumId);
                    break;
            }

            return false;
        }

    }

    private class ProfileImageListener implements AccountHeader.OnAccountHeaderProfileImageListener {

        @Override
        public boolean onProfileImageClick(View view, IProfile drawerProfile, boolean current) {
            ProfileDrawerItem item = (ProfileDrawerItem) drawerProfile;
            String username = item.getName().toString();
            Profile profile = mSettings.getProfile(username);
            if (current) {
                if (mLoginHelper.isLoggedIn()) {
                    UIUtils.toast("长按头像退出登录");
                } else {
                    showLoginDialog(mSettings.getUsername(), mSettings.getSecQuestion());
                }
            } else if (profile != null) {
                // No password is saved (#4), so switching asks for it; the current account stays until the login.
                showLoginDialog(profile.getUsername(), profile.getSecQuestion());
            }
            closeDrawer();
            expandAppBar();
            return true;
        }

        @Override
        public boolean onProfileImageLongClick(View view, IProfile drawerProfile, boolean current) {
            ProfileDrawerItem item = (ProfileDrawerItem) drawerProfile;
            final String username = item.getName().toString();
            if (mLoginHelper.isLoggedIn() && username.equalsIgnoreCase(mSettings.getUsername())) {
                showLogoutDialog();
            } else if (!current) {
                showRemoveProfileDialog(username);
            } else {
                showLoginDialog();
            }
            closeDrawer();
            return true;
        }
    }

    public void doLoginProgress() {
        BackgroundTasks.EXECUTOR.execute(() -> {
            mLoginHelper.login(true);
        });
    }

    private void showRemoveProfileDialog(String username) {
        AlertDialog dialog = new AlertDialog.Builder(MainFrameActivity.this)
                .setTitle("清除登录信息？")
                .setMessage("确认清除用户 <" + username + "> 的登录信息？\n")
                .setPositiveButton(getResources().getString(android.R.string.ok),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                mSettings.removeProfile(username);
                                updateAccountHeader();
                                UIUtils.toast("<" + username + "> 登录信息已经清除");
                            }
                        })
                .setNegativeButton(getResources().getString(android.R.string.cancel),
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                            }
                        })
                .create();
        dialog.show();
    }

    private void showLogoutDialog() {
        AlertDialog dialog = new AlertDialog.Builder(MainFrameActivity.this)
                .setTitle("退出登录？")
                .setMessage("退出当前登录用户 <" + mSettings.getUsername() + "> ？\n")
                .setPositiveButton("退出",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                logout(mSettings.getUsername(), false);
                            }
                        })
                .setNegativeButton("取消",
                        new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                            }
                        })
                .setNeutralButton("退出并清除登录信息", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        logout(mSettings.getUsername(), true);
                    }
                }).create();
        dialog.show();
    }

    private void logout(final String username, boolean removeProfile) {
        HiProgressDialog progressDialog = HiProgressDialog.show(MainFrameActivity.this, "正在退出...");
        mLoginHelper.logout();
        if (mNotiificationFab != null)
            mNotiificationFab.hide();

        String message = "已退出登录";
        if (removeProfile) {
            mSettings.removeProfile(username);
            message += "并清除登录信息";
        }

        updateAccountHeader();

        Fragment fragment = getSupportFragmentManager().findFragmentById(R.id.main_frame_container);
        if (fragment != null && fragment instanceof ThreadListFragment) {
            ((ThreadListFragment) fragment).enterNotLoginState();
        }

        progressDialog.dismiss(message);
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                showLoginDialog();
            }
        }, 1000);
    }

    private class NetworkStateReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            HiSettingsHelper.updateMobileNetworkStatus(context);
            // Another network may resolve the forum's hosts differently (TD-30).
            mCachedDns.clearCache();
            mNetworkReady.send();
        }
    }

    public void updateDrawerBadge() {
        int smsCount = mNotiHelper.getCurrentNotification().getSmsCount();
        int threadCount = mNotiHelper.getCurrentNotification().getThreadCount();
        int threadNotifyIndex = mDrawer.getPosition(Constants.DRAWER_THREADNOTIFY);
        if (threadNotifyIndex != -1) {
            PrimaryDrawerItem drawerItem = (PrimaryDrawerItem) mDrawer.getDrawerItem(Constants.DRAWER_THREADNOTIFY);
            if (threadCount > 0) {
                drawerItem.withBadgeStyle(new BadgeStyle().withTextColor(Color.WHITE).withColorRes(R.color.md_red_700));
                mDrawer.updateBadge(Constants.DRAWER_THREADNOTIFY, new StringHolder(threadCount + ""));
            } else {
                drawerItem.withBadgeStyle(new BadgeStyle().withTextColor(Color.WHITE).withColorRes(R.color.background_grey));
                mDrawer.updateBadge(Constants.DRAWER_THREADNOTIFY, new StringHolder("0"));
            }
        }
        int smsNotifyIndex = mDrawer.getPosition(Constants.DRAWER_SMS);
        if (smsNotifyIndex != -1) {
            PrimaryDrawerItem drawerItem = (PrimaryDrawerItem) mDrawer.getDrawerItem(Constants.DRAWER_SMS);
            if (smsCount > 0) {
                drawerItem.withBadgeStyle(new BadgeStyle().withTextColor(Color.WHITE).withColorRes(R.color.md_red_700));
                mDrawer.updateBadge(Constants.DRAWER_SMS, new StringHolder(smsCount + ""));
            } else {
                drawerItem.withBadgeStyle(new BadgeStyle().withTextColor(Color.WHITE).withColorRes(R.color.background_grey));
                mDrawer.updateBadge(Constants.DRAWER_SMS, new StringHolder("0"));
            }
        }
    }

    void setDrawerSelection(int forumId) {
        if (mDrawer != null && !mDrawer.isDrawerOpen()) {
            int position = mDrawer.getPosition(forumId);
            if (mDrawer.getCurrentSelectedPosition() != position)
                mDrawer.setSelectionAtPosition(position, false);
        }
    }

    public void setActionBarDisplayHomeAsUpEnabled(boolean showHomeAsUp) {
        if (showHomeAsUp) {
            mDrawer.getActionBarDrawerToggle().setDrawerIndicatorEnabled(false);
            if (getSupportActionBar() != null)
                getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        } else {
            if (getSupportActionBar() != null)
                getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            mDrawer.getActionBarDrawerToggle().setDrawerIndicatorEnabled(true);
        }
    }

    void syncActionBarState() {
        if (mDrawer != null)
            mDrawer.getActionBarDrawerToggle().syncState();
    }

    private void closeDrawer() {
        if (mDrawer != null && mDrawer.isDrawerOpen())
            mDrawer.closeDrawer();
    }

    public void recreateActivity() {
        HiUtils.updateBaseUrls(mSettings);
        //avoid “RuntimeException: Performing pause of activity that is not resumed”
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    UIUtils.setLightDarkThemeMode(mSettings);
                    getWindow().setWindowAnimations(R.style.ThemeTransitionAnimation);
                    recreate();
                } catch (Exception e) {
                    Utils.restartActivity(MainFrameActivity.this);
                }
            }
        }, 5);
    }

    private void onLoginEvent(LoginEvent event) {

        mLoginHelper.getEvents().take(event);

        if (event.mStatus == Constants.STATUS_IN_PROGRESS) {
            if (event.mManual) {
                if (mLoginProgressDialog == null || !mLoginProgressDialog.isShowing()) {
                    final String username = mSettings.getUsername();
                    mLoginProgressDialog = HiProgressDialog.show(this, "<" + username + "> 正在登录...");
                }
            }
        } else if (event.mStatus == Constants.STATUS_SUCCESS) {
            if (event.mManual)
                UIUtils.toast("登录成功");
            Fragment fg = getSupportFragmentManager().findFragmentByTag(ThreadListFragment.class.getName());
            if (fg instanceof ThreadListFragment) {
                fg.setHasOptionsMenu(true);
                invalidateOptionsMenu();
                if (event.mManual)
                    ((ThreadListFragment) fg).onRefresh();
            }
            updateAccountHeader();
            dismissLoginDialog();
            if (mLoginProgressDialog != null && mLoginProgressDialog.isShowing()) {
                mLoginProgressDialog.dismiss();
            }
            mTaskHelper.runDailyTask(true);
        } else if (event.mStatus == Constants.STATUS_FAIL_RELOGIN) {
            // The session ended and no password is kept (#4).
            updateAccountHeader();
            UIUtils.toast(event.mMessage);
            showLoginDialog(mSettings.getUsername(), mSettings.getSecQuestion());
        } else {
            String username = mSettings.getUsername();
            if (event.mStatus == Constants.STATUS_FAIL_ABORT) {
                mSettings.removeProfile(username);
                mSettings.setUsername("");
                mSettings.setPassword("");
                mSettings.setSecQuestion("");
                mSettings.setSecAnswer("");
            }
            updateAccountHeader();
            if (mLoginProgressDialog != null && mLoginProgressDialog.isShowing()) {
                mLoginProgressDialog.dismissError(event.mMessage);
            } else {
                UIUtils.errorSnack(getRootView(), event.mMessage, "");
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String permissions[], @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        switch (requestCode) {
            case PERMISSIONS_REQUEST_CODE_STORAGE: {
                // If request is cancelled, the result arrays are empty.
                if (grantResults.length > 0
                        && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                    UIUtils.toast("授权成功");
                }
                break;
            }
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !sNotiPermissionAsked
                && mSettings.isNotiTaskEnabled()
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            sNotiPermissionAsked = true;
            mRequestNotiPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        }
    }

    public void showLoginDialog() {
        showLoginDialog("", "");
    }

    /** The login dialog, with {@code username} and its security question filled in. */
    public void showLoginDialog(String username, String secQuestion) {
        if (mLoginDialog == null || !mLoginDialog.isShowing()) {
            mLoginDialog = new LoginDialog(this, mSettings, mLoginHelper, this::doLoginProgress);
            mLoginDialog.setAccount(username, secQuestion);
            mLoginDialog.setTitle("用户登录");
            mLoginDialog.show();
        }
    }

    public void dismissLoginDialog() {
        if (mLoginDialog != null) {
            if (mLoginDialog.isShowing())
                mLoginDialog.dismiss();
            mLoginDialog = null;
        }
    }

    private ProfileDrawerItem[] getProfileDrawerItems() {
        List<ProfileDrawerItem> profileDrawerItems = new ArrayList<>();
        Profile activeProfile;
        if (mLoginHelper.isLoggedIn()) {
            String username = mSettings.getUsername();
            activeProfile = mSettings.getProfile(username);
            if (activeProfile == null) {
                mSettings.saveCurrentProfile();
                activeProfile = mSettings.getProfile(username);
            }
            if (activeProfile != null) {
                profileDrawerItems.add(
                        new ProfileDrawerItem()
                                .withName(activeProfile.getUsername())
                                .withEmail("UID:" + activeProfile.getUid())
                                .withIcon(HiUtils.getAvatarUrlByUid(activeProfile.getUid()))
                );
            } else {
                //shouldn't happend
                profileDrawerItems.add(
                        new ProfileDrawerItem()
                                .withName(mSettings.getUsername())
                                .withEmail("UID:" + mSettings.getUid())
                                .withIcon(HiUtils.getAvatarUrlByUid(mSettings.getUid()))
                );
            }
        } else {
            profileDrawerItems.add(
                    new ProfileDrawerItem()
                            .withName("<未登录>")
                            .withEmail("")
                            .withIcon(GlideHelper.DEFAULT_AVATAR_FILE != null ? GlideHelper.DEFAULT_AVATAR_FILE.getAbsolutePath() : "")
            );
        }
        if (!ACCOUNT_SWITCHING) {
            return profileDrawerItems.toArray(new ProfileDrawerItem[0]);
        }
        Map<String, Profile> profiles = mSettings.getProfiles();
        ProfileComparator comparator = new ProfileComparator(mSettings.getProfiles());
        TreeMap<String, Profile> sortedProfiles = new TreeMap<>(comparator);
        sortedProfiles.putAll(profiles);
        for (Profile profile : sortedProfiles.values()) {
            if (!profile.getUsername().equalsIgnoreCase(mSettings.getUsername())) {
                profileDrawerItems.add(
                        new ProfileDrawerItem()
                                .withName(profile.getUsername())
                                .withEmail("UID:" + profile.getUid())
                                .withIcon(HiUtils.getAvatarUrlByUid(profile.getUid()))
                );
            }
        }
        return profileDrawerItems.toArray(new ProfileDrawerItem[0]);
    }


    public void showThemeSettingsDialog() {
        final LayoutInflater inflater = (LayoutInflater) getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        final View view = inflater.inflate(R.layout.dialog_theme_setting, null);

        final BottomSheetDialog dialog = new ThemeSettingDialog(this, mSettings);

        dialog.setContentView(view);
        dialog.show();
    }

    private void showFontSettingDialog() {
        final LayoutInflater inflater = (LayoutInflater) getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        final View view = inflater.inflate(R.layout.dialog_thread_font_size, null);

        final ValueChagerView titleSizeValueChanger = view.findViewById(R.id.title_size_value_changer);
        final ValueChagerView postSizeValueChanger = view.findViewById(R.id.post_size_value_changer);
        final ValueChagerView postSpacingValueChanger = view.findViewById(R.id.post_spacing_value_changer);
        final TextView sampleTitleTextView = view.findViewById(R.id.tv_sample_title_text);
        final TextView samplePostTextView = view.findViewById(R.id.tv_sample_post_text);

        sampleTitleTextView.setTextSize(mSettings.getTitleTextSize());
        samplePostTextView.setTextSize(mSettings.getPostTextSize());
        UIUtils.setLineSpacing(samplePostTextView, mSettings);

        Fragment fragment = getSupportFragmentManager().findFragmentById(R.id.main_frame_container);

        titleSizeValueChanger.setCurrentValue(mSettings.getTitleTextSizeAdj());
        titleSizeValueChanger.setOnChangeListener(new ValueChagerView.OnChangeListener() {
            @Override
            public void onChange(int currentValue) {
                mSettings.setTitleTextSizeAdj(currentValue);
                sampleTitleTextView.setTextSize(mSettings.getTitleTextSize());
                if (fragment instanceof ThreadListFragment)
                    ((ThreadListFragment) fragment).notifyDataChanged();
            }
        });

        postSizeValueChanger.setCurrentValue(mSettings.getPostTextSizeAdj());
        postSizeValueChanger.setOnChangeListener(new ValueChagerView.OnChangeListener() {
            @Override
            public void onChange(int currentValue) {
                mSettings.setPostTextSizeAdj(currentValue);
                samplePostTextView.setTextSize(mSettings.getPostTextSize());
                UIUtils.setLineSpacing(samplePostTextView, mSettings);
                if (fragment instanceof ThreadListFragment)
                    ((ThreadListFragment) fragment).notifyDataChanged();
            }
        });

        postSpacingValueChanger.setCurrentValue(mSettings.getPostLineSpacing());
        postSpacingValueChanger.setOnChangeListener(new ValueChagerView.OnChangeListener() {
            @Override
            public void onChange(int currentValue) {
                mSettings.setPostLineSpacing(currentValue);
                UIUtils.setLineSpacing(samplePostTextView, mSettings);
                if (fragment instanceof ThreadListFragment)
                    ((ThreadListFragment) fragment).notifyDataChanged();
            }
        });

        final BottomSheetDialog dialog = new BottomDialog(this);
        dialog.setContentView(view);
        BottomSheetBehavior mBehavior = BottomSheetBehavior.from((View) view.getParent());
        mBehavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        dialog.show();
    }

}
