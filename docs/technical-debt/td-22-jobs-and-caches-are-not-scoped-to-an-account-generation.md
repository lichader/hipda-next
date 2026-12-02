# TD-22: Jobs and caches are not scoped to an account generation

Category: Lifecycle and background work. Status: fixed.

**P1 · Risk.** Account switching replaces global settings and clears the shared cookie store. Queued posting/upload/read jobs have screen session IDs but no immutable account identity, and some requests/preflight values are obtained later from global state. Outstanding work or cached responses can cross a switch boundary.

Source: [MainFrameActivity.java:548](../../hipda/src/main/java/com/lichader/hipdanext/ui/MainFrameActivity.java#L548), [LoginHelper.java:154](../../hipda/src/main/java/com/lichader/hipdanext/async/LoginHelper.java#L154), [PostJob.java:26](../../hipda/src/main/java/com/lichader/hipdanext/job/PostJob.java#L26).

**Improve:** Capture account identity and an authentication generation in each operation, cancel/discard stale work, and define account boundaries for caches and results. **Verify:** Switch accounts during queued requests, uploads, and submissions using test accounts; verify the submitting identity and displayed data.

**Update 2026-11-28 (W4a, W4b in the layering plan):** `AccountRepository.generation` now changes on every logout and every manual login. An automatic login (session renewal) keeps it, because it logs the stored account back in; counting it as a change made a repository drop the page it had just renewed the session for. `BlacklistRepository` checks it around each request and drops a result fetched for a previous account (`AccountChangedException`). Logins are single-flight. Still open: the jobs, posting and the caches don't check the generation yet; each feature does when it migrates (rule 9 of the plan).

**Update 2026-12-02 (re-check against `28f2dac7`):** the job queue is gone (#45), and these repositories now check the generation around their requests: thread list, thread, simple lists, messages, favorites, blacklist, and the post editor. Still open: `PostRepository.submit()` and `uploadImage()` don't check it, so nothing confirms that a post or upload goes out under the account its editor was loaded for. The Glide image cache, the OkHttp cache and `ThreadDetailCache` are not scoped to an account.

**Update 2026-12-02 (fix):** fixed. `DefaultPostRepository` notes the account generation of every editor it loads, keyed by the editor's form token (`formhash`) and upload token (`hash`). `submit()` and `uploadImage()` refuse a token from an editor loaded for an earlier account with `AccountChangedException`, which the editor and `PostSender` show as 登录账号已变更，请重试, instead of sending it under the current account's session. The caches the finding named hold no account data: forum pages bypass the OkHttp cache (`ForumTransport` sends `FORCE_NETWORK`); Glide keeps only images, which are public; and `ThreadDetailCache` belongs to one thread screen, whose loads each check the generation. `DefaultPostRepositoryTest` checks that a post and an upload from an earlier account's editor are not sent, which fails on the old repository, and that the current account's editor still posts and uploads.

[Review context, evidence definitions, and priorities](README.md).
