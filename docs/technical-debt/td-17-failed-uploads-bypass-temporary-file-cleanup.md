# TD-17: Failed uploads bypass temporary-file cleanup

Category: Correctness and user-visible behavior. Status: fixed.

**P2 · Confirmed.** Temporary files are created before validation, but cleanup surrounds only the later network-post block. Parse failures, oversized GIFs, and compression failures return earlier. The compressed-file field also survives between items. Daily cleanup deletes the entire upload directory without checking active ownership.

Source: [UploadImgHelper.java:104](../../hipda/src/main/java/com/lichader/hipdanext/async/UploadImgHelper.java#L104), [Utils.java:312](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L312), [TaskHelper.java:43](../../hipda/src/main/java/com/lichader/hipdanext/async/TaskHelper.java#L43).

**Improve:** Give each upload scoped temporary artifacts and cleanup covering its entire lifetime; make periodic cleanup age/ownership-aware. **Verify:** Exercise every early-return path and run cleanup while an upload is active.

**Update 2026-12-02 (re-check against `28f2dac7`):** still open. `UploadImgHelper.uploadImage()` still returns early before the `finally` that deletes the temporary files, and `mCompressedFile` still survives between images. The daily cleanup moved to `TaskHelper.runDailyTask()` (Kotlin), which still calls `Utils.cleanTempUploadFiles()` to delete every file in the upload directory.

**Update 2026-12-02:** fixed. Each image now gets its own directory under the upload directory, holding its copy and the compressor's output, and `UploadImgHelper.uploadImage()` deletes that directory in a `finally`, however the upload ends. That also covers the compressor's last attempt when no size fit the limit, which the old code never deleted. `mCompressedFile` is reset for each image (since #59). The daily cleanup (`Utils.cleanTempUploadFiles()`) deletes only what is more than a day old, so it can't remove an upload in progress. `UploadImgHelperTest` checks that the upload directory is empty after a success, a file that isn't an image, an oversized GIF, an image that can't be compressed enough and a failed upload, and that the daily cleanup keeps new files; four of these fail on the old code.

[Review context, evidence definitions, and priorities](README.md).
