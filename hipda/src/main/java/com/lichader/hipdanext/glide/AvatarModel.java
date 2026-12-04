package com.lichader.hipdanext.glide;

import java.util.HashMap;
import java.util.Map;

public class AvatarModel {

    private static final Map<String, String> AVATAR_CACHE_KEYS = new HashMap<>();

    final private String mUrl;
    final private boolean mDefaultWhenMissing;

    public AvatarModel(String url) {
        this(url, true);
    }

    /**
     * With {@code defaultWhenMissing} false, a user without an avatar fails the load instead of getting the default
     * picture, so the screen can draw its own in its place.
     */
    public AvatarModel(String url, boolean defaultWhenMissing) {
        String cacheKey = AVATAR_CACHE_KEYS.get(url);
        if (cacheKey != null) {
            url = url + "?" + cacheKey;
        }
        mUrl = url;
        mDefaultWhenMissing = defaultWhenMissing;
    }

    public String getUrl() {
        return mUrl;
    }

    public boolean isDefaultWhenMissing() {
        return mDefaultWhenMissing;
    }

    // The two kinds of request get different results for a missing avatar, so Glide's caches keep them apart.
    @Override
    public String toString() {
        return mDefaultWhenMissing ? mUrl : mUrl + "#no-default";
    }

    @Override
    public int hashCode() {
        return 31 * mUrl.hashCode() + (mDefaultWhenMissing ? 1 : 0);
    }

    @Override
    public boolean equals(Object o) {
        if (o instanceof AvatarModel) {
            AvatarModel other = (AvatarModel) o;
            return mUrl.equals(other.getUrl()) && mDefaultWhenMissing == other.isDefaultWhenMissing();
        }
        return false;
    }

    static void markClearCache(String url) {
        AVATAR_CACHE_KEYS.put(url, System.currentTimeMillis() + "");
    }

}
