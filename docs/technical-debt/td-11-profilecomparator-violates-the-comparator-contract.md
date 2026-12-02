# TD-11: ProfileComparator violates the comparator contract

Category: Correctness and user-visible behavior. Status: fixed.

**P2 · Probe-confirmed.** `compare(a, a)` returns -1, and equal timestamps also violate ordering symmetry. The actual class, compiled without Android, allowed inserting the same key twice into a `TreeMap`, leaving two entries. The account header uses this comparator, although that exact duplicate insertion has not been observed in the UI.

Source: [ProfileComparator.java:13](../../hipda/src/main/java/com/lichader/hipdanext/bean/ProfileComparator.java#L13), [MainFrameActivity.java:875](../../hipda/src/main/java/com/lichader/hipdanext/ui/MainFrameActivity.java#L875).

**Improve:** Compare timestamps safely and use a stable username tie-breaker; identical keys must compare as zero. **Verify:** Check reflexivity, antisymmetry, equal timestamps, sorting, and repeated map insertions.

**Update 2026-12-02:** fixed. `ProfileComparator` compares login times with `Long.compare`, latest first, and breaks ties by the profile key, so a key compares equal only to itself and equal times order the same way in both directions. `ProfileComparatorTest` checks reflexivity, ties both ways, the sort order, and that putting the same profiles into a `TreeMap` twice keeps one entry each; all four fail on the old comparator.

[Review context, evidence definitions, and priorities](README.md).
