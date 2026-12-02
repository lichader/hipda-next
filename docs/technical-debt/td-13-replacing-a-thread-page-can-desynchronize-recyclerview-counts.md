# TD-13: Replacing a thread page can desynchronize RecyclerView counts

Category: Correctness and user-visible behavior. Status: deferred to v2.

**P2 · Confirmed.** When an existing page is replaced, `ThreadDetailAdapter.addDatas()` updates the total count but only calls `notifyItemRangeChanged()` using the new page size. A different number of posts requires structural insert/remove notifications. Same-object mutations are skipped, even if the underlying contents changed.

Source: [ThreadDetailAdapter.java:149](../../hipda/src/main/java/com/lichader/hipdanext/ui/adapter/ThreadDetailAdapter.java#L149).

**Improve:** Use immutable page snapshots with diffing, or emit correct structural updates from old and new counts. **Verify:** Refresh a page after post deletion/insertion and while a neighboring page is visible.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back. The thread screen should render immutable page snapshots, for example with keyed items, rather than patching adapter ranges.

[Review context, evidence definitions, and priorities](README.md).
