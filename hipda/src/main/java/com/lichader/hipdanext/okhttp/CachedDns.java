package com.lichader.hipdanext.okhttp;

import android.os.SystemClock;

import androidx.annotation.NonNull;

import com.lichader.hipdanext.utils.HiUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import javax.inject.Inject;
import javax.inject.Singleton;

import okhttp3.Dns;

/** System DNS with an in-memory cache for forum hosts. */
@Singleton
public class CachedDns implements Dns {

    // How long a forum host's addresses are reused. Long enough to spare repeated lookups, short
    // enough that a changed address is picked up; a network change clears the cache too (TD-30).
    static final long TTL_MILLIS = 10 * 60 * 1000;

    private static final class Entry {
        final List<InetAddress> addresses;
        final long expires;

        Entry(List<InetAddress> addresses, long expires) {
            this.addresses = addresses;
            this.expires = expires;
        }
    }

    // OkHttp resolves hosts on several threads at once.
    private final Map<String, Entry> mCache = new ConcurrentHashMap<>();
    private final Dns mDelegate;
    // Monotonic, so a clock change can't keep or drop entries early.
    private final LongSupplier mClock;

    @Inject
    public CachedDns() {
        this(Dns.SYSTEM, SystemClock::elapsedRealtime);
    }

    CachedDns(Dns delegate, LongSupplier clock) {
        mDelegate = delegate;
        mClock = clock;
    }

    @NonNull
    @Override
    public List<InetAddress> lookup(@NonNull String hostname) throws UnknownHostException {
        long now = mClock.getAsLong();
        Entry entry = mCache.get(hostname);
        if (entry != null && now < entry.expires)
            return entry.addresses;
        List<InetAddress> ips = mDelegate.lookup(hostname);
        if (hostname.endsWith(HiUtils.CookieDomain) && ips.size() > 0)
            mCache.put(hostname, new Entry(ips, now + TTL_MILLIS));
        return ips;
    }

    public void clearCache() {
        mCache.clear();
    }

}
