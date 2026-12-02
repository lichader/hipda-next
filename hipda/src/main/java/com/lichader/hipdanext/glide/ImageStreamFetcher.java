package com.lichader.hipdanext.glide;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;
import com.bumptech.glide.load.model.GlideUrl;
import com.bumptech.glide.util.ContentLengthInputStream;

import com.lichader.hipdanext.okhttp.OkHttpHelper;
import com.lichader.hipdanext.utils.HiUtils;

import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

import androidx.annotation.NonNull;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * From glide-okhttp-integration-1.3.1.jar
 * Fetches an {@link InputStream} using the okhttp library.
 */
public class ImageStreamFetcher implements DataFetcher<InputStream> {
    private final OkHttpClient client;
    private final GlideUrl url;
    private InputStream stream;
    private ResponseBody responseBody;
    // The request in flight, for cancel(), which Glide calls from another thread (TD-26).
    private volatile Call call;

    private String stringUrl;

    public ImageStreamFetcher(OkHttpClient client, GlideUrl url) {
        this.client = client;
        this.url = url;
        stringUrl = url.toStringUrl();
    }

    @NonNull
    @Override
    public Class<InputStream> getDataClass() {
        return InputStream.class;
    }

    @NonNull
    @Override
    public DataSource getDataSource() {
        return DataSource.REMOTE;
    }

    @Override
    public void loadData(Priority priority, DataCallback<? super InputStream> callback) {
        Request request = getRequest();
        try {
            call = client.newCall(request);
            Response response = call.execute();
            responseBody = response.body();
            if (!response.isSuccessful()) {
                throw new IOException(OkHttpHelper.ERROR_CODE_PREFIX + response.code());
            }
            long contentLength = responseBody.contentLength();
            stream = ContentLengthInputStream.obtain(responseBody.byteStream(), contentLength);
            callback.onDataReady(stream);
        } catch (Exception e) {
            callback.onLoadFailed(e);
        }
    }

    /**
     * {@code url} over HTTPS if it is on the forum, which allows no plain HTTP
     * (network_security_config.xml); old posts still link some forum images over HTTP (TD-05).
     */
    static String forumOverHttps(String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        if (parsed == null || parsed.isHttps())
            return url;
        String host = parsed.host();
        if (!host.equals(HiUtils.CookieDomain) && !host.endsWith("." + HiUtils.CookieDomain))
            return url;
        return parsed.newBuilder().scheme("https").build().toString();
    }

    private Request getRequest() {
        Request.Builder requestBuilder = new Request.Builder()
                .url(forumOverHttps(stringUrl));

        for (Map.Entry<String, String> headerEntry : url.getHeaders().entrySet()) {
            String key = headerEntry.getKey();
            requestBuilder.addHeader(key, headerEntry.getValue());
        }

        //hack, replace User-Agent
        if (stringUrl.contains("." + HiUtils.CookieDomain + "/")) {
            requestBuilder.removeHeader("User-Agent");
            requestBuilder.header("User-Agent", HiUtils.getUserAgent());
        }

        return requestBuilder.build();
    }

    @Override
    public void cleanup() {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException e) {
                // Ignored
            }
        }
        if (responseBody != null) {
            responseBody.close();
        }
    }

    /** Stops the download when Glide no longer needs it, for example when its view went away. */
    @Override
    public void cancel() {
        Call c = call;
        if (c != null)
            c.cancel();
    }
}
