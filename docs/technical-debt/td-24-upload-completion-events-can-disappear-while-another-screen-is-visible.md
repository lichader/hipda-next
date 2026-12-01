# TD-24: Upload completion events can disappear while another screen is visible

Category: Lifecycle and background work. Status: fixed.

**P2 · Confirmed.** `ImageUploadJob.itemComplete()` sends a nonsticky event whenever any app activity is visible. `PostFragment` unregisters in `onPause()`. If that subscriber is absent while another screen is visible, the event is neither received nor added to `mHoldEvents`; the final event cannot replay it.

Source: [ImageUploadJob.java:61](../../hipda/src/main/java/com/lichader/hipdanext/job/ImageUploadJob.java#L61), [PostFragment.java:325](../../hipda/src/main/java/com/lichader/hipdanext/ui/PostFragment.java#L325), [PostFragment.java:851](../../hipda/src/main/java/com/lichader/hipdanext/ui/PostFragment.java#L851).

**Improve:** Store upload results by operation/session independently of visibility, then let lifecycle-aware observers consume state. **Verify:** Pause the composer while upload completes and resume it with every uploaded attachment available.

**Update 2026-12-02 (re-check against `28f2dac7`):** fixed when uploads moved to `PostViewModel` (#42). Upload results go into an unlimited channel that the editor collects only while started (`FlowObservers.collect()`, with `repeatOnLifecycle(STARTED)`). Results sent while the editor is paused or being recreated wait in the channel, so none are lost. The upload runs in the ViewModel's scope, so it survives a configuration change and stops when the editor closes.

[Review context, evidence definitions, and priorities](README.md).
