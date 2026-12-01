# TD-22: Jobs and caches are not scoped to an account generation

Category: Lifecycle and background work. Status: open, partly addressed.

**P1 · Risk.** Account switching replaces global settings and clears the shared cookie store. Queued posting/upload/read jobs have screen session IDs but no immutable account identity, and some requests/preflight values are obtained later from global state. Outstanding work or cached responses can cross a switch boundary.

Source: [MainFrameActivity.java:548](../../hipda/src/main/java/com/lichader/hipdanext/ui/MainFrameActivity.java#L548), [LoginHelper.java:154](../../hipda/src/main/java/com/lichader/hipdanext/async/LoginHelper.java#L154), [PostJob.java:26](../../hipda/src/main/java/com/lichader/hipdanext/job/PostJob.java#L26).

**Improve:** Capture account identity and an authentication generation in each operation, cancel/discard stale work, and define account boundaries for caches and results. **Verify:** Switch accounts during queued requests, uploads, and submissions using test accounts; verify the submitting identity and displayed data.

**Update 2026-11-28 (W4a, W4b in the layering plan):** `AccountRepository.generation` now changes on every logout and every manual login. An automatic login (session renewal) keeps it, because it logs the stored account back in; counting it as a change made a repository drop the page it had just renewed the session for. `BlacklistRepository` checks it around each request and drops a result fetched for a previous account (`AccountChangedException`). Logins are single-flight. Still open: the jobs, posting and the caches don't check the generation yet; each feature does when it migrates (rule 9 of the plan).

**Update 2026-12-02 (re-check against `28f2dac7`):** the job queue is gone (#45), and these repositories now check the generation around their requests: thread list, thread, simple lists, messages, favorites, blacklist, and the post editor. Still open: `PostRepository.submit()` and `uploadImage()` don't check it, so nothing confirms that a post or upload goes out under the account its editor was loaded for. The Glide image cache, the OkHttp cache and `ThreadDetailCache` are not scoped to an account.

[Review context, evidence definitions, and priorities](README.md).
