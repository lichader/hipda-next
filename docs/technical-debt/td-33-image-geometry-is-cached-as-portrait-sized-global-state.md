# TD-33: Image geometry is cached as portrait-sized global state

Category: Images, memory, and caching. Status: deferred to v2.

**P2 · Confirmed.** `Utils.getScreenWidth()/getScreenHeight()` cache the first display dimensions and force width=min/height=max. `ImageInfo` then stores layout limits in static final fields. These values do not follow activity window resizing, landscape, split screen, or folded/unfolded changes.

Source: [Utils.java:262](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L262), [ImageInfo.java:13](../../hipda/src/main/java/com/lichader/hipdanext/cache/ImageInfo.java#L13).

**Improve:** Size images from the current container/window and recompute constraints on layout/configuration changes. **Verify:** Open an image-heavy thread before and after folding, rotation, and split-screen resizing without restarting the process.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back. Size images from the container's current constraints, which Compose provides on every layout pass.

[Review context, evidence definitions, and priorities](README.md).
