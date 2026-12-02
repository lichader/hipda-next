# TD-09: Every intercepted request pays a 500 ms delay

Category: Correctness and user-visible behavior. Status: fixed.

**P1 · Probe-confirmed.** `RetryIntercepter` starts `tryNum` at 1 and sleeps whenever it is greater than 0, including the first attempt. Both forum and image clients install it. A successful mocked first request invoked the chain once and took 501 ms.

Source: [RetryIntercepter.java:20](../../hipda/src/main/java/com/lichader/hipdanext/okhttp/RetryIntercepter.java#L20), [MyGlideModule.java:79](../../hipda/src/main/java/com/lichader/hipdanext/glide/MyGlideModule.java#L79).

**Improve:** Delay only eligible retries, respect interruption/cancellation, and define a bounded retry policy without retrying unsafe writes blindly. **Verify:** Measure an immediate-success request and test retry limits, cancellation, and POST behavior.

**Update 2026-12-02:** fixed. `RetryIntercepter` waits 500 ms only before a retry, so a request that succeeds at once is not delayed. It still retries only GETs, at most three times within 20 seconds, and now stops when the call was cancelled or the thread interrupted (`InterruptedIOException`). `RetryIntercepterTest` covers each case; three of its six tests fail on the old interceptor.

[Review context, evidence definitions, and priorities](README.md).
