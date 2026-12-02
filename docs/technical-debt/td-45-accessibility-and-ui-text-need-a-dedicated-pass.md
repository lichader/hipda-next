# TD-45: Accessibility and UI text need a dedicated pass

Category: Build, architecture, and product quality. Status: deferred to v2.

**P2 · Maintenance.** Controls such as composer emoji switches and viewer download/share buttons have no local contentDescription; no setContentDescription calls were found in Java. The composer emoji button is 32 dp. Many dialog labels/messages are hard-coded in Java, and custom gesture/click handlers need keyboard and screen-reader testing. A scan found 41 image widgets without local descriptions, including decorative images that need separate classification.

Source: [fragment_post.xml:109](../../hipda/src/main/res/layout/fragment_post.xml#L109), [activity_image_viewer.xml](../../hipda/src/main/res/layout/activity_image_viewer.xml), [RecyclerItemClickListener.java](../../hipda/src/main/java/com/lichader/hipdanext/ui/adapter/RecyclerItemClickListener.java).

**Improve:** Label actionable icons, mark decorative images appropriately, enlarge touch targets, extract strings/plurals, and support accessible click actions. **Verify:** Test TalkBack, external keyboard navigation, large fonts, contrast, and the unfolded layout.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back. The redesign should label every actionable icon, keep touch targets at 48 dp, and keep its strings in resources.

[Review context, evidence definitions, and priorities](README.md).
