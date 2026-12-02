# TD-19: Database lifetime and migrations are not consistently owned

Category: Persistence and input validation. Status: fixed.

**P2 · Risk.** DAO methods repeatedly close database instances obtained from shared singleton helpers, while some read methods lack the writers' synchronization. This makes concurrent ownership difficult to reason about. `ContentDBHelper.onUpgrade()` also assumes every version increase means adding the username column; `HistoryDBHelper` has no migration logic.

Source: [ContentDao.java:20](../../hipda/src/main/java/com/lichader/hipdanext/db/ContentDao.java#L20), [HistoryDao.java:97](../../hipda/src/main/java/com/lichader/hipdanext/db/HistoryDao.java#L97), [ContentDBHelper.java:43](../../hipda/src/main/java/com/lichader/hipdanext/db/ContentDBHelper.java#L43).

**Improve:** Centralize database ownership, close cursors locally, serialize related operations, and implement version-specific migrations. **Verify:** Run concurrent cleanup/read/write tests and migrate real version-1/version-2 database fixtures without losing drafts/history.

**Update 2026-12-02:** fixed, with [TD-18](td-18-several-background-database-operations-run-on-the-ui-thread.md). The DAOs no longer close the database after each call: each `SQLiteOpenHelper` keeps one connection for the app, and closing it while another thread used it could fail that thread's query. Cursors are closed with try-with-resources where they are opened, and the reads are synchronized like the writes. `ContentDBHelper.onUpgrade()` adds the `username` column only when upgrading from version 1, so a later version adds its own step instead of repeating this one. `HistoryDBHelper` is still at version 1, so it has nothing to migrate yet. `DatabaseTest` runs 80 concurrent saves, reads and cleanups and finds every entry, and upgrades a real version-1 drafts database without losing its draft.

[Review context, evidence definitions, and priorities](README.md).
