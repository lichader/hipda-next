# TD-37: Downloads depend on an obsolete storage permission

Category: Storage, navigation, and platform compatibility. Status: fixed.

**P2 · Confirmed.** `Utils.download()` always requests WRITE_EXTERNAL_STORAGE before using DownloadManager. That permission provides no additional write access for apps targeting API 30 on modern Android, so the gate can block a download it should allow. Image selection already uses content URIs and should retain that permission-free flow.

Source: [Utils.java:529](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L529), [UIUtils.java:157](../../hipda/src/main/java/com/lichader/hipdanext/utils/UIUtils.java#L157).

**Improve:** Restrict legacy permissions to older OS operations and use DownloadManager, MediaStore, and system pickers on current Android. **Verify:** Download authenticated attachments and select images with storage permissions denied on current Android and on the oldest supported version.

**Update 2026-12-02 (re-check against `28f2dac7`):** fixed during the Android 17 migration. The manifest declares `WRITE_EXTERNAL_STORAGE` with `maxSdkVersion="28"`, and `UIUtils.askForStoragePermission()` returns at once on API 29 and later, so downloads and saves there use DownloadManager and MediaStore without asking. `PostFragment` picks images with a content picker that needs no permission; `PostActivity.onRequestPermissionsResult()` is left over, since nothing requests its code 201 any more. Downloads on the oldest supported version still need the device check below.

[Review context, evidence definitions, and priorities](README.md).
