# TD-28: Notification work reports success regardless of failure

Category: Lifecycle and background work. Status: fixed.

**P2 · Confirmed.** `NotiWorker.doWork()` catches exceptions and returns success. `NotiHelper.fetchNotification()` also swallows errors, and notification delivery starts another executor rather than completing within the worker's lifetime. WorkManager cannot observe the full result or apply an appropriate retry policy.

Source: [NotiWorker.java:39](../../hipda/src/main/java/com/lichader/hipdanext/service/NotiWorker.java#L39), [NotiHelper.java:94](../../hipda/src/main/java/com/lichader/hipdanext/service/NotiHelper.java#L94).

**Improve:** Return explicit fetch/delivery outcomes, await owned work, distinguish temporary failure from login/permission problems, and configure backoff. **Verify:** Test offline/timeouts, revoked notification permission, expired login, process stop, and successful retry.

**Update 2026-12-02:** fixed. `NotiWorker` calls the new `NotiHelper.checkNow()`, which reads the new-messages page, updates the counts and posts or clears the notification on the worker's own thread before returning, and throws if the page couldn't be read. The worker maps that to a result: a network problem, a timeout or an HTTP 5xx returns `Result.retry()`, so WorkManager tries again with its default exponential backoff (from 30 seconds); anything else, such as an expired login or a changed page, returns `Result.failure()`, and the next period checks again. Nothing to do (app visible, logged out, silent hours) is still a success. The page-header path (`fetchNotificationAsync`) is unchanged. `NotiHelperTest` checks that a failed check throws and keeps the counts and that the notification is posted before `checkNow()` returns; `NotiWorkerResultTest` checks the result mapping. Revoked notification permission is not detected: Android drops the notification without an error the worker could see.

[Review context, evidence definitions, and priorities](README.md).
