# TD-38: MediaStore saves do not have a complete publication lifecycle

Category: Storage, navigation, and platform compatibility. Status: fixed.

**P2 · Risk.** Beyond the copy defect, `saveImageQ()` assumes insert/openOutputStream succeed, does not use IS_PENDING, and does not remove failed insertions. Save/copy work may also run on the UI thread after the download task finishes.

Source: [UIUtils.java:274](../../hipda/src/main/java/com/lichader/hipdanext/utils/UIUtils.java#L274).

**Improve:** Write on an I/O executor, check resolver results, publish completed media, and delete incomplete rows on failure. **Verify:** Simulate full storage, failed/null resolver operations, cancellation, and large saves; ensure galleries never see partial media.

**Update 2026-12-02 (re-check against `28f2dac7`):** mostly fixed during the Android 17 migration. `saveImageQ()` inserts the row with `IS_PENDING=1`, fails if `insert()` or `openOutputStream()` returns null, clears `IS_PENDING` once written, and deletes the row if anything fails. Still open: the save runs on the thread that calls `UIUtils.saveImage()`, which is the main thread when the image is already downloaded.

**Update 2026-12-02:** fixed. The save now runs on a single background executor (`UIUtils.SAVE_EXECUTOR`), and its message is posted back to the view. `SaveImageTest` checks, against a stand-in MediaStore provider, that the row is inserted pending and published only after the copy, that a failed write leaves no row, and that the copy runs off the main thread.

[Review context, evidence definitions, and priorities](README.md).
