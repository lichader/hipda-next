# TD-18: Several 'background' database operations run on the UI thread

Category: Persistence and input validation. Status: fixed.

**P2 · Confirmed.** `HistoryDao.saveHistoryInBackground()` posts to the caller's looper; its UI call sites therefore execute SQLite work on the main thread. Draft saving in `PostFragment` uses the same pattern, and restoring drafts queries synchronously from a click handler.

Source: [HistoryDao.java:23](../../hipda/src/main/java/com/lichader/hipdanext/db/HistoryDao.java#L23), [PostFragment.java:278](../../hipda/src/main/java/com/lichader/hipdanext/ui/PostFragment.java#L278), [PostFragment.java:557](../../hipda/src/main/java/com/lichader/hipdanext/ui/PostFragment.java#L557).

**Improve:** Use a bounded database executor or asynchronous DAO layer, taking immutable text snapshots before leaving the UI thread. **Verify:** Use StrictMode and a slow-storage test while typing, navigating, and restoring drafts.

**Update 2026-12-02:** fixed, with [TD-19](td-19-database-lifetime-and-migrations-are-not-consistently-owned.md). `HistoryDao` and `ContentDao` each run their database work on their own single background thread. `saveHistoryInBackground()` used to post to the caller's looper, the main thread for every call site, and now really runs in the background. The editor and quick reply take the draft's text on the main thread and save it with `saveContentInBackground()`. Restoring drafts reads them with `getSavedContentsInBackground()` and shows the dialog on the main thread once they are read. `DatabaseTest` saves history while the main looper is paused, and checks that drafts are read in the background and handed to the main thread.

[Review context, evidence definitions, and priorities](README.md).
