# TD-32: Image upload decodes full-resolution images for thumbnails

Category: Images, memory, and caching. Status: fixed.

**P2 · Risk.** `UploadImgHelper` loads the complete file into a byte array, decodes a full bitmap, extracts a small thumbnail, and later copies upload bytes again. Small compressed files can still have huge pixel dimensions. Null decodes and unsupported formats also need deliberate handling.

Source: [UploadImgHelper.java:131](../../hipda/src/main/java/com/lichader/hipdanext/async/UploadImgHelper.java#L131).

**Improve:** Decode sampled thumbnails, cap pixel counts, stream file-backed multipart bodies, and bound concurrent image processing. **Verify:** Profile large-dimension images, GIFs, corrupt inputs, and multi-select uploads on a low-memory device.

**Update 2026-12-02:** fixed, with [TD-17](td-17-failed-uploads-bypass-temporary-file-cleanup.md). `UploadImgHelper` reads the image's bounds first and decodes it for the thumbnail with the largest power-of-two `inSampleSize` that keeps both sides at least 256 pixels, so a 4000 × 3000 photo is decoded at 1/8 rather than whole. An image that can't be decoded now fails with 无法解码图片 instead of a `NullPointerException` caught as a generic error. The upload's bytes are read once, into an array of the file's size, instead of a growing buffer that was then copied again. The multipart body still takes a byte array: the forum module's upload API is unchanged, and uploads are capped at the forum's size limit. Uploads in a batch already run one at a time. `UploadImgHelperTest` checks the sample sizes and that a 3000 × 2000 image still gets a 256 × 256 thumbnail.

[Review context, evidence definitions, and priorities](README.md).
