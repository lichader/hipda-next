# TD-01: Auth cookies are attached using URL substring matching

Category: Security and account data. Status: fixed; one limit noted below.

**P1 · Probe-confirmed.** `Utils.download()` checks `url.contains(HiUtils.ForumUrlPattern)` before adding `Cookie: cdb_auth=...`. `TextViewWithEmoticon` uses the same substring test to turn rendered post links into download actions. An external URL such as `https://example.invalid/.4d4y.com/forum/attachment.php?aid=1` passes both checks. The local probe confirmed selection of this foreign host; no live cookie was sent.

Source: [Utils.java:529](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L529), [TextViewWithEmoticon.java:117](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/TextViewWithEmoticon.java#L117).

**Improve:** Parse URLs and validate the trusted HTTPS origin and allowed paths before attaching credentials; select cookies for that origin rather than by name alone. **Verify:** Test foreign hosts, matching text in paths/query strings, valid forum downloads, and cross-origin redirects using dummy credentials.

**Update 2026-12-02:** fixed. `HiUtils.isForumUrl()` parses the address and accepts only HTTPS on `4d4y.com` or one of its subdomains, under `/forum/`. `Utils.download()` adds the cookie only to such an address, and `TextViewWithEmoticon` turns a link into a download only when it is the forum's `/forum/attachment.php`. `OkHttpHelper.getAuthCookie(url)` takes the cookie the store would send to that host, not the first cookie named `cdb_auth`. `ForumCookieTest` covers look-alike hosts and paths, the probe's URL, plain HTTP, and the headers of the queued download; `AppStartupTest` checks the lookup through the app's real cookie store.

Limit: Android's DownloadManager adds request headers again on every redirect, even to another host, so a forum attachment that redirected off the forum would still carry the cookie. The app can't change that short of downloading through OkHttp; no such redirect has been seen.

[Review context, evidence definitions, and priorities](README.md).
