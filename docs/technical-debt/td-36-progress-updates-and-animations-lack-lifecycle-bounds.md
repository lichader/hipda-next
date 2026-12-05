# TD-36: Progress updates and animations lack lifecycle bounds

Category: Images, memory, and caching. Status: deferred to v2.

**P2 · Confirmed.** Every network read publishes an EventBus progress update; unknown content lengths are still divided into a percentage. `DownloadProgressBar` creates an infinite ValueAnimator, but finish/error/idle transitions and detachment do not consistently end it. Detached or completed views can retain animation work.

Source: [MyGlideModule.java:81](../../hipda/src/main/java/com/lichader/hipdanext/glide/MyGlideModule.java#L81), [DownloadProgressBar.java:386](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/DownloadProgressBar.java#L386), [DownloadProgressBar.java:760](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/DownloadProgressBar.java#L760).

**Improve:** Throttle progress, use indeterminate state for missing lengths, and stop/restart animators according to state and attachment. **Verify:** Test chunked responses and repeated attach/detach while measuring UI callbacks and active animators.

**Update 2026-12-02 (re-check against `28f2dac7`):** still open. EventBus is gone, but every network read still sends a `GlideImageEvent` through `ImageEvents`, whose flow buffers without limit, and an unknown content length (-1) is still divided into a percentage.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back. The non-UI half, one `GlideImageEvent` per network read and a percentage computed from an unknown length, belongs to the image pipeline the redesign keeps; fix it there if it shows up in profiling.

**Update 2026-12-05:** `DownloadProgressBar` and its animator are deleted; no screen used them after the old screens went. The image pipeline's half stands.

[Review context, evidence definitions, and priorities](README.md).
