# TD-31: Image metadata cannot recover from a stale successful state

Category: Images, memory, and caching. Status: fixed.

**P2 · Probe-confirmed.** `ImageInfo.setStatus()` ignores every update after SUCCESS. The actual class remained at state 3 after requests to reset to IDLE and FAIL. Image metadata also survives deletion/eviction of its backing Glide file, so cached paths can remain successful even when their files are gone. Compound get/create/reset operations in `ImageContainer` are not atomic.

Source: [ImageInfo.java:135](../../hipda/src/main/java/com/lichader/hipdanext/cache/ImageInfo.java#L135), [ImageContainer.java](../../hipda/src/main/java/com/lichader/hipdanext/cache/ImageContainer.java).

**Improve:** Define valid state transitions, validate backing files, invalidate metadata with disk caches, and make per-URL state updates atomic. **Verify:** Clear/evict disk images while viewing threads, then reopen and retry them; stress parallel requests for the same URL.

**Update 2026-12-02:** fixed. `ImageInfo.isSuccess()` is true only while the downloaded file still exists, and `setStatus()` keeps SUCCESS only in that case. Other requests for the same address can't undo a download whose file is there, but once Glide evicts or clears the file, the image can fail, go idle, or be fetched again, and `ImageLoader` reads the new file's details. Clearing the image cache in settings also clears `ImageContainer`, whose lookups are now synchronized so that concurrent lookups of one address share one entry. `ImageInfoStateTest` covers the transitions, an evicted file, clearing, and 8 threads looking up the same address.

[Review context, evidence definitions, and priorities](README.md).
