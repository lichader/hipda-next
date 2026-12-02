package com.lichader.hipdanext.okhttp;


import com.lichader.hipdanext.utils.Logger;

import java.io.IOException;

import okhttp3.Headers;
import okhttp3.Interceptor;
import okhttp3.Request;
import okhttp3.Response;

/**
 * log interceptor for okhttp
 */
public class LoggingInterceptor implements Interceptor {
    @Override
    public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();

        long t1 = System.nanoTime();
        Logger.v(String.format("Sending request %s on %s%n%s",
                request.url(), chain.connection(), describe(request.headers())));

        Response response = chain.proceed(request);

        long t2 = System.nanoTime();
        Logger.v(String.format("Received response for %s in %.1fms%ncode: %s%n%s",
                response.request().url(), (t2 - t1) / 1e6d, response.code(), describe(response.headers())));

        return response;
    }

    /** The headers as log lines, with the values that log in, such as cookies, left out (TD-05). */
    static String describe(Headers headers) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            String name = headers.name(i);
            boolean secret = name.equalsIgnoreCase("Cookie")
                    || name.equalsIgnoreCase("Set-Cookie")
                    || name.equalsIgnoreCase("Authorization");
            sb.append(name).append(": ").append(secret ? "(hidden)" : headers.value(i)).append('\n');
        }
        return sb.toString();
    }
}
