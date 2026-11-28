package com.lichader.hipdanext.ui.widget;

import android.content.Intent;
import android.graphics.Point;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import com.lichader.hipdanext.glide.ImageLoader;
import com.lichader.hipdanext.R;
import com.lichader.hipdanext.bean.ContentImg;
import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.cache.ImageContainer;
import com.lichader.hipdanext.cache.ImageInfo;
import com.lichader.hipdanext.glide.GifTransformation;
import com.lichader.hipdanext.ui.ImageViewerActivity;
import com.lichader.hipdanext.utils.UIUtils;
import com.lichader.hipdanext.utils.Utils;

import java.util.ArrayList;

import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.app.ActivityCompat;
import androidx.core.app.ActivityOptionsCompat;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;

public class ThreadImageLayout extends BaseImageLayout {

    private FragmentActivity mActivity;
    private TextView mTextView;

    private boolean mIsThumb;
    private int mImageIndex;
    private ArrayList<ContentImg> mImages;

    private final HiSettingsHelper mSettings;

    public ThreadImageLayout(FragmentActivity activity, HiSettingsHelper settings, ImageLoader imageLoader,
                             ContentImg contentImg, ArrayList<ContentImg> images, boolean isThumb) {
        super(activity, imageLoader);
        mSettings = settings;

        mActivity = activity;
        mRequestManager = Glide.with(mActivity);
        mContentImg = contentImg;
        mImages = images;
        mIsThumb = isThumb;
        mUrl = isThumb ? contentImg.getThumbUrl() : contentImg.getContent();
        mImageIndex = contentImg.getIndexInPage();

        mImageView = new AppCompatImageView(getContext());
        mImageView.setImageDrawable(ContextCompat.getDrawable(getContext(), R.drawable.quote_background));
        addView(mImageView, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);

        mProgressBar = new DownloadProgressBar(getContext());
        int progressbarWidth = Utils.dpToPx(45);
        RelativeLayout.LayoutParams pbLayoutParams = new RelativeLayout.LayoutParams(progressbarWidth, progressbarWidth);
        pbLayoutParams.addRule(RelativeLayout.CENTER_IN_PARENT, RelativeLayout.TRUE);
        mProgressBar.setCancelable(false);
        mProgressBar.setVisibility(GONE);
        mProgressBar.setFinishIcon(ContextCompat.getDrawable(getContext(), R.drawable.ic_action_play));
        addView(mProgressBar, pbLayoutParams);

        mTextView = new TextView(getContext());
        RelativeLayout.LayoutParams tvLayoutParams
                = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tvLayoutParams.bottomMargin = Utils.dpToPx(16);
        tvLayoutParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM, RelativeLayout.TRUE);
        tvLayoutParams.addRule(RelativeLayout.CENTER_HORIZONTAL, RelativeLayout.TRUE);
        if (mContentImg.getFileSize() > 0) {
            mTextView.setVisibility(View.VISIBLE);
            if (mIsThumb)
                mTextView.setText(Utils.toSizeText(mContentImg.getFileSize()) + "↑");
            else
                mTextView.setText(Utils.toSizeText(mContentImg.getFileSize()));
        } else {
            mTextView.setVisibility(GONE);
        }
        addView(mTextView, tvLayoutParams);

        doLayout();

        setOnClickListener(view -> {
            ImageInfo imageInfo = ImageContainer.getImageInfo(mUrl);
            if (imageInfo.isSuccess()) {
                if (imageInfo.isGif()) {
                    playGif();
                } else {
                    startImageGallery();
                }
            } else if (imageInfo.isFail() || imageInfo.isIdle()) {
                fetchImage(true);
            }
        });

        setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                ImageInfo imageInfo = ImageContainer.getImageInfo(mUrl);
                if (imageInfo.isFail()) {
                    UIUtils.showMessageDialog(getContext(), "错误信息", imageInfo.getMessage(), true);
                } else if (imageInfo.isSuccess()) {
                    showImageActionDialog();
                }
                return true;
            }
        });

    }

    @Override
    protected boolean isNetworkFetch() {
        return mSettings.isImageLoadable(mContentImg.getFileSize(), mIsThumb);
    }

    private void doLayout() {
        ImageInfo imageInfo = ImageContainer.getImageInfo(mUrl);
        if (imageInfo.isSuccess()) {
            LinearLayout.LayoutParams params
                    = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, imageInfo.getViewHeight());
            setLayoutParams(params);
        } else {
            int margin = Utils.dpToPx(1);
            LinearLayout.LayoutParams params
                    = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Utils.dpToPx(150));
            params.setMargins(0, margin, 0, margin);
            setLayoutParams(params);
        }
    }

    @Override
    protected void displayImage() {
        ImageInfo imageInfo = ImageContainer.getImageInfo(mUrl);
        mTextView.setVisibility(GONE);
        if (imageInfo.isGif()) {
            if (mProgressBar.getVisibility() != VISIBLE)
                mProgressBar.setVisibility(VISIBLE);
            mProgressBar.setFinish();
        } else {
            mProgressBar.setVisibility(View.GONE);
        }

        doLayout();

        if (imageInfo.isGif()) {
            mRequestManager
                    .asBitmap()
                    .load(mUrl)
                    .override(imageInfo.getBitmapWidth(), imageInfo.getBitmapHeight())
                    .transform(new GifTransformation())
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(mImageView);
        } else {
            mRequestManager
                    .asBitmap()
                    .load(mUrl)
                    .override(imageInfo.getBitmapWidth(), imageInfo.getBitmapHeight())
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(mImageView);
        }
    }

    private void showImageActionDialog() {
        SimplePopupMenu popupMenu = new SimplePopupMenu(getContext());
        popupMenu.add("save", getResources().getString(R.string.action_save),
                new AdapterView.OnItemClickListener() {
                    @Override
                    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                        UIUtils.saveImage(mActivity, UIUtils.getSnackView(mActivity), mContentImg.getContent(), mImageLoader);
                    }
                });
        popupMenu.add("share", getResources().getString(R.string.action_share),
                new AdapterView.OnItemClickListener() {
                    @Override
                    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                        UIUtils.shareImage(mActivity, UIUtils.getSnackView(mActivity), mUrl, mImageLoader);
                    }
                });
        popupMenu.add("gallery", getResources().getString(R.string.action_image_gallery),
                new AdapterView.OnItemClickListener() {
                    @Override
                    public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                        startImageGallery();
                    }
                });
        popupMenu.show();
    }

    private void startImageGallery() {
        stopGif();
        if (mImages.size() > 0) {
            Point globalOffset = new Point();
            mImageView.getGlobalVisibleRect(new Rect(), globalOffset);

            ImageInfo imageInfo = ImageContainer.getImageInfo(mUrl);

            int x = globalOffset.x;
            int y = globalOffset.y;
            int w = mImageView.getMeasuredWidth();
            int h = mImageView.getMeasuredHeight();

            int bitmapWidth = Math.round((float) imageInfo.getBitmapWidth() * imageInfo.getViewHeight() / imageInfo.getBitmapHeight());
            if (bitmapWidth > w)
                bitmapWidth = w;

            int bitmapX = x + (w - bitmapWidth) / 2;
            Rect rect = new Rect(bitmapX, y, bitmapX + bitmapWidth, y + h);

            int screenWidth = UIUtils.getScreenWidth(getContext());
            int screenHeight = UIUtils.getScreenHeight(getContext());

            int startWidth = bitmapWidth;
            int startHeight = Math.round((float) startWidth / screenWidth * screenHeight);

            int imageCenterY = y + h / 2;
            int newActivityY = imageCenterY - startHeight / 2;
            int startX = bitmapX - x;
            int startY = newActivityY - y;

            Intent intent = new Intent(getContext(), ImageViewerActivity.class);
            ActivityOptionsCompat options = ActivityOptionsCompat.
                    makeScaleUpAnimation(mImageView, startX, startY, startWidth, startHeight);
            intent.putExtra(ImageViewerActivity.KEY_IMAGE_INDEX, mImageIndex);
            intent.putExtra(ImageViewerActivity.KEY_ORI_IMAGE_RECT, rect);
            intent.putParcelableArrayListExtra(ImageViewerActivity.KEY_IMAGES, mImages);
            ActivityCompat.startActivity(getContext(), intent, options.toBundle());
        }
    }

}