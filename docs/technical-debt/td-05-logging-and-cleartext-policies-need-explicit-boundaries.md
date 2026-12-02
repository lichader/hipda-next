# TD-05: Logging and cleartext policies need explicit boundaries

Category: Security and account data. Status: fixed.

**P2 · Risk.** The debug interceptor logs full request and response headers, including possible Cookie/Set-Cookie values. `PostHelper` logs raw failure responses through `Logger.e`, which is enabled in release builds. The manifest also allows cleartext traffic globally, although the default forum endpoint is HTTPS.

Source: [LoggingInterceptor.java](../../hipda/src/main/java/com/lichader/hipdanext/okhttp/LoggingInterceptor.java), [PostHelper.java:227](../../hipda/src/main/java/com/lichader/hipdanext/async/PostHelper.java#L227), [Logger.java](../../hipda/src/main/java/com/lichader/hipdanext/utils/Logger.java), [AndroidManifest.xml:26](../../hipda/src/main/AndroidManifest.xml#L26).

**Improve:** Redact authentication headers and private response bodies. Inventory required HTTP image hosts and constrain exceptions through network security configuration. **Verify:** Inspect debug/release logs with dummy accounts and test existing mixed-content posts before changing HTTP policy.

**Update 2026-12-02 (re-check against `28f2dac7`):** the posting code that logged raw failure responses is gone; `PostSender` logs only exceptions. Still open: the debug-only `LoggingInterceptor` (added in `NetworkModule` when `Logger.isDebug()`) logs full request and response headers, including Cookie and Set-Cookie, and the manifest still sets `usesCleartextTraffic="true"` for every host.

**Update 2026-12-02 (fix):** the rest is fixed.
- The debug-only `LoggingInterceptor` prints `Cookie`, `Set-Cookie` and `Authorization` header values as "(hidden)".
- `usesCleartextTraffic="true"` is replaced by `network_security_config.xml`. Plain HTTP stays allowed in general, because posts embed images from many sites and some still use it; the inventory TD-05 asked for wasn't practical. Cleartext is forbidden for `4d4y.com` and its subdomains, so nothing can reach the forum, which gets the login cookie, without TLS.
- Old posts that link forum images over `http://` keep working: `ImageStreamFetcher` upgrades such addresses to HTTPS, which the forum's hosts serve. The image client carries no cookies in any case.

`LoggingInterceptorTest` checks the masking, and `ForumImageHttpsTest` checks the upgrade and the manifest configuration. Old mixed-content posts were not browsed on a device.

[Review context, evidence definitions, and priorities](README.md).
