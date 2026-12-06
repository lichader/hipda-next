# TD-23: Posting has no durable outbox and draft recovery is incomplete

Category: Lifecycle and background work. Status: deferred to v2.

**P1 · Risk.** `PostFragment` enqueues a nonpersistent job and immediately closes the composer. Process death can discard submission work. Draft persistence stores body text and username, but not subject, target thread/forum, upload references, or pending-send state; fragment/session identity is primarily in memory.

Source: [BaseJob.java:17](../../hipda/src/main/java/com/lichader/hipdanext/job/BaseJob.java#L17), [PostFragment.java:505](../../hipda/src/main/java/com/lichader/hipdanext/ui/PostFragment.java#L505), [ContentDBHelper.java:18](../../hipda/src/main/java/com/lichader/hipdanext/db/ContentDBHelper.java#L18).

**Improve:** Persist complete drafts and explicit outbox states before closing the composer. Define reconciliation for ambiguous submission outcomes rather than blindly resending. **Verify:** Kill the process before, during, and after submission and recover drafts without losing images or duplicating posts.

**Update 2026-12-02 (re-check against `28f2dac7`):** still open. The job queue is gone; `PostSender` sends posts in the application's coroutine scope, which outlives the composer but not the process. The drafts table still has only `session_id`, `username` and `content`.

**Decision 2026-12-02:** deferred to v2. The outbox and full drafts are a Backlog task in the owner's "Hi-pda next v2" GitHub project; the layering plan already puts posting on WorkManager with the outbox (phase 5). Testing it needs real posts, so the owner tests it.

**Update 2026-12-06: complete drafts (step 1 of 2).** A draft now keeps everything the editor had: what the post is about (new thread in a forum, reply to a thread, reply to or quote of a post with its words, edit of a post on its page), the subject, the text, the chosen thread type, and the uploaded images' attachment IDs with their thumbnails. The drafts table (`ContentDBHelper` version 3) gained those columns and a `DraftImages` table; drafts saved before keep only their text, which 恢复输入内容 still offers. There is one draft per post, keyed by the post (`Draft.key`) and restored only for the account that wrote it; one older than 30 days is not restored and the daily clean-up drops it. The editor saves the draft a second after each change, when it is left (Back asks 保存 or 放弃) or paused, and as the post is sent; it restores the draft when it opens for the same post and says so (已恢复上次的草稿, with 清空). After the process ends, the text comes from the saved state and the images from the draft. `PostSender` deletes the draft only once the forum takes the post; a refused or failed post keeps it. Sending itself is unchanged: one request per tap, in the application scope. Tests: `DraftsTest`, `PostDraftsTest`, `PostSenderTest`, `DatabaseTest`, `EditorScreenTest` and `EditorPaneTest`.

Still open (step 2, the outbox): a post in flight when the process ends is lost as a send, though its draft stays, so the user may send it again without knowing whether the first went; and an editor opened for the same post while the send is in flight restores the draft, which the send then deletes from the database once it succeeds (the open editor saves it again if the user goes on). An explicit pending-send state and reconciliation, as **Improve** says, settle both.

[Review context, evidence definitions, and priorities](README.md).
