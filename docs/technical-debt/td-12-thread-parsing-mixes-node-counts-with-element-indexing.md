# TD-12: Thread parsing mixes node counts with element indexing

Category: Correctness and user-visible behavior. Status: fixed.

**P2 · Probe-confirmed.** `HiParserThreadDetail` loops to `childNodeSize()` but reads `child(i)`, which indexes only element children. A Jsoup 1.11.3 fixture containing one post with surrounding newlines has three nodes and one element; the iteration throws `IndexOutOfBoundsException`. The job catches parsing exceptions, so the impact would be a failed thread load.

This is a latent fragility, not a current failure. Thread pages load in the released app, so the forum's current markup evidently has no text or comment nodes directly inside `div#postlist`. A server-side markup change that adds whitespace or comments there would break every thread load. The same assumption appears at line 145, which passes `postsEL.childNodeSize()` to `setMaxPostsInPage()` and would miscount posts per page after the same change.

Source: [HiParserThreadDetail.java:106](../../hipda/src/main/java/com/lichader/hipdanext/utils/HiParserThreadDetail.java#L106), [HiParserThreadDetail.java:145](../../hipda/src/main/java/com/lichader/hipdanext/utils/HiParserThreadDetail.java#L145).

**Improve:** Iterate element children directly, filter post elements, and keep pagination counts independent of whitespace/comment nodes. **Verify:** Parse minified, formatted, commented, missing-element, and error-page fixtures; check the recorded posts-per-page value for each.

**Update 2026-12-02 (re-check against `28f2dac7`):** still open; the bug moved with the parser. Thread pages are now parsed by [ThreadParser.kt](../../forum/src/main/kotlin/com/lichader/hipdanext/forum/thread/ThreadParser.kt) in the `:forum` module. It still loops to `list.childNodeSize()` while reading `list.child(i)`, and still sets `postsPerPage = list.childNodeSize()`. Its tests pass because the captured page, like the live forum today, has no text or comment nodes directly inside `div#postlist`.

**Update 2026-12-02:** fixed in `ThreadParser`. It loops over the post list's element children and counts posts per page from them, so text or comment nodes in `div#postlist` are skipped. The page-number loop above it had the same flaw in another form: it cast every child node of `div.pages` to `Element`, so a line break between the page links would have thrown `ClassCastException`; it now reads elements only. `ThreadParserTest` parses the real and synthetic pages with a line break and a comment before every post and page link, and a first page of several; the three new tests fail on the old parser with `IndexOutOfBoundsException` and `ClassCastException`.

[Review context, evidence definitions, and priorities](README.md).
