package com.lichader.hipdanext.okhttp;

import com.lichader.hipdanext.utils.Logger;

import java.io.IOException;
import java.io.InterruptedIOException;

import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

public class RetryIntercepter implements Interceptor {

    private final static int MAX_TRY = 3;
    private final static int MAX_TRY_SECS = 20;
    private final static long RETRY_DELAY_MS = 500;

    public RetryIntercepter() {
    }

    @Override
    public Response intercept(Interceptor.Chain chain) throws IOException {
        Request request = chain.request();
        String url = request.url().toString();

        long start = System.currentTimeMillis();
        int tryNum = 1;

        Response response = null;
        while (response == null && tryNum <= MAX_TRY) {
            if (Logger.isDebug())
                Logger.v(url + ", try#" + tryNum);
            // Wait only before a retry; give up at once if the caller stopped waiting.
            if (tryNum > 1) {
                try {
                    Thread.sleep(RETRY_DELAY_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Interrupted before retrying " + url);
                }
            }
            try {
                response = chain.proceed(request);
                if (Logger.isDebug())
                    Logger.v(url + ", try#" + tryNum + ", " + response.code());
            } catch (IOException e) {
                Logger.v(url + ", try#" + tryNum + ", "
                        + e.getClass().getName() + " : " + e.getMessage());
                if (tryNum == MAX_TRY
                        || !"GET".equalsIgnoreCase(request.method())
                        || chain.call().isCanceled()
                        || (System.currentTimeMillis() - start) > 1000 * MAX_TRY_SECS) {
                    throw e;
                }
            }
            tryNum++;
        }
        return response;
    }

}
