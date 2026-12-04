package com.lichader.hipdanext.ui.setting;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.app.ActivityCompat;
import androidx.core.app.ActivityOptionsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.lichader.hipdanext.BuildConfig;
import com.lichader.hipdanext.R;
import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.data.feedback.CrashLogs;
import com.lichader.hipdanext.data.update.UpdateCheck;
import com.lichader.hipdanext.data.update.UpdateInstallException;
import com.lichader.hipdanext.data.update.UpdateManifest;
import com.lichader.hipdanext.data.update.UpdateNote;
import com.lichader.hipdanext.data.update.UpdateSettings;
import com.lichader.hipdanext.glide.GlideHelper;
import com.lichader.hipdanext.service.NotiWorker;
import com.lichader.hipdanext.service.UpdateCheckWorker;
import com.lichader.hipdanext.ui.FlowObservers;
import com.lichader.hipdanext.ui.HiApplication;
import com.lichader.hipdanext.ui.SettingActivity;
import com.lichader.hipdanext.ui.feedback.FeedbackDialogs;
import com.lichader.hipdanext.utils.Constants;
import com.lichader.hipdanext.utils.UIUtils;
import com.lichader.hipdanext.utils.Utils;

import java.util.Date;
import java.util.List;
import java.util.Set;

import javax.inject.Inject;

import dagger.hilt.android.AndroidEntryPoint;

/**
 * main setting fragment
 */
@AndroidEntryPoint
public class SettingMainFragment extends BaseSettingFragment {

    /** An argument that makes the screen check for an update at once, as the update notification does. */
    public static final String EXTRA_CHECK_UPDATE = "check_update";
    private static final int MAX_UPDATE_NOTES_SHOWN = 20;

    /** The 意见反馈 entry (docs/feedback.md). */
    static final String KEY_FEEDBACK = "PERF_FEEDBACK";

    @Inject
    UpdateSettings mUpdateSettings;
    @Inject
    CrashLogs mCrashLogs;
    private UpdateViewModel mUpdateViewModel;
    private AlertDialog mDownloadDialog;
    // Returns from the system setting that lets HiPDA Next install apps.
    private final ActivityResultLauncher<Intent> mInstallPermission = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (mUpdateViewModel.canInstall()) {
                    mUpdateViewModel.resumeInstall();
                } else {
                    UIUtils.toast("没有允许 HiPDA Next 安装应用，无法更新");
                }
            });

    private int mScreenOrietation;
    private List<Integer> mForums;
    private Set<String> mFreqMenus;
    private String mFont;
    static boolean mCacheCleared;
    private String mForumServer;
    private boolean mCircleAvatar;
    private boolean mNewMainScreen;
    private boolean mNotiTaskEnabled;

    private boolean mFirstResume = true;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.pref_main);

        bindPreferenceSummaryToValue();
        bindUpdatePreferences(savedInstanceState);
        findPreference(KEY_FEEDBACK).setOnPreferenceClickListener(preference -> {
            FeedbackDialogs.giveFeedback(requireContext(), mCrashLogs);
            return true;
        });
        // The main screen restarts as the one chosen when the user goes back to it.
        findPreference(HiSettingsHelper.PERF_NEW_MAIN_SCREEN).setOnPreferenceChangeListener((preference, newValue) -> {
            HiApplication.setSettingStatus(HiApplication.RESTART);
            return true;
        });

        // "nested_#" is the <Preference android:key="nested" android:persistent="false"/>
        for (int i = 1; i <= 5; i++) {
            final int screenKey = i;
            findPreference("nested_" + i).setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
                private long mLastClickTime;

                @Override
                public boolean onPreferenceClick(Preference preference) {
                    //avoid double click
                    long currentClickTime = System.currentTimeMillis();
                    long elapsedTime = currentClickTime - mLastClickTime;
                    mLastClickTime = currentClickTime;
                    if (elapsedTime <= Constants.MIN_CLICK_INTERVAL)
                        return true;

                    Intent intent = new Intent(getActivity(), SettingActivity.class);
                    intent.putExtra(SettingNestedFragment.TAG_KEY, screenKey);
                    ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(getActivity(), R.anim.slide_in_right, 0);
                    ActivityCompat.startActivity(getActivity(), intent, options.toBundle());
                    return true;
                }
            });
        }

        mScreenOrietation = mSettings.getScreenOrietation();
        mForums = mSettings.getForums();
        mFreqMenus = mSettings.getFreqMenus();
        mFont = mSettings.getFont();
        mForumServer = mSettings.getForumServer();
        mCircleAvatar = mSettings.isCircleAvatar();
        mNewMainScreen = mSettings.isNewMainScreen();
        mNotiTaskEnabled = mSettings.isNotiTaskEnabled();

        setActionBarTitle(R.string.title_fragment_settings);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!mFirstResume) {
            updateSettingStatus();
        } else {
            mFirstResume = false;
        }
    }

    @Override
    public void onDestroyView() {
        // The recreated screen shows the download again from the ViewModel.
        if (mDownloadDialog != null)
            mDownloadDialog.dismiss();
        mDownloadDialog = null;
        super.onDestroyView();
    }

    private void updateSettingStatus() {
        mSettings.reload();

        if (mSettings.isCircleAvatar() != mCircleAvatar)
            GlideHelper.initDefaultFiles(mSettings);

        if (mNotiTaskEnabled != mSettings.isNotiTaskEnabled()) {
            NotiWorker.scheduleOrCancelWork(requireContext().getApplicationContext(), mSettings);
        }

        if (mCacheCleared
                || !mSettings.getFont().equals(mFont)
                || mSettings.isNewMainScreen() != mNewMainScreen) {
            HiApplication.setSettingStatus(HiApplication.RESTART);
        } else if (mSettings.getScreenOrietation() != mScreenOrietation
                || !mSettings.getForums().equals(mForums)
                || !mSettings.getFreqMenus().equals(mFreqMenus)
                || !mSettings.getForumServer().equals(mForumServer)) {
            HiApplication.setSettingStatus(HiApplication.RECREATE);
        } else {
            HiApplication.setSettingStatus(HiApplication.RELOAD);
        }
    }

    private void bindPreferenceSummaryToValue() {
        Preference dialogPref = findPreference(HiSettingsHelper.PERF_ABOUT);

        dialogPref.setSummary(HiApplication.getAppVersion()
                + (Utils.isFromGooglePlay(getActivity()) ? " (Google Play)" : ""));
        dialogPref.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            public boolean onPreferenceClick(Preference preference) {

                Intent intent = new Intent(getActivity(), SettingActivity.class);
                intent.putExtra(AboutFragment.TAG_KEY, AboutFragment.TAG_KEY);
                ActivityOptionsCompat options = ActivityOptionsCompat.makeCustomAnimation(getActivity(), R.anim.slide_in_right, 0);
                ActivityCompat.startActivity(getActivity(), intent, options.toBundle());
                return true;
            }
        });
    }

    /** The 更新 group: 检查更新, 更新渠道 and 自动检查更新 (docs/update-channels.md). */
    private void bindUpdatePreferences(Bundle savedInstanceState) {
        mUpdateViewModel = new ViewModelProvider(this).get(UpdateViewModel.class);

        ListPreference channelPref = findPreference(UpdateSettings.KEY_CHANNEL);
        if (channelPref.getValue() == null)
            channelPref.setValue(mUpdateSettings.getChannel().getKey());
        channelPref.setSummaryProvider(ListPreference.SimpleSummaryProvider.getInstance());

        findPreference(UpdateSettings.KEY_AUTO_CHECK).setOnPreferenceChangeListener((preference, newValue) -> {
            UpdateCheckWorker.scheduleOrCancel(requireContext().getApplicationContext(), (Boolean) newValue);
            return true;
        });

        Preference checkPref = findPreference(UpdateSettings.KEY_CHECK);
        checkPref.setOnPreferenceClickListener(preference -> {
            mUpdateViewModel.check();
            return true;
        });
        FlowObservers.collect(this, mUpdateViewModel.getChecking(), checking -> showCheckSummary(checkPref, checking));
        FlowObservers.collect(this, mUpdateViewModel.getResults(), this::showUpdateResult);
        FlowObservers.collect(this, mUpdateViewModel.getDownload(), this::showDownload);
        FlowObservers.collect(this, mUpdateViewModel.getInstallFailures(), this::showInstallFailure);

        Bundle arguments = getArguments();
        if (savedInstanceState == null && arguments != null && arguments.getBoolean(EXTRA_CHECK_UPDATE))
            mUpdateViewModel.check();
    }

    private void showCheckSummary(Preference checkPref, boolean checking) {
        if (checking) {
            checkPref.setSummary("正在检查…");
            return;
        }
        String version = BuildConfig.VERSION_NAME;
        int metadata = version.indexOf('+');
        String summary = "当前版本 " + (metadata >= 0 ? version.substring(0, metadata) : version)
                + " (" + BuildConfig.VERSION_CODE + ")";
        if (BuildConfig.DEBUG) {
            summary += " · 调试版不检查更新";
        } else if (mUpdateSettings.getLastCheckMillis() > 0) {
            summary += " · 上次检查 " + Utils.formatDate(new Date(mUpdateSettings.getLastCheckMillis()), "MM-dd HH:mm");
        }
        checkPref.setSummary(summary);
    }

    private void showUpdateResult(UpdateCheck result) {
        if (result instanceof UpdateCheck.Available) {
            showUpdateDialog((UpdateCheck.Available) result);
            return;
        }
        String label = result.getChannel().getLabel();
        String message;
        if (result instanceof UpdateCheck.UpToDate) {
            message = "已是最新版本（" + label + " " + ((UpdateCheck.UpToDate) result).getManifest().getVersion() + "）";
        } else {
            switch (((UpdateCheck.Unavailable) result).getReason()) {
                case DEBUG_BUILD:
                    message = "调试版不检查更新";
                    break;
                case NOT_FOUND:
                    message = label + "暂时没有更新信息，请稍后再试";
                    break;
                case INVALID:
                    message = label + "的更新信息无效，请稍后再试";
                    break;
                default:
                    message = "无法连接 GitHub，请稍后再试";
            }
        }
        UIUtils.toast(message);
    }

    private void showUpdateDialog(UpdateCheck.Available available) {
        UpdateManifest manifest = available.getManifest();
        StringBuilder message = new StringBuilder()
                .append(available.getChannel().getLabel()).append(" ").append(manifest.getVersion())
                .append("（").append(Utils.toSizeText(manifest.getSize())).append("）");
        List<UpdateNote> notes = available.getNotes();
        if (!notes.isEmpty()) {
            message.append("\n");
            for (int i = 0; i < notes.size() && i < MAX_UPDATE_NOTES_SHOWN; i++)
                message.append("\n").append(notes.get(i).getText());
            if (notes.size() > MAX_UPDATE_NOTES_SHOWN)
                message.append("\n…");
        }
        new AlertDialog.Builder(requireContext())
                .setTitle("发现新版本")
                .setMessage(message)
                .setPositiveButton("下载并安装", (dialog, which) -> install(available))
                .setNegativeButton("以后再说", null)
                .show();
    }

    private void install(UpdateCheck.Available available) {
        if (mUpdateViewModel.install(available) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        // Android asks once whether HiPDA Next may install apps; the install carries on when the user comes back.
        UIUtils.toast("请允许 HiPDA Next 安装应用，然后返回");
        mInstallPermission.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + requireContext().getPackageName())));
    }

    private void showDownload(UpdateDownload download) {
        if (download == null) {
            if (mDownloadDialog != null)
                mDownloadDialog.dismiss();
            mDownloadDialog = null;
            return;
        }
        if (mDownloadDialog == null) {
            View view = getLayoutInflater().inflate(R.layout.dialog_update_download, null);
            mDownloadDialog = new AlertDialog.Builder(requireContext())
                    .setTitle("正在下载 " + download.getVersion())
                    .setView(view)
                    .setCancelable(false)
                    .setNegativeButton("取消", (dialog, which) -> mUpdateViewModel.cancelInstall())
                    .show();
        }
        ProgressBar progress = mDownloadDialog.findViewById(R.id.update_download_progress);
        TextView text = mDownloadDialog.findViewById(R.id.update_download_text);
        progress.setProgress((int) (download.getReceived() * 100 / download.getSize()));
        text.setText(getString(R.string.update_download_progress,
                Utils.toSizeText(download.getReceived()), Utils.toSizeText(download.getSize())));
    }

    private void showInstallFailure(UpdateInstallException.Reason reason) {
        switch (reason) {
            case MISMATCH:
                UIUtils.toast("下载的文件和更新信息不符，请稍后再试");
                break;
            case SIGNER:
                UIUtils.toast("更新的签名和已安装的应用不同，无法安装");
                break;
            case INSTALLER:
                UIUtils.toast("系统安装程序出错，请稍后再试");
                break;
            case NOT_FOUND:
                UIUtils.toast("更新文件暂时不在，请稍后再试");
                break;
            default:
                UIUtils.toast("下载失败，请稍后再试");
        }
    }

}
