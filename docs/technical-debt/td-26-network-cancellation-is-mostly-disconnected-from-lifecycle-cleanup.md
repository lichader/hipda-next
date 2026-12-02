# TD-26: Network cancellation is mostly disconnected from lifecycle cleanup

Category: Lifecycle and background work. Status: partly addressed; the rest deferred to v2.

**P2 · Confirmed.** `ImageStreamFetcher.cancel()` and `AvatarStreamFetcher.cancel()` are empty and do not retain their OkHttp Call for cancellation. `BaseImageLayout` detachment clears its visible Glide target, but its separate job-queue download is not canceled. The OkHttp tag-cancellation helper has no source call sites.

Source: [ImageStreamFetcher.java](../../hipda/src/main/java/com/lichader/hipdanext/glide/ImageStreamFetcher.java), [AvatarStreamFetcher.java:128](../../hipda/src/main/java/com/lichader/hipdanext/glide/AvatarStreamFetcher.java#L128), [BaseImageLayout.java:183](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/BaseImageLayout.java#L183).

**Improve:** Define explicit request ownership/cancellation and deduplicate downloads; keep background work only where its lifecycle is intentional. **Verify:** Navigate away on a slow connection and verify obsolete requests stop without canceling shared work still in use.

**Update 2026-12-02 (re-check against `28f2dac7`):** forum requests now stop with their screen: `ForumTransport.execute()` cancels the OkHttp call when its coroutine is cancelled, and screens call it from `viewModelScope`. The unused tag-cancellation helper is gone. Still open: `ImageStreamFetcher.cancel()` and `AvatarStreamFetcher.cancel()` are empty, and `BaseImageLayout.onDetachedFromWindow()` stops listening for image events but doesn't cancel the download `ImageLoader` started on its own pool of five threads.

**Update 2026-12-02 (fix):** `ImageStreamFetcher` and `AvatarStreamFetcher` keep the OkHttp call they start, and `cancel()` cancels it, so when Glide gives up a load, for example because its view went away, the download stops. `FetcherCancelTest` cancels a download the server holds back for 4 seconds and gets the failure at once; on the old fetcher it waits for the server.

**Decision 2026-12-02:** the rest is deferred to v2. `BaseImageLayout` still can't stop the download it starts through `ImageLoader` when it is detached. That widget belongs to the View-based thread screen the Compose redesign (decision D1) replaces; Compose images load through Glide, which cancels through the fetchers fixed here.

[Review context, evidence definitions, and priorities](README.md).
