package com.lichader.hipdanext.ui;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.iconics.IconicsDrawable;
import com.vanniktech.emoji.EmojiEditText;
import com.vanniktech.emoji.EmojiPopup;
import com.vanniktech.emoji.emoji.Emoji;
import com.vanniktech.emoji.listeners.OnEmojiClickedListener;
import com.vanniktech.emoji.listeners.OnEmojiPopupDismissListener;
import com.vanniktech.emoji.listeners.OnEmojiPopupShownListener;
import com.vanniktech.emoji.listeners.OnSoftKeyboardCloseListener;

import com.lichader.hipdanext.R;
import com.lichader.hipdanext.async.SmsPostListener;
import com.lichader.hipdanext.async.SmsSender;
import com.lichader.hipdanext.glide.GlideHelper;
import com.lichader.hipdanext.okhttp.OkHttpHelper;
import com.lichader.hipdanext.ui.widget.OnSingleClickListener;
import com.lichader.hipdanext.utils.UIUtils;
import com.lichader.hipdanext.utils.Utils;

import java.util.UUID;
import javax.inject.Inject;
import com.lichader.hipdanext.bean.HiSettingsHelper;

/**
 * a base fragment
 */
public abstract class BaseFragment extends Fragment {

    @Inject
    protected HiSettingsHelper mSettings;
    @Inject
    protected OkHttpHelper mOkHttpHelper;
    @Inject
    protected SmsSender mSmsSender;

    private static final String STATE_SESSION_ID = "base_fragment_session_id";

    public String mSessionId;
    protected EmojiPopup mEmojiPopup;
    protected Drawable mKeyboardDrawable;
    protected Drawable mFaceDrawable;
    protected FloatingActionButton mMainFab;
    protected FloatingActionButton mNotificationFab;

    protected void setActionBarTitle(CharSequence title) {
        if (getActivity() != null) {
            ActionBar actionBar = ((AppCompatActivity) getActivity()).getSupportActionBar();
            String t = Utils.nullToText(title);
            if (actionBar != null && !t.equals(actionBar.getTitle())) {
                actionBar.setTitle(t);
            }
        }
    }

    void setActionBarTitle(@StringRes int resId) {
        if (getActivity() != null) {
            ActionBar actionBar = ((AppCompatActivity) getActivity()).getSupportActionBar();
            if (actionBar != null)
                actionBar.setTitle(resId);
        }
    }

    protected void setActionBarSubtitle(CharSequence title) {
        if (getActivity() != null) {
            ActionBar actionBar = ((AppCompatActivity) getActivity()).getSupportActionBar();
            String t = Utils.nullToText(title);
            if (actionBar != null && !t.equals(actionBar.getTitle())) {
                actionBar.setSubtitle(t);
            }
        }
    }

    void setupFab() {
        if (getActivity() != null) {
            if (mMainFab != null) {
                mMainFab.setVisibility(View.GONE);
            }
            if (mNotificationFab != null) {
                mNotificationFab.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Fragments are not retained: Hilt fragments crash when they are, so a configuration
        // change creates a new instance. It keeps the session ID, which job results (sticky
        // events) and drafts are keyed by, so work started before the change still arrives.
        if (savedInstanceState != null) {
            mSessionId = savedInstanceState.getString(STATE_SESSION_ID);
        }
        if (mSessionId == null) {
            mSessionId = UUID.randomUUID().toString();
        }

        if (getActivity() instanceof BaseActivity) {
            BaseActivity activity = ((BaseActivity) getActivity());
            mMainFab = activity.getMainFab();
            mNotificationFab = activity.getNotificationFab();
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_SESSION_ID, mSessionId);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        if (getActivity() instanceof BaseActivity) {
            BaseActivity activity = ((BaseActivity) getActivity());
            if (activity != null) {
                mMainFab = activity.getMainFab();
                mNotificationFab = activity.getNotificationFab();
                setupFab();
            }
        }
    }

    @Override
    public void onDestroy() {
        if (mEmojiPopup != null) {
            // A configuration change recreates the screen, whose restored text still draws the
            // uploaded images' thumbnails: keep them until the screen goes.
            if (getActivity() != null && getActivity().isChangingConfigurations())
                mEmojiPopup.dismiss();
            else
                mEmojiPopup.cleanup();
        }
        super.onDestroy();
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        super.onCreateOptionsMenu(menu, inflater);
        setupFab();
    }

    public void scrollToTop() {
    }

    public void stopScroll() {
    }

    public void expandAppBar() {
        if (getActivity() instanceof BaseActivity) {
            ((BaseActivity) getActivity()).expandAppBar();
        }
    }

    @Nullable
    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return super.onCreateView(inflater, container, savedInstanceState);
    }

    @Override
    public void onDestroyView() {
        stopScroll();
        super.onDestroyView();
    }

    void showSendSmsDialog(final String uid, final String username, final SmsPostListener listener) {
        final LayoutInflater inflater = (LayoutInflater) getActivity().getSystemService(Context.LAYOUT_INFLATER_SERVICE);
        final View viewlayout = inflater.inflate(R.layout.dialog_send_sms, null);

        final EditText etSmsContent = viewlayout.findViewById(R.id.et_sms_content);
        final EditText etRecipient = viewlayout.findViewById(R.id.et_sms_receipient);
        final AlertDialog.Builder popDialog = new AlertDialog.Builder(getActivity());

        if (!TextUtils.isEmpty(uid)) {
            etRecipient.setVisibility(View.GONE);
        }

        popDialog.setTitle("发送短消息" + (!TextUtils.isEmpty(uid) ? "给 " + Utils.nullToText(username) : ""));
        popDialog.setView(viewlayout);
        popDialog.setPositiveButton("发送", null);
        popDialog.setNegativeButton("取消", null);
        final AlertDialog dialog = popDialog.create();

        if (etRecipient.getVisibility() == View.VISIBLE) {
            etRecipient.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {

                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    boolean textNeeded = (etRecipient.getVisibility() == View.VISIBLE && TextUtils.isEmpty(etRecipient.getText()))
                            || TextUtils.isEmpty(etSmsContent.getText());
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!textNeeded);
                }

                @Override
                public void afterTextChanged(Editable s) {

                }
            });
        }

        etSmsContent.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {

            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean textNeeded = (etRecipient.getVisibility() == View.VISIBLE && TextUtils.isEmpty(etRecipient.getText()))
                        || TextUtils.isEmpty(etSmsContent.getText());
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!textNeeded);
            }

            @Override
            public void afterTextChanged(Editable s) {

            }
        });

        dialog.show();

        Button theButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
        theButton.setOnClickListener(new OnSingleClickListener() {
            @Override
            public void onSingleClick(View v) {
                String recipient = username;
                String content = Utils.nullToText(etSmsContent.getText().toString()).trim();
                if (TextUtils.isEmpty(uid))
                    recipient = etRecipient.getText().toString().trim();

                if (TextUtils.isEmpty(uid) && TextUtils.isEmpty(recipient)) {
                    UIUtils.toast("请填写收件人");
                    return;
                }
                if (TextUtils.isEmpty(content)) {
                    UIUtils.toast("请填写内容");
                    return;
                }
                mSmsSender.send(uid, recipient, content, listener, dialog);
                UIUtils.hideSoftKeyboard(getActivity());
            }
        });

        theButton.setEnabled(false);
    }

    public boolean onBackPressed() {
        return false;
    }

    protected void setUpEmojiPopup(final EmojiEditText mEtContent, final ImageButton mIbEmojiSwitch) {
        if (mKeyboardDrawable == null) {
            mKeyboardDrawable = ContextCompat.getDrawable(getActivity(), R.drawable.outline_keyboard_alt_24);
            mKeyboardDrawable.setTint(Color.GRAY);
        }
        if (GlideHelper.getCurrentUserIcon(mSettings) == null) {
            mKeyboardDrawable = new IconicsDrawable(getActivity(), GoogleMaterial.Icon.gmd_tag_faces).sizeDp(28).color(Color.GRAY);
        } else {
            mFaceDrawable = GlideHelper.getCurrentUserIcon(mSettings);
        }

        mIbEmojiSwitch.setImageDrawable(mFaceDrawable);
        mIbEmojiSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                mEmojiPopup.toggle();
            }
        });

        mEtContent.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (mEmojiPopup.isShowing())
                    mEmojiPopup.dismiss();
            }
        });

        mEmojiPopup = ((BaseActivity) getActivity()).getEmojiBuilder()
                .setOnEmojiClickedListener(new OnEmojiClickedListener() {
                    @Override
                    public void onEmojiClicked(final Emoji emoji) {
                        mEtContent.requestFocus();
                    }
                }).setOnEmojiPopupShownListener(new OnEmojiPopupShownListener() {
                    @Override
                    public void onEmojiPopupShown() {
                        mIbEmojiSwitch.setImageDrawable(mKeyboardDrawable);
                    }
                }).setOnEmojiPopupDismissListener(new OnEmojiPopupDismissListener() {
                    @Override
                    public void onEmojiPopupDismiss() {
                        mIbEmojiSwitch.setImageDrawable(mFaceDrawable);
                    }
                }).setOnSoftKeyboardCloseListener(new OnSoftKeyboardCloseListener() {
                    @Override
                    public void onKeyboardClose() {
                        mEmojiPopup.dismiss();
                    }
                }).build(mEtContent);
    }

}
