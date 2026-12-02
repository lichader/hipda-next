# TD-39: Cache cleanup bypasses active resource ownership

Category: Storage, navigation, and platform compatibility. Status: fixed.

**P2 · Risk.** `clearOkhttpCache()` deletes the cache directory while the singleton client retains its Cache instance. Image cache deletion can leave in-memory metadata stale. `ImageViewerActivity.onDestroy()` schedules deletion of every shared-image temporary file, potentially before another app has finished reading a granted URI.

Source: [Utils.java:295](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L295), [Utils.java:378](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L378), [ImageViewerActivity.java:202](../../hipda/src/main/java/com/lichader/hipdanext/ui/ImageViewerActivity.java#L202).

**Improve:** Use cache APIs and coordinated invalidation; retain shared files long enough for recipients and clean them by age/ownership. **Verify:** Clear caches during requests and share to a delayed reader before closing the viewer.

**Update 2026-12-02:** fixed.
- Clearing the network cache in settings calls `Cache.evictAll()` on the forum client's own cache (`Utils.clearOkhttpCache(client)`), instead of deleting the directory under the open cache.
- Clearing the image cache also clears the image metadata in `ImageContainer` (since TD-31, #68).
- Shared copies now live in their own `share/` directory (TD-04, #74). `cleanShareTempFiles()` deletes only those more than a day old, because the receiving app may read a copy long after the viewer closed. It still runs when the viewer closes, and now also in the daily cleanup.

`CacheCleanupTest` checks that a cleared HTTP cache fetches again and keeps caching, and that only day-old shared copies are deleted.

[Review context, evidence definitions, and priorities](README.md).
