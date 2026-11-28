package com.lichader.hipdanext.ui.adapter;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import com.lichader.hipdanext.glide.ImageLoader;
import com.lichader.hipdanext.bean.ContentImg;
import com.lichader.hipdanext.cache.ImageContainer;
import com.lichader.hipdanext.cache.ImageInfo;
import com.lichader.hipdanext.glide.GlideHelper;
import com.lichader.hipdanext.ui.widget.ImageViewerLayout;

import java.util.List;

import androidx.viewpager.widget.PagerAdapter;

/**
 * adapter for image gallery
 */
public class ImageViewerAdapter extends PagerAdapter {

    private List<ContentImg> mImages;
    private Activity mActivity;

    private boolean mFirstShow = true;

    private final ImageLoader mImageLoader;

    public ImageViewerAdapter(Activity activity, ImageLoader imageLoader, List<ContentImg> images) {
        mActivity = activity;
        mImageLoader = imageLoader;
        mImages = images;
    }

    @Override
    public int getCount() {
        return mImages != null ? mImages.size() : 0;
    }

    @Override
    public boolean isViewFromObject(View view, Object object) {
        return view == object;
    }

    @Override
    public Object instantiateItem(ViewGroup container, int position) {

        final ContentImg contentImg = mImages.get(position);
        final String imageUrl = contentImg.getContent();
        ImageInfo imageInfo = ImageContainer.getImageInfo(imageUrl);

        final ImageViewerLayout imageLayout = new ImageViewerLayout(mActivity, mImageLoader, contentImg);
        imageLayout.setTag(position);

        //ScaleImageView has about 100ms delay, so show image with normal ImageView first
        if (mFirstShow) {
            mFirstShow = false;
            if (!imageInfo.isGif() && GlideHelper.isOkToLoad(mActivity)) {
                ImageInfo thumbInfo = ImageContainer.getImageInfo(contentImg.getThumbUrl());
                ImageInfo info = thumbInfo.isSuccess() ? thumbInfo : imageInfo;
                //load argument must match ThreadDetailFragment to hit memory cache
                if (info.isSuccess()) {
                    Glide.with(mActivity)
                            .asBitmap()
                            .load(info.getUrl())
                            .override(info.getBitmapWidth(), info.getBitmapHeight())
                            .diskCacheStrategy(DiskCacheStrategy.ALL)
                            .into(imageLayout.getImageView());
                }
            }
        }

        container.addView(imageLayout);
        return imageLayout;
    }

    @Override
    public void destroyItem(ViewGroup container, int position, Object object) {
        ImageViewerLayout imageLayout = (ImageViewerLayout) object;
        container.removeView(imageLayout);
    }

}
