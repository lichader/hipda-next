package com.lichader.hipdanext.glide;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;

import com.lichader.hipdanext.utils.HiUtils;
import com.lichader.hipdanext.utils.Logger;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import androidx.annotation.NonNull;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

public class AvatarStreamFetcher implements DataFetcher<InputStream> {
    private final OkHttpClient client;
    private ResponseBody responseBody;
    // The request in flight, for cancel(), which Glide calls from another thread (TD-26).
    private volatile Call call;
    // The stream handed to Glide, which leaves closing it to cleanup() (TD-29).
    private InputStream stream;

    private String stringUrl;
    private final boolean defaultWhenMissing;

    public AvatarStreamFetcher(OkHttpClient client, AvatarModel model) {
        this.client = client;
        this.stringUrl = model.getUrl();
        this.defaultWhenMissing = model.isDefaultWhenMissing();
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
        try {
            File f = GlideHelper.getAvatarFile(stringUrl);
            if (f == null) {
                throw new IOException("cannot get avatar file");
            }
            if (refetch(f)) {
                if (!f.exists() || f.delete()) {
                    Request request = getRequest();
                    call = client.newCall(request);
                    Response response = call.execute();
                    responseBody = response.body();

                    if (!response.isSuccessful()) {
                        if (response.code() == 404) {
                            if (!f.createNewFile())
                                Logger.e("create file failed : " + f.getName());
                        }
                    } else {
                        saveAvatar(response, f);
                    }
                }
            }
            if (!f.exists()) {
                //network error, retry next time
                callback.onDataReady(null);
            } else if (f.length() == 0) {
                //avatar not found, cache with zero length file
                if (!defaultWhenMissing) {
                    callback.onLoadFailed(new FileNotFoundException("No avatar: " + stringUrl));
                    return;
                }
                stream = new FileInputStream(GlideHelper.DEFAULT_AVATAR_FILE);
                callback.onDataReady(stream);
            } else {
                stream = new FileInputStream(f);
                callback.onDataReady(stream);
            }
        } catch (Exception e) {
            callback.onLoadFailed(e);
        }
    }

    /** Writes the avatar to a temporary file, then moves it into place, so no partial avatar is cached. */
    private void saveAvatar(Response response, File f) {
        File temp = new File(f.getPath() + ".part");
        try (InputStream is = response.body().byteStream();
             BufferedInputStream input = new BufferedInputStream(is);
             OutputStream output = new FileOutputStream(temp)) {
            int count;
            byte[] data = new byte[4096];
            while ((count = input.read(data)) != -1) {
                output.write(data, 0, count);
            }
            output.flush();
        } catch (Exception e) {
            temp.delete();
            return;
        }
        if (!temp.renameTo(f))
            temp.delete();
    }

    private Request getRequest() {
        Request.Builder requestBuilder = new Request.Builder()
                .url(stringUrl);

        //hack, replace User-Agent
        requestBuilder.removeHeader("User-Agent");
        requestBuilder.header("User-Agent", HiUtils.getUserAgent());

        return requestBuilder.build();
    }

    private boolean refetch(File f) {
        //cache avatar for 3 days, cache not found avatar for 1 day
        return !f.exists()
                || (f.length() > 0 && f.lastModified() < System.currentTimeMillis() - GlideHelper.AVATAR_CACHE_MILLS)
                || (f.length() == 0 && f.lastModified() < System.currentTimeMillis() - GlideHelper.AVATAR_404_CACHE_MILLS);
    }

    @Override
    public void cleanup() {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException ignored) {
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
