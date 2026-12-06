package com.lichader.hipdanext.okhttp;

import java.net.CookieStore;
import java.net.HttpCookie;
import java.util.List;

import javax.inject.Inject;
import javax.inject.Singleton;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;

/**
 * The forum session's cookies, and the timeouts and cache directory the app's HTTP clients share.
 * Forum requests go through the {@code :forum} module.
 */
@Singleton
public class OkHttpHelper {

    public final static int CONNECT_TIMEOUT_SECS = 10;
    public final static int READ_TIMEOUT_SECS = 10;
    public final static int WRITE_TIMEOUT_SECS = 30;

    public final static String CACHE_DIR_NAME = "okhttp";

    public static final String ERROR_CODE_PREFIX = "Unexpected code ";

    private final OkHttpClient mClient;
    private final CookieStore mCookiestore;

    @Inject
    public OkHttpHelper(OkHttpClient client, CookieStore cookieStore) {
        mClient = client;
        mCookiestore = cookieStore;
    }

    public OkHttpClient getClient() {
        return mClient;
    }

    public void clearCookies() {
        if (mCookiestore != null)
            mCookiestore.removeAll();
    }

    public boolean hasAuthCookie() {
        List<HttpCookie> cookies = mCookiestore.getCookies();
        for (HttpCookie cookie : cookies) {
            if ("cdb_auth".equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }

    /** The forum's login cookie as the store would send it to {@code url}, by its host; null if none. */
    public String getAuthCookie(String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null)
            return null;
        for (HttpCookie cookie : mCookiestore.get(parsed.uri())) {
            if ("cdb_auth".equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}
