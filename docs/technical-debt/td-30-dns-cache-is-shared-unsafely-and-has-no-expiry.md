# TD-30: DNS cache is shared unsafely and has no expiry

Category: Images, memory, and caching. Status: fixed.

**P2 · Risk.** `CachedDns` uses a static unsynchronized HashMap from concurrent clients and a lazy singleton without safe publication. Records have no TTL and are cleared only when the main activity is destroyed, so changing networks or server addresses may retain stale results.

Source: [CachedDns.java:17](../../hipda/src/main/java/com/lichader/hipdanext/okhttp/CachedDns.java#L17), [HiApplication.java:146](../../hipda/src/main/java/com/lichader/hipdanext/ui/HiApplication.java#L146).

**Improve:** Prefer system DNS behavior unless caching is justified; otherwise use bounded thread-safe entries with expiry and network-change invalidation. **Verify:** Run concurrent lookups/clears and simulate changed address records and Wi-Fi/mobile transitions.

**Update 2026-12-02 (re-check against `28f2dac7`):** the thread-safety part is fixed: `CachedDns` is a Hilt singleton and keeps its entries in a `ConcurrentHashMap`. Still open: entries never expire, and the cache is still cleared only when the last `MainFrameActivity` is destroyed, not when the network changes.

**Update 2026-12-02:** fixed. Each cached forum host now expires after 10 minutes, measured with `SystemClock.elapsedRealtime()` so a clock change can't stretch it, and `MainFrameActivity`'s connectivity receiver clears the cache whenever the network changes. The cache is kept rather than dropped, because it spares repeated lookups of the forum's hosts. `CachedDnsTest` uses a fake resolver and clock to check reuse within the lifetime, a new address after it, clearing, uncached other hosts, and concurrent lookups and clears.

[Review context, evidence definitions, and priorities](README.md).
